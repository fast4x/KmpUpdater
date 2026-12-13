package io.github.kmpupdater

/**
 * Everything that differs between operating systems.
 *
 * Implementations shipped with the library:
 *  - `AndroidUpdatePlatform(context)` (androidMain)
 *  - `DesktopUpdatePlatform(fallbackVersion)` (jvmMain)
 *
 * Implement this interface to support a new platform (iOS, WASM, a custom
 * installer, a test double, ...) without touching the update logic.
 */
interface UpdatePlatform {

    /** Human readable OS name used in `{platform}`, e.g. `Android`, `Windows`. */
    val platformName: String

    /** CPU architecture used in `{arch}`, e.g. `arm64`, `x86_64`, `x86`. */
    val archName: String

    /** Version of the currently installed application. */
    fun currentVersion(): VersionInfo

    /** Absolute directory where the installer will be downloaded. */
    fun downloadDirectory(): String

    /**
     * `true` when the platform can launch its installer without user action
     * in system settings. On Android this maps to
     * `canRequestPackageInstalls()` (API 26+); desktop always returns `true`.
     */
    fun canInstall(): Boolean

    /**
     * Opens the OS screen where the user can grant "install unknown apps".
     * Returns `true` when a screen was opened (Android API 26+), `false` when
     * not applicable (desktop).
     */
    fun openInstallPermissionSettings(): Boolean

    /**
     * Launches the installer for the downloaded artifact (APK on Android,
     * MSI/DMG/DEB/RPM/AppImage on desktop).
     *
     * @throws UpdateException with [UpdateStage.Install] on failure.
     */
    suspend fun startInstall(filePath: String)
}
