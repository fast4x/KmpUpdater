package io.github.kmpupdater

/** Phase in which an update error happened. */
enum class UpdateStage {
    Check,
    Download,
    Install,
}

/** Error raised by [AppUpdater]; [stage] tells the UI which action failed. */
class UpdateException(
    val stage: UpdateStage,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Details of the release found by [AppUpdater.checkForUpdate]. */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val productName: String = "",
    val releaseNotes: String? = null,
    val downloadUrl: String,
) {
    fun describe(): String =
        if (versionCode > 0L) "$versionName ($versionCode)" else versionName
}

/**
 * Observable state of the update flow. It is exposed as
 * `StateFlow<UpdateStatus>` by [AppUpdater] and can be rendered by any UI.
 */
sealed interface UpdateStatus {

    /** Nothing started yet, or explicitly reset/dismissed. */
    data object Idle : UpdateStatus

    /** Fetching and parsing the version file. */
    data object Checking : UpdateStatus

    /** The installed version is already the newest one. */
    data class UpToDate(val currentVersion: VersionInfo) : UpdateStatus

    /** A newer release exists and can be downloaded. */
    data class Available(val update: UpdateInfo) : UpdateStatus

    /** Download in progress. [totalBytes] is `-1` when the server sent no length. */
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : UpdateStatus {
        val progress: Float
            get() = if (totalBytes > 0L) {
                (bytesDownloaded.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }

        val percent: Int get() = (progress * 100f).toInt()
    }

    /** Installer fully downloaded and saved on disk. */
    data class Downloaded(
        val filePath: String,
        val update: UpdateInfo,
    ) : UpdateStatus

    /** The platform installer is being launched. */
    data object Installing : UpdateStatus

    /** Something went wrong; [message] is ready to be shown to the user. */
    data class Failed(
        val stage: UpdateStage,
        val message: String,
        val cause: Throwable? = null,
    ) : UpdateStatus
}
