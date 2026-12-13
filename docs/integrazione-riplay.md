# Integrare KmpUpdater in un progetto tipo RiPlay

Questa guida mostra la configurazione concreta per i progetti fast4x (Android
`full`/`foss` + desktop Compose/jpackage) e come sostituire l'attuale
`UpdateViewModel` / `UpdateDialog` / `DesktopUpdateChecker`.

## 1. Aggiungere i moduli

Copia `updater/` e `updater-compose/` nel progetto e aggiungi in
`settings.gradle.kts`:

```kotlin
include(":updater")
include(":updater-compose")
```

Nelle dipendenze dell'app Android (`androidApp/build.gradle.kts`):

```kotlin
dependencies {
    implementation(project(":updater"))
    implementation(project(":updater-compose")) // solo se usi il dialog Compose
}
```

Nel modulo desktop (`composeApp/build.gradle.kts`):

```kotlin
commonMain.dependencies {
    implementation(project(":updater"))
    implementation(project(":updater-compose"))
}
```

## 2. Versione nel repository

Riusa esattamente il meccanismo attuale:

| Progetto | File |
|---|---|
| RiPlay (nel repo app) | `updatedVersion/updatedVersionCode.ver` → `117-0.8.8-RiPlay` |
| CentralUpdates (repo centrale) | `updates/VersionCode-Ri.ver` → `43-v0.0.43-Ri` |

Il parser accetta entrambi i formati, piú il formato `chiave=valore`:

```ini
versionCode=118
versionName=0.8.9-rc.1
product=RiPlay
notes=Correzioni e nuova UI del player
```

Nota: con il formato legacy `117-0.8.9-rc.1-RiPlay` il nome versione viene
ricostruito correttamente (primo segmento = codice, ultimo = prodotto).

## 3. Android - variante `full`

```kotlin
val updater = createAndroidUpdater(
    context = applicationContext,
    config = UpdateConfig(
        versionFileUrl =
            "https://raw.githubusercontent.com/fast4x/RiPlay/main/updatedVersion/updatedVersionCode.ver",
        downloadUrlTemplate =
            "https://github.com/fast4x/RiPlay/releases/download/v{versionName}/RiPlay-v{versionName}-Android-{variant}.apk",
        variant = "full",
        fileName = "riplay-update",
        fileExtension = "apk",
    ),
)
```

## 4. Android - variante `foss`

Identica, con `variant = "foss"`. Per disattivare il controllo (impostazione
`CheckUpdateState.Disabled`) semplicemente non creare/chiamare l'updater.
Per la modalitá "solo controllo" (`OnlyCheck`) mostra il dialog ma non
richiamare `downloadAndInstall()`: puoi aprire la pagina release con
`Intent(Intent.ACTION_VIEW, "https://github.com/fast4x/RiPlay/releases/latest".toUri())`.

## 5. Desktop (jpackage)

Il nome asset dipende dal sistema operativo; scegli il template in base a
`DesktopUpdatePlatform().platformName` (oppure usa `UpdateConfig.platformName`):

```kotlin
val platform = DesktopUpdatePlatform(fallbackVersion = VersionInfo(0, DesktopAppInfo.VERSION))

val config = UpdateConfig(
    versionFileUrl =
        "https://raw.githubusercontent.com/fast4x/RiPlay/main/updatedVersion/updatedVersionCode.ver",
    downloadUrlTemplate = when (platform.platformName) {
        "Windows" -> "https://github.com/fast4x/RiPlay/releases/download/v{versionName}/RiPlay-v{versionName}-Windows.msi"
        "macOS"   -> "https://github.com/fast4x/RiPlay/releases/download/v{versionName}/RiPlay-v{versionName}-macOS-{arch}.dmg"
        else      -> "https://github.com/fast4x/RiPlay/releases/download/v{versionName}/RiPlay-v{versionName}-Linux.deb"
    },
    fileName = "riplay-update",
)

val updater = AppUpdater(config, platform)
```

Per Linux RPM basta cambiare `.deb` in `.rpm` (oppure passare
`fileExtension = "rpm"` e usare un template senza estensione).

La versione installata viene letta da `jpackage.app-version` (launcher
jpackage) o dal manifest del jar; in IDE si usa `fallbackVersion`, quindi passa
la costante giá presente in `DesktopAppInfo.VERSION`.

## 6. UI

Sostituisci `UpdateDialog` con il componente della libreria:

```kotlin
if (checkUpdateState == CheckUpdateState.Enabled && showNewversionDialog) {
    // Le stringhe vanno risolte in ambito @Composable, non dentro le lambda
    val newVersionFormat = stringResource(R.string.app_update_dialog_new, "%s")

    UpdateDialog(
        updater = updater,
        strings = UpdateDialogStrings(
            availableTitle = stringResource(R.string.check_update),
            availableMessage = stringResource(R.string.update_available),
            versionFormat = { version -> newVersionFormat.format(version) },
            downloadAndInstall = stringResource(R.string.update_download_and_install),
            later = stringResource(R.string.update_later),
            downloadingTitle = stringResource(R.string.update_downloading),
            downloadingProgress = { percent -> "Scaricamento $percent%" },
        ),
        onDismiss = { showNewversionDialog = false },
    )
}
```

(Adatta i nomi delle risorse `R.string.*` a quelle giá presenti in RiPlay.)

Il dialog gestisce da solo:

- permesso "installa da origini sconosciute" (`openInstallPermissionSettings`);
- download con progresso e annullamento;
- apertura dell'installer di sistema;
- errori con `Retry` / `Open settings`.

## 7. Cosa rimuovere da RiPlay

- `extensions/updater/UpdateViewModel.kt` e `UpdateDialog.kt`
- `utils/CheckUpdateUtils.kt` (o mantenerlo solo per la UI legacy)
- `composeApp/.../utils/DesktopUpdateChecker.kt`
- il `<provider>` `FileProvider` dell'app puó restare per QR code/foto: la
  libreria usa un'autoritá separata (`${applicationId}.kmpupdater.fileprovider`).

## 8. Differenze comportamentali da valutare

| RiPlay attuale | KmpUpdater |
|---|---|
| download con `HttpURLConnection` e redirect manuale | Ktor con redirect automatici e `.part` atomico |
| errore mostrato solo nel log (dialog commentati) | dialog di errore con retry |
| installazione senza controllo permesso nel ViewModel | controllo permesso + apertura impostazioni |
| nessun timeout esplicito sul download | timeout configurabili in `UpdateConfig` |
| `BuildConfig.VERSION_CODE` | `PackageManager` (funziona anche in una libreria) |
