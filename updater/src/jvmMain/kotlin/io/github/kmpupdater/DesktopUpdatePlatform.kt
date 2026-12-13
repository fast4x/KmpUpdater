package io.github.kmpupdater

import java.awt.Desktop
import java.io.File

/**
 * Desktop (Windows / macOS / Linux) implementation of [UpdatePlatform].
 *
 * Installation strategy: the downloaded artifact is opened with the OS
 * handler (MSI -> Windows installer, DMG/PKG -> macOS installer, DEB/RPM/
 * AppImage -> package manager or AppImage runner), with a native command
 * fallback (`cmd start`, `open`, `xdg-open`) for environments where
 * [Desktop] is not available.
 *
 * @param fallbackVersion version used when neither a system property nor the
 *   jar manifest provides one (e.g. while running from the IDE). Pass the
 *   `VERSION` constant already compiled in the app.
 * @param versionPropertyName optional custom `-D` property set by the app
 *   launcher, checked before `jpackage.app-version`.
 */
class DesktopUpdatePlatform(
    private val fallbackVersion: VersionInfo = VersionInfo(0L, "0.0.0"),
    private val versionPropertyName: String? = null,
) : UpdatePlatform {

    override val platformName: String = detectPlatformName()

    override val archName: String = detectArch()

    override fun currentVersion(): VersionInfo =
        DesktopVersionProbe.detect(fallbackVersion, versionPropertyName)

    override fun downloadDirectory(): String {
        val directory = File(System.getProperty("user.home"), ".kmpupdater/downloads")
        if (!directory.exists()) directory.mkdirs()
        return directory.absolutePath
    }

    override fun canInstall(): Boolean = true

    override fun openInstallPermissionSettings(): Boolean = false

    override suspend fun startInstall(filePath: String) {
        val file = File(filePath)
        if (!file.isFile) {
            throw UpdateException(UpdateStage.Install, "Downloaded file not found: $filePath")
        }

        // AppImages must be executable before being launched.
        if (file.name.endsWith(".AppImage", ignoreCase = true)) {
            file.setExecutable(true)
        }

        if (openWithDesktop(file)) return

        val command = when (platformName) {
            "Windows" -> listOf("cmd", "/c", "start", "", file.absolutePath)
            "macOS" -> listOf("open", file.absolutePath)
            else -> listOf("xdg-open", file.absolutePath)
        }

        try {
            ProcessBuilder(command).start()
        } catch (e: Exception) {
            throw UpdateException(
                UpdateStage.Install,
                "Unable to launch the installer (${command.first()}): ${e.message}",
                e,
            )
        }
    }

    private fun openWithDesktop(file: File): Boolean = runCatching {
        if (!Desktop.isDesktopSupported()) return false
        val desktop = Desktop.getDesktop()
        if (!desktop.isSupported(Desktop.Action.OPEN)) return false
        desktop.open(file)
        true
    }.getOrDefault(false)

    companion object {
        private fun detectPlatformName(): String {
            val os = System.getProperty("os.name", "").lowercase()
            return when {
                os.contains("win") -> "Windows"
                os.contains("mac") || os.contains("darwin") -> "macOS"
                os.contains("nux") || os.contains("nix") || os.contains("aix") -> "Linux"
                else -> System.getProperty("os.name", "Unknown")
            }
        }

        private fun detectArch(): String {
            val arch = System.getProperty("os.arch", "").lowercase()
            return when {
                arch.contains("aarch64") || arch == "arm64" -> "arm64"
                arch.contains("arm") -> "arm"
                arch == "x86_64" || arch == "amd64" -> "x86_64"
                arch == "x86" || arch == "i386" || arch == "i686" -> "x86"
                else -> arch.ifBlank { "unknown" }
            }
        }
    }
}

/**
 * Convenience factory for desktop/JVM projects.
 *
 * ```
 * val updater = createDesktopUpdater(
 *     config = UpdateConfig(versionFileUrl = ..., downloadUrlTemplate = ...),
 *     fallbackVersion = VersionInfo(0, "1.4.0"),
 * )
 * ```
 */
fun createDesktopUpdater(
    config: UpdateConfig,
    fallbackVersion: VersionInfo = VersionInfo(0L, "0.0.0"),
    platform: UpdatePlatform = DesktopUpdatePlatform(fallbackVersion),
    httpClient: UpdateHttpClient = KtorUpdateHttpClient(config),
): AppUpdater = AppUpdater(config, platform, httpClient)
