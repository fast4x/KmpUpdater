package io.github.kmpupdater

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdaterTest {

    private val versionFile = "120-1.2.0-Demo"
    private val downloadTemplate =
        "https://github.com/demo/app/releases/download/v{versionName}/{productName}-v{versionName}-{platform}-{variant}.bin"

    private fun config(current: VersionInfo = VersionInfo(119L, "1.1.9")) = UpdateConfig(
        versionFileUrl = "https://example.test/version.ver",
        downloadUrlTemplate = downloadTemplate,
        variant = "full",
        fileName = "demo-update",
        fileExtension = "bin",
        currentVersionOverride = current,
        cacheBusting = false,
    )

    private fun platform(
        canInstall: Boolean = true,
        directory: String = "build/tmp/kmpupdater-tests/downloads",
    ) = FakePlatform(canInstall, directory)

    private fun http(
        body: String = versionFile,
        bytes: ByteArray = ByteArray(2048) { 7 },
    ) = FakeHttpClient(body, bytes)

    @Test
    fun reportsAvailableUpdateAndBuildsDownloadUrl() = runTest {
        val httpClient = http()
        val updater = AppUpdater(config(), platform(), httpClient)

        val status = updater.checkForUpdate()

        assertIs<UpdateStatus.Available>(status)
        assertEquals("1.2.0", status.update.versionName)
        assertEquals(120L, status.update.versionCode)
        assertEquals("Demo", status.update.productName)
        assertEquals(
            "https://github.com/demo/app/releases/download/v1.2.0/Demo-v1.2.0-Test-full.bin",
            status.update.downloadUrl,
        )
        assertEquals(1, httpClient.fetchCount)
    }

    @Test
    fun reportsUpToDateWhenRemoteIsNotNewer() = runTest {
        val updater = AppUpdater(
            config(current = VersionInfo(120L, "1.2.0")),
            platform(),
            http(),
        )

        val status = updater.checkForUpdate()

        assertIs<UpdateStatus.UpToDate>(status)
    }

    @Test
    fun downloadsToPlatformDirectoryWithProgress() = runTest {
        val testPlatform = platform(directory = "build/tmp/kmpupdater-tests/downloads")
        val updater = AppUpdater(config(), testPlatform, http())

        val states = mutableListOf<UpdateStatus>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            updater.state.collect { states += it }
        }

        updater.checkForUpdate()
        val path = updater.download()
        collector.cancel()

        assertTrue(path.endsWith("demo-update.bin"), path)
        assertTrue(SystemFileSystem.exists(Path(path)))
        assertTrue(
            states.any { it is UpdateStatus.Downloading && it.bytesDownloaded == 2048L },
            "expected a Downloading(2048) state, got $states",
        )
        assertTrue(
            states.any { it is UpdateStatus.Downloaded && it.filePath == path },
            "expected a Downloaded state, got $states",
        )
    }

    @Test
    fun downloadsAndInstallsThroughThePlatform() = runTest {
        val testPlatform = platform()
        val updater = AppUpdater(config(), testPlatform, http())
        updater.checkForUpdate()

        updater.downloadAndInstall()

        val installedPath = testPlatform.installedPath
        assertTrue(installedPath != null && installedPath.endsWith("demo-update.bin"))
        assertEquals(UpdateStatus.Idle, updater.state.value)
    }

    @Test
    fun failsInstallWhenUnknownSourcesAreNotAllowed() = runTest {
        val testPlatform = platform(canInstall = false)
        val updater = AppUpdater(config(), testPlatform, http())
        updater.checkForUpdate()

        val error = assertFailsWith<UpdateException> { updater.downloadAndInstall() }

        assertEquals(UpdateStage.Install, error.stage)
        assertNull(testPlatform.installedPath)
        val state = updater.state.value
        assertIs<UpdateStatus.Failed>(state)
        assertEquals(UpdateStage.Install, state.stage)
    }

    @Test
    fun failsCheckOnMalformedVersionFile() = runTest {
        val updater = AppUpdater(config(), platform(), http(body = "   \n# nothing\n"))

        val status = updater.checkForUpdate()

        assertIs<UpdateStatus.Failed>(status)
        assertEquals(UpdateStage.Check, status.stage)
    }

    @Test
    fun failedDownloadPublishesFailedState() = runTest {
        val httpClient = http().apply { failDownload = true }
        val updater = AppUpdater(config(), platform(), httpClient)
        updater.checkForUpdate()

        assertFailsWith<UpdateException> { updater.download() }

        val state = updater.state.value
        assertIs<UpdateStatus.Failed>(state)
        assertEquals(UpdateStage.Download, state.stage)
    }

    private class FakePlatform(
        private val installAllowed: Boolean,
        private val directory: String,
    ) : UpdatePlatform {
        override val platformName: String = "Test"
        override val archName: String = "x86_64"

        var installedPath: String? = null

        override fun currentVersion(): VersionInfo = VersionInfo(0L, "0.0.0")
        override fun downloadDirectory(): String = directory
        override fun canInstall(): Boolean = installAllowed
        override fun openInstallPermissionSettings(): Boolean = false

        override suspend fun startInstall(filePath: String) {
            installedPath = filePath
        }
    }

    private class FakeHttpClient(
        private val body: String,
        private val bytes: ByteArray,
    ) : UpdateHttpClient {
        var fetchCount = 0
        var failDownload = false

        override suspend fun fetchText(url: String): String {
            fetchCount++
            return body
        }

        override suspend fun download(
            url: String,
            destinationPath: String,
            onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
        ): Long {
            if (failDownload) throw UpdateException(UpdateStage.Download, "simulated failure")

            val path = Path(destinationPath)
            path.parent?.let { SystemFileSystem.createDirectories(it) }
            val sink = SystemFileSystem.sink(path).buffered()
            try {
                sink.write(bytes, 0, bytes.size)
                sink.flush()
            } finally {
                sink.close()
            }
            onProgress(bytes.size.toLong(), bytes.size.toLong())
            return bytes.size.toLong()
        }
    }
}
