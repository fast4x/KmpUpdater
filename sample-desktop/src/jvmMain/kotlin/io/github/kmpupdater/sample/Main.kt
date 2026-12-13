package io.github.kmpupdater.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.kmpupdater.UpdateConfig
import io.github.kmpupdater.VersionInfo
import io.github.kmpupdater.compose.UpdateDialog
import io.github.kmpupdater.createDesktopUpdater
import kotlinx.coroutines.launch

/**
 * Minimal desktop sample.
 *
 * The demo feed points to a REAL version file (fast4x/CentralUpdates) while the
 * download template is a placeholder: the check therefore succeeds and shows
 * the "update available" dialog, and the download demonstrates the error path.
 * Replace both URLs with your own repo to get the full flow.
 */
fun main() = application {
    val updater = remember {
        createDesktopUpdater(
            config = demoUpdateConfig(),
            fallbackVersion = VersionInfo(0L, "0.0.0"),
        )
    }

    var showDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Window(onCloseRequest = ::exitApplication, title = "KmpUpdater - desktop sample") {
        MaterialTheme {
            val state by updater.state.collectAsState()

            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("KmpUpdater - desktop sample", style = MaterialTheme.typography.headlineSmall)
                Text("Installed version: ${updater.currentVersion.describe()}")
                Text("Platform: ${updater.platformName}")
                Text("State: ${state::class.simpleName}")

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showDialog = true }) {
                        Text("Check for updates")
                    }
                    OutlinedButton(onClick = { scope.launch { updater.checkForUpdate() } }) {
                        Text("Check only")
                    }
                }

                if (showDialog) {
                    UpdateDialog(
                        updater = updater,
                        checkOnStart = true,
                        onDismiss = { showDialog = false },
                    )
                }
            }
        }
    }
}

private fun demoUpdateConfig(): UpdateConfig = UpdateConfig(
    // Real file, same format used by RiPlay and fast4x/CentralUpdates.
    versionFileUrl =
        "https://raw.githubusercontent.com/fast4x/CentralUpdates/main/updates/VersionCode-Ri.ver",
    // Placeholder: replace with your release asset URL.
    downloadUrlTemplate =
        "https://github.com/your-user/your-repo/releases/download/v{versionName}/YourApp-v{versionName}-{platform}.zip",
    fileName = "sample-update",
    fileExtension = "zip",
    // Force a "newer" local version so the demo always finds an update.
    currentVersionOverride = VersionInfo(42L, "0.0.42"),
    debugLogging = true,
)
