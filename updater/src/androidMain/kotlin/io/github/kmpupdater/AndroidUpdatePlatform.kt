package io.github.kmpupdater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/**
 * Android implementation of [UpdatePlatform].
 *
 * It reads the installed version from [android.content.pm.PackageManager],
 * downloads into `getExternalFilesDir(DIRECTORY_DOWNLOADS)/autoupdate`
 * (falling back to the internal `files/autoupdate`), shares the APK through the
 * library-owned FileProvider and launches the system package installer.
 *
 * The manifest of this library already declares the FileProvider with
 * authority `${applicationId}.kmpupdater.fileprovider` and the matching paths,
 * so the host app only needs the (merged) `REQUEST_INSTALL_PACKAGES`
 * permission.
 */
class AndroidUpdatePlatform(
    context: Context,
    private val fileProviderAuthority: String? = null,
) : UpdatePlatform {

    private val appContext: Context = context.applicationContext

    override val platformName: String = "Android"

    override val archName: String = normalizeAbi(Build.SUPPORTED_ABIS.firstOrNull())

    override fun currentVersion(): VersionInfo {
        @Suppress("DEPRECATION")
        val packageInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

        return VersionInfo(
            versionCode = versionCode,
            versionName = normalizeVersionName(packageInfo.versionName.orEmpty()),
        )
    }

    override fun downloadDirectory(): String {
        val base = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: appContext.filesDir
        val directory = File(base, DIRECTORY_NAME)
        if (!directory.exists()) directory.mkdirs()
        return directory.absolutePath
    }

    override fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()

    override fun openInstallPermissionSettings(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override suspend fun startInstall(filePath: String) {
        val file = File(filePath)
        if (!file.isFile) {
            throw UpdateException(UpdateStage.Install, "Downloaded file not found: $filePath")
        }

        val authority = fileProviderAuthority
            ?: "${appContext.packageName}$FILE_PROVIDER_AUTHORITY_SUFFIX"

        val uri = try {
            FileProvider.getUriForFile(appContext, authority, file)
        } catch (e: Exception) {
            throw UpdateException(
                UpdateStage.Install,
                "Unable to share the downloaded file with the installer: ${e.message}",
                e,
            )
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            appContext.startActivity(intent)
        } catch (e: Exception) {
            throw UpdateException(
                UpdateStage.Install,
                "No APK installer available on this device: ${e.message}",
                e,
            )
        }
    }

    companion object {
        /** Suffix of the FileProvider authority declared by this library. */
        const val FILE_PROVIDER_AUTHORITY_SUFFIX = ".kmpupdater.fileprovider"

        private const val DIRECTORY_NAME = "autoupdate"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

        private fun normalizeAbi(abi: String?): String = when (abi?.lowercase()) {
            null, "" -> "unknown"
            "arm64-v8a" -> "arm64"
            "armeabi-v7a", "armeabi" -> "arm"
            "x86_64" -> "x86_64"
            "x86" -> "x86"
            else -> abi
        }
    }
}

/**
 * Convenience factory for Android projects.
 *
 * ```
 * val updater = createAndroidUpdater(
 *     context = applicationContext,
 *     config = UpdateConfig(versionFileUrl = ..., downloadUrlTemplate = ...),
 * )
 * ```
 */
fun createAndroidUpdater(
    context: Context,
    config: UpdateConfig,
    platform: UpdatePlatform = AndroidUpdatePlatform(context),
    httpClient: UpdateHttpClient = KtorUpdateHttpClient(config),
): AppUpdater = AppUpdater(config, platform, httpClient)
