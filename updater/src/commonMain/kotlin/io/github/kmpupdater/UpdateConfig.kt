package io.github.kmpupdater

/**
 * Static configuration of the update flow for one application.
 *
 * @property versionFileUrl raw URL of the version file published in a repo,
 *   e.g.
 *   `https://raw.githubusercontent.com/fast4x/CentralUpdates/main/updates/VersionCode-RiPlay.ver`
 *   or `https://raw.githubusercontent.com/fast4x/RiPlay/main/updatedVersion/updatedVersionCode.ver`.
 * @property downloadUrlTemplate URL template of the installer asset. Supported
 *   placeholders (resolved from the version file and the platform):
 *   `{versionCode}`, `{versionName}` (leading `v` removed),
 *   `{versionWithV}` (`v0.8.9`), `{productName}`, `{platform}`
 *   (Android / Windows / macOS / Linux), `{arch}` (arm64 / x86_64 / x86 / ...),
 *   `{variant}` (build flavor, e.g. `full` / `foss`).
 *   Example (GitHub release):
 *   `https://github.com/you/app/releases/download/v{versionName}/App-v{versionName}-{platform}-{variant}.apk`
 * @property variant optional build flavor used to pick the right asset.
 * @property fileName base name of the downloaded file (extension is appended
 *   automatically from [fileExtension] or from the URL).
 * @property fileExtension optional extension override (e.g. `apk`, `msi`,
 *   `dmg`, `deb`, `rpm`, `AppImage`).
 * @property downloadDirectory optional absolute directory override; when
 *   `null` the platform default is used (Android:
 *   `getExternalFilesDir(DIRECTORY_DOWNLOADS)/autoupdate`,
 *   desktop: `~/.kmpupdater/downloads`).
 * @property connectTimeoutMillis connect timeout for the HTTP calls.
 * @property requestTimeoutMillis whole-request timeout for check/download.
 * @property cacheBusting adds a timestamp query parameter so GitHub raw/CDN
 *   caches never return a stale version file.
 * @property currentVersionOverride forces the "installed version" (useful for
 *   desktop builds where the runtime version cannot be probed, or in tests).
 * @property platformName overrides the platform name used in
 *   `downloadUrlTemplate` (`{platform}`).
 * @property archName overrides the architecture used in `downloadUrlTemplate`
 *   (`{arch}`).
 * @property debugLogging prints check/download steps to stdout.
 */
data class UpdateConfig(
    val versionFileUrl: String,
    val downloadUrlTemplate: String,
    val variant: String = "",
    val fileName: String = "app-update",
    val fileExtension: String? = null,
    val downloadDirectory: String? = null,
    val connectTimeoutMillis: Long = 10_000L,
    val requestTimeoutMillis: Long = 30_000L,
    val cacheBusting: Boolean = true,
    val currentVersionOverride: VersionInfo? = null,
    val platformName: String? = null,
    val archName: String? = null,
    val debugLogging: Boolean = false,
) {
    init {
        require(versionFileUrl.isNotBlank()) { "UpdateConfig.versionFileUrl must not be blank" }
        require(downloadUrlTemplate.isNotBlank()) { "UpdateConfig.downloadUrlTemplate must not be blank" }
    }

    /** Resolves [downloadUrlTemplate] for [manifest] on [platform]. */
    fun resolveDownloadUrl(manifest: UpdateManifest, platform: UpdatePlatform): String {
        val versionName = manifest.normalizedVersionName()
        return downloadUrlTemplate
            .replace("{versionCode}", manifest.versionCode.toString())
            .replace("{versionName}", versionName)
            .replace("{versionWithV}", "v$versionName")
            .replace("{productName}", manifest.productName)
            .replace("{platform}", platformName ?: platform.platformName)
            .replace("{arch}", archName ?: platform.archName)
            .replace("{variant}", variant)
    }
}
