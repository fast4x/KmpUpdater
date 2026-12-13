package io.github.kmpupdater

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.yield
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * Small HTTP abstraction used by [AppUpdater]. Override it to plug a custom
 * client (proxy, auth headers, tests, ...).
 */
interface UpdateHttpClient {

    /** Returns the body of [url] as text. */
    suspend fun fetchText(url: String): String

    /**
     * Downloads [url] to [destinationPath] (creating parent directories),
     * reporting progress through [onProgress]. Returns the number of bytes
     * written. The destination is written atomically through a `.part` file.
     */
    suspend fun download(
        url: String,
        destinationPath: String,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): Long

    /** Releases the underlying resources. Default: nothing to do. */
    fun close() {}
}

/** Default [UpdateHttpClient] built on top of the platform Ktor engine. */
class KtorUpdateHttpClient(
    private val config: UpdateConfig,
    private val client: HttpClient = defaultPlatformHttpClient(config),
) : UpdateHttpClient {

    override suspend fun fetchText(url: String): String =
        client.get(url) {
            header(HttpHeaders.UserAgent, USER_AGENT)
            header(HttpHeaders.Accept, "text/plain, application/json, */*")
        }.bodyAsText()

    override suspend fun download(
        url: String,
        destinationPath: String,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): Long {
        val destination = Path(destinationPath)
        val parent = destination.parent
        if (parent != null) SystemFileSystem.createDirectories(parent)

        val partial = Path(destinationPath + PARTIAL_SUFFIX)
        removeIfExists(partial)
        removeIfExists(destination)

        var bytesWritten = 0L
        try {
            client.prepareGet(url) {
                header(HttpHeaders.UserAgent, USER_AGENT)
            }.execute { response ->
                if (!response.status.isSuccess()) {
                    throw UpdateException(
                        UpdateStage.Download,
                        "HTTP ${response.status.value} while downloading the update",
                    )
                }

                val totalBytes = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
                val channel = response.bodyAsChannel()
                val sink = SystemFileSystem.sink(partial).buffered()
                try {
                    val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                    while (true) {
                        val read = channel.readAvailable(buffer, 0, buffer.size)
                        if (read == -1) break
                        if (read == 0) {
                            yield()
                            continue
                        }
                        sink.write(buffer, 0, read)
                        bytesWritten += read
                        onProgress(bytesWritten, totalBytes)
                    }
                    sink.flush()
                } finally {
                    sink.close()
                }

                if (totalBytes > 0L && bytesWritten != totalBytes) {
                    throw UpdateException(
                        UpdateStage.Download,
                        "Incomplete download: $bytesWritten of $totalBytes bytes",
                    )
                }
            }
            SystemFileSystem.atomicMove(partial, destination)
            return bytesWritten
        } catch (e: Exception) {
            removeIfExists(partial)
            throw e
        }
    }

    override fun close() {
        client.close()
    }

    private fun removeIfExists(path: Path) {
        if (SystemFileSystem.exists(path)) {
            runCatching { SystemFileSystem.delete(path) }
        }
    }

    private companion object {
        const val USER_AGENT = "KmpUpdater/1.0 (+https://github.com/kmpupdater)"
        const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
        const val PARTIAL_SUFFIX = ".part"
    }
}

/**
 * Builds the Ktor client for the current platform (OkHttp on Android, CIO on
 * desktop). Public so projects with special networking needs can customize it
 * before passing it to [KtorUpdateHttpClient].
 */
expect fun defaultPlatformHttpClient(config: UpdateConfig): HttpClient

/** Applies redirect/timeout settings shared by every Ktor engine. */
internal fun <T : io.ktor.client.engine.HttpClientEngineConfig> io.ktor.client.HttpClientConfig<T>.configureForUpdater(
    config: UpdateConfig,
) {
    expectSuccess = false
    followRedirects = true
    install(HttpTimeout) {
        connectTimeoutMillis = config.connectTimeoutMillis
        requestTimeoutMillis = config.requestTimeoutMillis
        socketTimeoutMillis = config.requestTimeoutMillis
    }
}

/** Current wall-clock time in milliseconds (used for cache busting). */
internal expect fun currentTimeMillis(): Long
