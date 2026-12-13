package io.github.kmpupdater.compose

/**
 * All texts used by [UpdateDialog]. Override the ones you need to localize the
 * component without touching the library.
 *
 * ```kotlin
 * UpdateDialog(
 *     updater = updater,
 *     strings = UpdateDialogStrings(
 *         availableTitle = "Aggiornamento disponibile",
 *         downloadAndInstall = "Scarica e installa",
 *         later = "Più tardi",
 *     ),
 * )
 * ```
 */
data class UpdateDialogStrings(
    val checkingTitle: String = "Checking for updates",
    val availableTitle: String = "Update available",
    val availableMessage: String = "A new version of the app is available.",
    val versionFormat: (String) -> String = { "Version $it" },
    val notesTitle: String = "What's new",
    val downloadAndInstall: String = "Download and install",
    val later: String = "Later",
    val downloadingTitle: String = "Downloading update",
    val downloadingProgress: (Int) -> String = { "$it%" },
    val cancel: String = "Cancel",
    val installingTitle: String = "Installing update",
    val installingMessage: String = "The system installer will open in a moment.",
    val errorTitle: String = "Update error",
    val retry: String = "Retry",
    val close: String = "Close",
    val openSettings: String = "Open settings",
)
