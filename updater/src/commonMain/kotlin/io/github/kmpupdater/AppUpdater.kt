package io.github.kmpupdater

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * Orchestrates the whole update flow and exposes it as [state].
 *
 * Typical usage:
 * ```
 * val updater = createAndroidUpdater(context, config)   // or createDesktopUpdater(config)
 * val status = updater.checkForUpdate()
 * if (status is UpdateStatus.Available) updater.downloadAndInstall()
 * ```
 *
 * All public functions are `suspend` and cancellable: running them inside a
 * `LaunchedEffect`, `LifecycleScope` or `rememberCoroutineScope` is enough to
 * stop a download when the caller goes away.
 */
class AppUpdater(
    val config: UpdateConfig,
    private val platform: UpdatePlatform,
    private val httpClient: UpdateHttpClient = KtorUpdateHttpClient(config),
) {

    private val _state = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)

    /** Observable state for any UI (Compose, SwiftUI, ...). */
    val state: StateFlow<UpdateStatus> = _state.asStateFlow()

    private var lastUpdate: UpdateInfo? = null

    /** Version of the app asking for updates. */
    val currentVersion: VersionInfo
        get() = config.currentVersionOverride
            ?: runCatching { platform.currentVersion() }
                .getOrElse { VersionInfo() }

    /** Name of the platform used to resolve `{platform}`. */
    val platformName: String get() = config.platformName ?: platform.platformName

    /** `true` when the platform is allowed to launch its installer. */
    fun canInstall(): Boolean = runCatching { platform.canInstall() }.getOrDefault(false)

    /** Last update found by [checkForUpdate], if any. */
    fun lastKnownUpdate(): UpdateInfo? = lastUpdate

    /**
     * Downloads and parses the version file.
     *
     * @return the terminal state of the check: [UpdateStatus.Available],
     *   [UpdateStatus.UpToDate] or [UpdateStatus.Failed] (stage
     *   [UpdateStage.Check]).
     */
    suspend fun checkForUpdate(): UpdateStatus {
        _state.value = UpdateStatus.Checking
        log("checking updates from ${config.versionFileUrl}")
        return try {
            val body = httpClient.fetchText(withCacheBuster(config.versionFileUrl))
            val manifest = UpdateManifestParser.parse(body)
                ?: throw UpdateException(UpdateStage.Check, "The version file is empty or malformed")

            val current = currentVersion
            log("remote=${manifest.toVersionInfo().describe()} local=${current.describe()}")

            if (isNewer(manifest, current)) {
                val update = UpdateInfo(
                    versionCode = manifest.versionCode,
                    versionName = manifest.normalizedVersionName(),
                    productName = manifest.productName,
                    releaseNotes = manifest.releaseNotes,
                    downloadUrl = config.resolveDownloadUrl(manifest, platform),
                )
                lastUpdate = update
                log("update available: ${update.describe()} -> ${update.downloadUrl}")
                UpdateStatus.Available(update).also { _state.value = it }
            } else {
                log("already up to date")
                UpdateStatus.UpToDate(current).also { _state.value = it }
            }
        } catch (e: CancellationException) {
            _state.value = UpdateStatus.Idle
            throw e
        } catch (e: Exception) {
            fail(UpdateStage.Check, "Unable to check for updates", e)
        }
    }

    /**
     * Downloads the release found by [checkForUpdate] into the platform
     * download directory.
     *
     * @return the absolute path of the downloaded installer.
     * @throws UpdateException when the check has not been performed yet or the
     *   download fails.
     */
    suspend fun download(): String {
        val update = lastUpdate ?: throw UpdateException(
            UpdateStage.Check,
            "No update available: call checkForUpdate() first",
        )

        val destinationDirectory = config.downloadDirectory?.takeIf { it.isNotBlank() }
            ?: try {
                platform.downloadDirectory()
            } catch (e: Exception) {
                throw failThrowing(UpdateStage.Download, "Unable to resolve the download directory", e)
            }

        val targetPath = joinPath(destinationDirectory, sanitizeFileName(resolveFileName(update)))
        _state.value = UpdateStatus.Downloading(0L, -1L)
        log("downloading ${update.downloadUrl} -> $targetPath")

        var lastReportedPercent = -1
        var lastReportedBytes = 0L
        try {
            httpClient.download(update.downloadUrl, targetPath) { downloaded, total ->
                val percent = if (total > 0L) ((downloaded * 100L) / total).toInt() else -1
                val shouldReport = if (total > 0L) {
                    percent != lastReportedPercent
                } else {
                    downloaded - lastReportedBytes >= UNKNOWN_LENGTH_STEP_BYTES
                }
                if (shouldReport) {
                    lastReportedPercent = percent
                    lastReportedBytes = downloaded
                    _state.value = UpdateStatus.Downloading(downloaded, total)
                }
            }
            _state.value = UpdateStatus.Downloaded(targetPath, update)
            log("download completed: $targetPath")
            return targetPath
        } catch (e: CancellationException) {
            runCatching { deleteFile(targetPath) }
            _state.value = UpdateStatus.Idle
            throw e
        } catch (e: Exception) {
            runCatching { deleteFile(targetPath) }
            throw failThrowing(UpdateStage.Download, "Unable to download the update", e)
        }
    }

    /**
     * Launches the platform installer for [filePath].
     *
     * On Android, when the "install unknown apps" permission is missing, the
     * state becomes [UpdateStatus.Failed] with stage [UpdateStage.Install];
     * call [openInstallPermissionSettings] and retry.
     */
    suspend fun install(filePath: String) {
        if (!canInstall()) {
            throw failThrowing(UpdateStage.Install, INSTALL_PERMISSION_MESSAGE)
        }
        if (!fileExists(filePath)) {
            throw failThrowing(UpdateStage.Install, "Downloaded file not found: $filePath")
        }

        _state.value = UpdateStatus.Installing
        log("launching installer for $filePath")
        try {
            platform.startInstall(filePath)
            _state.value = UpdateStatus.Idle
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw failThrowing(UpdateStage.Install, "Unable to launch the installer", e)
        }
    }

    /**
     * Convenience: checks the unknown-sources permission, downloads the update
     * and launches the installer.
     *
     * @throws UpdateException if any step fails.
     */
    suspend fun downloadAndInstall() {
        if (!canInstall()) {
            throw failThrowing(UpdateStage.Install, INSTALL_PERMISSION_MESSAGE)
        }
        val path = download()
        install(path)
    }

    /**
     * Opens the system screen to allow installs from unknown sources.
     * @return `true` when a screen was opened.
     */
    fun openInstallPermissionSettings(): Boolean =
        runCatching { platform.openInstallPermissionSettings() }.getOrDefault(false)

    /** Goes back to [UpdateStatus.Idle] (e.g. the user pressed "Later"). */
    fun reset() {
        _state.value = UpdateStatus.Idle
    }

    /**
     * Releases the resources held by the HTTP client (cancels connections and
     * stops the engine threads). Call it when the updater is no longer needed
     * (e.g. in `DisposableEffect(updater) { onDispose { updater.close() } }`).
     * The instance cannot be used for new checks after this call.
     */
    fun close() {
        runCatching { httpClient.close() }
    }

    private fun isNewer(manifest: UpdateManifest, current: VersionInfo): Boolean {
        if (manifest.versionCode > 0L && current.versionCode > 0L) {
            return manifest.versionCode > current.versionCode
        }
        val remoteName = manifest.normalizedVersionName()
        if (remoteName.isBlank()) return false
        return isVersionNameNewer(remoteName, current.versionName)
    }

    private fun resolveFileName(update: UpdateInfo): String {
        val urlFileName = update.downloadUrl.substringBefore('?').substringAfterLast('/')
        val extension = config.fileExtension
            ?.trim()
            ?.removePrefix(".")
            ?.takeIf { it.isNotBlank() }
            ?: urlFileName.substringAfterLast('.', "")
                .takeIf { it.isNotBlank() && it.length <= 8 }

        val base = config.fileName.ifBlank { "app-update" }
        return if (extension != null && !base.endsWith(".$extension", ignoreCase = true)) {
            "$base.$extension"
        } else {
            base
        }
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app-update" }

    private fun joinPath(directory: String, fileName: String): String =
        directory.trimEnd('/', '\\') + "/" + fileName

    private fun fileExists(filePath: String): Boolean =
        runCatching { SystemFileSystem.exists(Path(filePath)) }.getOrDefault(false)

    private fun deleteFile(filePath: String) {
        val path = Path(filePath)
        if (SystemFileSystem.exists(path)) SystemFileSystem.delete(path)
    }

    private fun withCacheBuster(url: String): String {
        if (!config.cacheBusting) return url
        val separator = if (url.contains('?')) '&' else '?'
        return "$url${separator}t=${currentTimeMillis()}"
    }

    private fun fail(stage: UpdateStage, message: String, cause: Throwable): UpdateStatus {
        val detail = cause.message?.takeIf { it.isNotBlank() }?.let { "$message: $it" } ?: message
        log("$stage error -> $detail")
        val error = if (cause is UpdateException) cause else UpdateException(stage, detail, cause)
        return UpdateStatus.Failed(stage, error.message ?: detail, error).also { _state.value = it }
    }

    private fun failThrowing(
        stage: UpdateStage,
        message: String,
        cause: Throwable? = null,
    ): UpdateException {
        val detail = cause?.message?.takeIf { it.isNotBlank() }?.let { "$message: $it" } ?: message
        val error = UpdateException(stage, detail, cause)
        log("$stage error -> $detail")
        _state.value = UpdateStatus.Failed(stage, detail, error)
        return error
    }

    private fun log(message: String) {
        if (config.debugLogging) println("[KmpUpdater] $message")
    }

    private companion object {
        const val UNKNOWN_LENGTH_STEP_BYTES = 512L * 1024L
        const val INSTALL_PERMISSION_MESSAGE =
            "Installation from unknown sources is not allowed. " +
                "Grant the permission and try again."
    }
}
