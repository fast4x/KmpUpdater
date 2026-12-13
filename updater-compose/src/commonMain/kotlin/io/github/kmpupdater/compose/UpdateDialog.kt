package io.github.kmpupdater.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kmpupdater.AppUpdater
import io.github.kmpupdater.UpdateStage
import io.github.kmpupdater.UpdateStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.round

/**
 * Ready-to-use Compose Multiplatform dialog for [AppUpdater].
 *
 * It observes `updater.state` and shows the right step: update available,
 * download progress (with cancel), install, errors (with retry / open
 * settings). It is theme-agnostic (Material3 `AlertDialog`) and every text can
 * be localized via [UpdateDialogStrings].
 *
 * ```
 * var showUpdater by remember { mutableStateOf(false) }
 * if (showUpdater) {
 *     UpdateDialog(updater = updater, onDismiss = { showUpdater = false })
 * }
 * ```
 *
 * @param checkOnStart starts [AppUpdater.checkForUpdate] once when the dialog
 *   enters composition (only if the state is still Idle).
 * @param showCheckingDialog shows a progress dialog during the check; by
 *   default the dialog is invisible while checking to avoid flickering.
 * @param onNoUpdate invoked once when the check ends with
 *   [UpdateStatus.UpToDate] (e.g. to show a snackbar).
 */
@Composable
fun UpdateDialog(
    updater: AppUpdater,
    modifier: Modifier = Modifier,
    strings: UpdateDialogStrings = UpdateDialogStrings(),
    checkOnStart: Boolean = true,
    showCheckingDialog: Boolean = false,
    onDismiss: () -> Unit = {},
    onNoUpdate: () -> Unit = {},
) {
    val state by updater.state.collectAsState()
    val scope = rememberCoroutineScope()

    var dismissed by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloadedFilePath by remember { mutableStateOf<String?>(null) }
    var previousState by remember { mutableStateOf<UpdateStatus?>(null) }

    LaunchedEffect(updater) {
        if (checkOnStart && updater.state.value is UpdateStatus.Idle) {
            updater.checkForUpdate()
        }
    }

    LaunchedEffect(state) {
        when (val current = state) {
            is UpdateStatus.Available,
            is UpdateStatus.Downloading,
            is UpdateStatus.Failed,
            UpdateStatus.Installing,
            -> dismissed = false

            is UpdateStatus.Downloaded -> {
                downloadedFilePath = current.filePath
                dismissed = false
            }

            is UpdateStatus.UpToDate ->
                if (previousState !is UpdateStatus.UpToDate) onNoUpdate()

            // The installer has been launched: hide the dialog.
            UpdateStatus.Idle -> if (
                previousState is UpdateStatus.Installing || previousState is UpdateStatus.Downloaded
            ) {
                dismissed = true
                onDismiss()
            }

            else -> Unit
        }
        previousState = state
    }

    fun launchInstallFlow() {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            try {
                if (!updater.canInstall()) {
                    updater.openInstallPermissionSettings()
                    return@launch
                }
                updater.downloadAndInstall()
                // Installer launched: close deterministically, without relying
                // on Compose observing every intermediate StateFlow value.
                downloadJob = null
                dismissed = true
                updater.reset()
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // AppUpdater already published UpdateStatus.Failed.
            }
        }
    }

    fun close() {
        downloadJob?.cancel()
        downloadJob = null
        updater.reset()
        dismissed = true
        onDismiss()
    }

    if (dismissed) return

    when (val current = state) {
        UpdateStatus.Idle, is UpdateStatus.UpToDate, is UpdateStatus.Downloaded -> Unit

        UpdateStatus.Checking -> if (showCheckingDialog) {
            CheckingDialog(modifier = modifier, strings = strings)
        }

        is UpdateStatus.Available -> AvailableDialog(
            status = current,
            modifier = modifier,
            strings = strings,
            onInstall = { launchInstallFlow() },
            onLater = { close() },
        )

        is UpdateStatus.Downloading -> DownloadingDialog(
            status = current,
            modifier = modifier,
            strings = strings,
            onCancel = { close() },
        )

        UpdateStatus.Installing -> InstallingDialog(modifier = modifier, strings = strings)

        is UpdateStatus.Failed -> FailedDialog(
            status = current,
            modifier = modifier,
            strings = strings,
            onRetry = {
                when (current.stage) {
                    UpdateStage.Check -> scope.launch { updater.checkForUpdate() }
                    UpdateStage.Download -> launchInstallFlow()
                    UpdateStage.Install -> {
                        val path = downloadedFilePath
                        when {
                            !updater.canInstall() -> updater.openInstallPermissionSettings()
                            path != null -> scope.launch { runCatching { updater.install(path) } }
                            else -> launchInstallFlow()
                        }
                    }
                }
            },
            onOpenSettings = { updater.openInstallPermissionSettings() },
            onClose = { close() },
        )
    }
}

@Composable
private fun CheckingDialog(modifier: Modifier, strings: UpdateDialogStrings) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = {},
        title = { Text(strings.checkingTitle) },
        text = { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) },
        confirmButton = {},
    )
}

@Composable
private fun AvailableDialog(
    status: UpdateStatus.Available,
    modifier: Modifier,
    strings: UpdateDialogStrings,
    onInstall: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = {},
        title = { Text(strings.availableTitle) },
        text = {
            Column {
                Text(strings.availableMessage)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.versionFormat(status.update.versionName),
                    style = MaterialTheme.typography.titleMedium,
                )
                val notes = status.update.releaseNotes
                if (!notes.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(strings.notesTitle, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(notes, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onInstall) { Text(strings.downloadAndInstall) }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text(strings.later) }
        },
    )
}

@Composable
private fun DownloadingDialog(
    status: UpdateStatus.Downloading,
    modifier: Modifier,
    strings: UpdateDialogStrings,
    onCancel: () -> Unit,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = {},
        title = { Text(strings.downloadingTitle) },
        text = {
            Column {
                if (status.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { status.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(strings.downloadingProgress(status.percent))
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(formatBytes(status.bytesDownloaded))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) { Text(strings.cancel) }
        },
    )
}

@Composable
private fun InstallingDialog(modifier: Modifier, strings: UpdateDialogStrings) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = {},
        title = { Text(strings.installingTitle) },
        text = { Text(strings.installingMessage) },
        confirmButton = {},
    )
}

@Composable
private fun FailedDialog(
    status: UpdateStatus.Failed,
    modifier: Modifier,
    strings: UpdateDialogStrings,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = {},
        title = { Text(strings.errorTitle) },
        text = { Text(status.message) },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status.stage == UpdateStage.Install) {
                    TextButton(onClick = onOpenSettings) { Text(strings.openSettings) }
                }
                TextButton(onClick = onRetry) { Text(strings.retry) }
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(strings.close) }
        },
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${roundToSingleDecimal(bytes / 1024.0)} KB"
    else -> "${roundToSingleDecimal(bytes / (1024.0 * 1024.0))} MB"
}

private fun roundToSingleDecimal(value: Double): String {
    val rounded = round(value * 10.0) / 10.0
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        rounded.toString()
    }
}
