package io.github.kmpupdater.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import io.github.kmpupdater.UpdateConfig
import io.github.kmpupdater.UpdateStatus
import io.github.kmpupdater.VersionInfo
import io.github.kmpupdater.compose.UpdateDialog
import io.github.kmpupdater.createAndroidUpdater
import kotlinx.coroutines.launch

/**
 * Minimal Android sample.
 *
 * The demo feed points to a REAL version file (fast4x/CentralUpdates) while the
 * download template is a placeholder: the check succeeds and shows the dialog,
 * the download demonstrates the error path. Replace both URLs (and remove the
 * `currentVersionOverride`) to use your own releases.
 *
 * No manifest/FileProvider setup is required: the `updater` library merges its
 * own provider and permissions into the app.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val updater = createAndroidUpdater(
            context = applicationContext,
            config = demoUpdateConfig(),
        )

        setContent {
            MaterialTheme {
                val state by updater.state.collectAsState()
                var showDialog by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("KmpUpdater - Android sample", style = MaterialTheme.typography.headlineSmall)
                    Text("Installed version: ${updater.currentVersion.describe()}")
                    Text("Installer allowed: ${updater.canInstall()}")
                    Text(
                        "State: ${
                            when (val current = state) {
                                is UpdateStatus.Available -> "Available ${current.update.versionName}"
                                is UpdateStatus.Downloading -> "Downloading ${current.percent}%"
                                is UpdateStatus.Failed -> "Failed (${current.stage})"
                                else -> current::class.simpleName
                            }
                        }",
                    )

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
}

private fun demoUpdateConfig(): UpdateConfig = UpdateConfig(
    // Real file, same format used by RiPlay and fast4x/CentralUpdates.
    versionFileUrl =
        "https://raw.githubusercontent.com/fast4x/CentralUpdates/main/updates/VersionCode-Ri.ver",
    // Placeholder: replace with your APK release asset URL.
    downloadUrlTemplate =
        "https://github.com/your-user/your-repo/releases/download/v{versionName}/YourApp-v{versionName}-Android-{variant}.apk",
    variant = "full",
    fileName = "sample-update",
    fileExtension = "apk",
    // Force a "newer" local version so the demo always finds an update.
    currentVersionOverride = VersionInfo(42L, "0.0.42"),
    debugLogging = true,
)
