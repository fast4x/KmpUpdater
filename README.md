# KmpUpdater

Reusable **Kotlin Multiplatform library** (Android + Desktop/JVM) that adds
"check for updates → download → install" to any app, driven by **one small
version file published in a git repository** (the same approach used by
RiPlay and fast4x/CentralUpdates).

```
repo file  ──►  check (StateFlow)  ──►  download (progress)  ──►  installer
VersionCode-App.ver                    APK / MSI / DMG / DEB / RPM / AppImage
```

## Features

- Version file in **plain text (key/value or `code-version-product`) or flat JSON**
- Automatic old-format compatibility: `117-0.8.8-RiPlay`, `43-v0.0.43-Ri`
- Version comparison by **versionCode** (Android) or **semantic version name**
  (desktop), with `v` prefix support
- Check, download with **progress**, install orchestrated by `AppUpdater`
  and exposed as `StateFlow<UpdateStatus>`
- Cancellable `suspend` API; no hidden coroutine scope
- Pluggable **HTTP client** (Ktor by default: OkHttp on Android, CIO on desktop)
- Pluggable **platform** (`UpdatePlatform`) for new OSes, custom installers or tests
- Android: downloads APK, ships its **own FileProvider** + `REQUEST_INSTALL_PACKAGES`,
  handles "install unknown apps" permission, opens the system installer
- Desktop: downloads the OS installer, opens MSI/DMG/PKG/DEB/RPM/AppImage,
  resolves the installed version from `jpackage.app-version` / jar manifest
  with a compile-time fallback
- Ready-to-use **Compose Multiplatform dialog** (`UpdateDialog`) with
  customizable/localizable texts
- Zero configuration in the host app manifest (merged automatically)

## Modules

| Module | Artifact | Content |
|---|---|---|
| `:updater` | `io.github.kmpupdater:updater` | core logic, Android + JVM platform implementations |
| `:updater-compose` | `io.github.kmpupdater:updater-compose` | `UpdateDialog` (Compose Multiplatform) |
| `:sample-android` | – | working Android sample |
| `:sample-desktop` | – | working Compose Desktop sample |

## Quick start (Android)

```kotlin
val updater = createAndroidUpdater(
    context = applicationContext,          // app context is kept, no leak
    config = UpdateConfig(
        versionFileUrl =
            "https://raw.githubusercontent.com/fast4x/CentralUpdates/main/updates/VersionCode-RiPlay.ver",
        downloadUrlTemplate =
            "https://github.com/fast4x/RiPlay/releases/download/v{versionName}/RiPlay-v{versionName}-Android-{variant}.apk",
        variant = "full",                  // build flavor -> {variant}
        fileName = "riplay-update",
        fileExtension = "apk",
    ),
)

// Compose UI (Android + Desktop):
if (showDialog) {
    UpdateDialog(updater = updater, onDismiss = { showDialog = false })
}

// or headless:
val status = updater.checkForUpdate()
if (status is UpdateStatus.Available) updater.downloadAndInstall()
```

## Quick start (Compose Desktop)

```kotlin
val updater = createDesktopUpdater(
    config = UpdateConfig(
        versionFileUrl =
            "https://raw.githubusercontent.com/fast4x/RiPlay/main/updatedVersion/updatedVersionCode.ver",
        downloadUrlTemplate =
            "https://github.com/fast4x/RiPlay/releases/download/v{versionName}/RiPlay-v{versionName}-Windows.msi",
        fileName = "riplay-update",
    ),
    // used when the app runs from the IDE and jpackage/manifest cannot provide it
    fallbackVersion = VersionInfo(0, "0.8.8"),
)
```

## The version file in the repository

Create a small file (for example `updatedVersion/updatedVersionCode.ver`) and
update it in your release workflow. Format at your choice:

```ini
# recommended: key/value, multi-line friendly
versionCode=118
versionName=0.8.9
product=RiPlay
notes=Bug fixes and new player UI
```

```text
# legacy one-liner (RiPlay / CentralUpdates format)
118-0.8.9-RiPlay
```

```json
{ "versionCode": 118, "versionName": "0.8.9", "product": "RiPlay" }
```

Read the full grammar in [docs/version-file.md](docs/version-file.md), including
`117-0.8.9-rc.1-RiPlay` handling (hyphens inside version names) and the CI
snippet that updates the file on every release. An Italian, RiPlay-specific
integration guide is available in
[docs/integrazione-riplay.md](docs/integrazione-riplay.md).

The central-repo layout is supported too:

```
fast4x/CentralUpdates/updates/VersionCode-Ri.ver        -> 43-v0.0.43-Ri
fast4x/CentralUpdates/updates/VersionCode-RiEqualizer.ver
```

## Download URL template

Placeholders resolved by `UpdateConfig.resolveDownloadUrl`:

| Placeholder | Value |
|---|---|
| `{versionCode}` | version code from the file (`118`) |
| `{versionName}` | version name without leading `v` (`0.8.9`) |
| `{versionWithV}` | `v` + version name (`v0.8.9`) |
| `{productName}` | product field of the file |
| `{platform}` | `Android`, `Windows`, `macOS`, `Linux` (or `UpdateConfig.platformName`) |
| `{arch}` | `arm64`, `x86_64`, `x86`, `arm` (or `UpdateConfig.archName`) |
| `{variant}` | `UpdateConfig.variant` (e.g. `full` / `foss`) |

## Android requirements

Nothing to add manually: the `:updater` manifest merges

- `INTERNET`
- `REQUEST_INSTALL_PACKAGES`
- a `FileProvider` with authority **`${applicationId}.kmpupdater.fileprovider`**
  and paths for `Download/autoupdate`, `files/autoupdate`, `cache/autoupdate`.

The host app FileProvider (e.g. `${applicationId}.provider`) can coexist.
`AndroidUpdatePlatform` checks `canRequestPackageInstalls()` and exposes
`openInstallPermissionSettings()`; `UpdateDialog` handles this automatically.

## Desktop requirements

- `UpdateConfig.fileExtension` is optional: the extension is taken from the URL.
- The installed version is resolved in this order: custom property
  (`DesktopUpdatePlatform(versionPropertyName = "myapp.version")`),
  `jpackage.app-version`, jar manifest `Implementation-Version`/`App-Version`,
  then `fallbackVersion`.
- Downloads go to `~/.kmpupdater/downloads`; the installer is opened with the
  OS handler and native fallbacks (`cmd start`, `open`, `xdg-open`).

## Customization

```kotlin
// Custom texts / localization
UpdateDialog(
    updater = updater,
    strings = UpdateDialogStrings(
        availableTitle = "Aggiornamento disponibile",
        downloadAndInstall = "Scarica e installa",
        later = "Più tardi",
        downloadingProgress = { "Scaricamento $it%" },
    ),
)

// Custom HTTP layer (proxy, auth headers, tests)
class MyHttpClient(
    private val delegate: UpdateHttpClient = KtorUpdateHttpClient(config),
) : UpdateHttpClient {
    override suspend fun fetchText(url: String) = delegate.fetchText(url)
    override suspend fun download(
        url: String,
        destinationPath: String,
        onProgress: (Long, Long) -> Unit,
    ) = delegate.download(url, destinationPath, onProgress)
}

// Custom platform (e.g. a different installer strategy)
object MyPlatform : UpdatePlatform { /* ... */ }
```

Every state is a `StateFlow<UpdateStatus>` value:
`Idle`, `Checking`, `UpToDate`, `Available`, `Downloading(bytes, total)`,
`Downloaded(path)`, `Installing`, `Failed(stage, message)`.

## Use the library in another project

Option A – copy the two modules (`updater`, `updater-compose`) into the project
and add them to `settings.gradle.kts`:

```kotlin
include(":updater", ":updater-compose")
```

Option B – Gradle **composite build** (library kept in its own repo):

```kotlin
// settings.gradle.kts of the consuming project
includeBuild("../KmpUpdater") {
    dependencySubstitution {
        substitute(module("io.github.kmpupdater:updater"))
            .using(project(":updater"))
        substitute(module("io.github.kmpupdater:updater-compose"))
            .using(project(":updater-compose"))
    }
}
```

Option C – publish to a Maven repository/local: apply `maven-publish` to the two
library modules, configure the publications for the `android` and `jvm`
Kotlin targets if your AGP version does not create them automatically, then run
`./gradlew publishToMavenLocal`. The `group`/`version` to advertise are
`io.github.kmpupdater` / `1.0.0` (see the artifact names above).

## How the library maps to RiPlay's implementation

| RiPlay | KmpUpdater |
|---|---|
| `UpdateViewModel.checkForUpdate` (HttpURLConnection) | `AppUpdater.checkForUpdate` (Ktor, redirects + timeout, cache-busting) |
| `UpdateState` data class | `UpdateStatus` sealed interface |
| `downloadApkFromConnection` (manual redirect, 4 KB buffer) | `KtorUpdateHttpClient.download` (`.part` file, atomic move, Ktor redirects) |
| `installApk` + `FileProvider` + host manifest provider | `AndroidUpdatePlatform.startInstall` + library manifest |
| `UpdateDialog` with app colors/strings | `UpdateDialog` + `UpdateDialogStrings` |
| `DesktopUpdateChecker` version probing | `DesktopVersionProbe` + `DesktopUpdatePlatform` |
| `installerDownloadUrl` per OS | URL template placeholders `{platform}` / `{arch}` |

## Build & test

```bash
./gradlew :updater:jvmTest
./gradlew :updater:assembleDebug
./gradlew :updater-compose:compileKotlinJvm
./gradlew :sample-desktop:run
```

The samples use a demo feed and a placeholder download URL so that the check
succeeds out of the box while the download shows the error path; replace the
URLs with your own repository to exercise the full flow.

## Notes / limitations

- No signature or checksum verification is performed: serve the version file
  and the installers over HTTPS and, if needed, extend `UpdateHttpClient`.
- Android installation always shows the system installer (no silent install).
- Downloads are not resumed after a process restart (the `.part` file is
  discarded on the next attempt).
