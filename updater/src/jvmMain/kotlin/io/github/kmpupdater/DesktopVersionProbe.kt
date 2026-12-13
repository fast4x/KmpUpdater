package io.github.kmpupdater

import java.io.File
import java.util.jar.JarFile

/**
 * Best-effort detection of the installed desktop version.
 *
 * Resolution order:
 *  1. the custom system property passed via [propertyName]
 *     (e.g. the launcher adds `-Dmyapp.version=1.4.0`);
 *  2. `jpackage.app-version`, set automatically by a jpackage launcher
 *     (`java-options=-Djpackage.app-version=1.4.0` in the `.cfg`);
 *  3. `Implementation-Version` (or `App-Version`) in the manifest of the jar
 *     containing this class;
 *  4. [fallback] (a constant compiled in the app, used when running from an
 *     IDE or a plain jar).
 *
 * The returned [VersionInfo.versionCode] is always `0` because desktop
 * packages carry only a version name; comparisons fall back to the semantic
 * name comparison.
 */
object DesktopVersionProbe {

    fun detect(
        fallback: VersionInfo = VersionInfo(0L, "0.0.0"),
        propertyName: String? = null,
    ): VersionInfo {
        if (!propertyName.isNullOrBlank()) {
            val value = System.getProperty(propertyName)?.takeIf { it.isNotBlank() }
            if (value != null) return VersionInfo(0L, normalizeVersionName(value))
        }

        val jpackageVersion = System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() }
        if (jpackageVersion != null) {
            return VersionInfo(0L, normalizeVersionName(jpackageVersion))
        }

        val manifestVersion = manifestVersion()
        if (manifestVersion != null) {
            return VersionInfo(0L, normalizeVersionName(manifestVersion))
        }

        return VersionInfo(fallback.versionCode, normalizeVersionName(fallback.versionName))
    }

    private fun manifestVersion(): String? = runCatching {
        val location = DesktopVersionProbe::class.java.protectionDomain
            ?.codeSource
            ?.location
            ?: return null
        val file = File(location.toURI())
        if (!file.isFile || !file.name.endsWith(".jar", ignoreCase = true)) return null

        JarFile(file).use { jar ->
            val attributes = jar.manifest?.mainAttributes ?: return null
            attributes.getValue("Implementation-Version")
                ?: attributes.getValue("App-Version")
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }
}
