package io.github.kmpupdater

/**
 * Content of the version file published in the repository.
 *
 * Supported formats
 * -----------------
 * **1. Key/value (recommended, explicit and multi-line friendly):**
 * ```
 * # comments are ignored
 * versionCode=117
 * versionName=0.8.9
 * product=RiPlay
 * notes=Bug fixes and new player UI
 * ```
 * Accepted aliases: `code`, `versionCode`, `version_code`; `name`,
 * `version`, `versionName`, `version_name`; `product`, `productName`,
 * `product_name`, `app`; `notes`, `releaseNotes`, `release_notes`, `changelog`.
 *
 * **2. Legacy one-liner (RiPlay / CentralUpdates compatible):**
 * ```
 * 117-0.8.9-RiPlay
 * ```
 * Layout: `<versionCode>-<versionName>-<productName>`; the product is
 * optional and version names containing `-` are supported because only the
 * FIRST and LAST segments are interpreted as code/product
 * (`117-0.8.9-rc.1-RiPlay` -> code=117, name=`0.8.9-rc.1`, product=RiPlay).
 * A line with no leading numeric code (e.g. `1.4.0`) is accepted as a
 * name-only manifest and compared semantically.
 *
 * **3. Flat JSON** (also accepted, for projects that prefer it):
 * `{ "versionCode": 117, "versionName": "0.8.9", "product": "RiPlay" }`
 */
data class UpdateManifest(
    val versionCode: Long = 0L,
    val versionName: String = "",
    val productName: String = "",
    val releaseNotes: String? = null,
) {
    fun toVersionInfo(): VersionInfo = VersionInfo(versionCode, normalizedVersionName())

    fun normalizedVersionName(): String = normalizeVersionName(versionName)

    val isUsable: Boolean
        get() = versionCode > 0L || normalizedVersionName().isNotBlank()
}

/** Parser for the repository version file (see [UpdateManifest] for formats). */
object UpdateManifestParser {

    fun parse(raw: String): UpdateManifest? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        if (text.startsWith("{")) return parseFlatJson(text)

        val meaningfulLines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
            .toList()
        if (meaningfulLines.isEmpty()) return null

        val values = LinkedHashMap<String, String>()
        var legacyLine: String? = null

        for (line in meaningfulLines) {
            val separator = line.indexOf('=')
            if (separator <= 0) {
                if (legacyLine == null) legacyLine = line
                continue
            }
            val key = line.substring(0, separator).trim().lowercase()
            val value = line.substring(separator + 1).trim().removeSurrounding("\"")
            when (key) {
                "code", "versioncode", "version_code" -> values["code"] = value
                "name", "version", "versionname", "version_name" -> values["name"] = value
                "product", "productname", "product_name", "app" -> values["product"] = value
                "notes", "releasenotes", "release_notes", "changelog" ->
                    values["notes"] = value.replace("\\n", "\n")
            }
        }

        val keyValueManifest = UpdateManifest(
            versionCode = values["code"]?.toLongOrNull() ?: 0L,
            versionName = values["name"].orEmpty(),
            productName = values["product"].orEmpty(),
            releaseNotes = values["notes"]?.takeIf { it.isNotBlank() },
        ).takeIf { it.isUsable }

        if (keyValueManifest != null) return keyValueManifest

        val legacy = legacyLine ?: return null
        return parseLegacyLine(legacy)
    }

    private fun parseLegacyLine(line: String): UpdateManifest? {
        if (line.isBlank()) return null
        val parts = line.split('-')
        val firstToken = parts.firstOrNull()?.trim().orEmpty()
        val code = firstToken.toLongOrNull()

        val manifest = when {
            code != null && parts.size >= 3 -> UpdateManifest(
                versionCode = code,
                versionName = parts.subList(1, parts.size - 1).joinToString("-").trim(),
                productName = parts.last().trim(),
            )

            code != null && parts.size == 2 -> UpdateManifest(
                versionCode = code,
                versionName = parts[1].trim(),
            )

            code != null -> UpdateManifest(versionCode = code)

            else -> UpdateManifest(versionName = line.trim())
        }
        return manifest.takeIf { it.isUsable }
    }

    private val jsonFieldRegex =
        Regex("\"([A-Za-z_][A-Za-z0-9_]*)\"\\s*:\\s*(?:\"((?:\\\\.|[^\"\\\\])*)\"|(-?\\d+))")

    private fun parseFlatJson(json: String): UpdateManifest? {
        val values = LinkedHashMap<String, String>()
        jsonFieldRegex.findAll(json).forEach { match ->
            val key = match.groupValues[1].lowercase()
            val stringValue = match.groupValues[2]
            val numberValue = match.groupValues[3]
            val value = if (numberValue.isNotEmpty()) numberValue else unescape(stringValue)
            when (key) {
                "code", "versioncode", "version_code" -> values["code"] = value
                "name", "version", "versionname", "version_name" -> values["name"] = value
                "product", "productname", "product_name", "app" -> values["product"] = value
                "notes", "releasenotes", "release_notes", "changelog" -> values["notes"] = value
            }
        }
        val manifest = UpdateManifest(
            versionCode = values["code"]?.toLongOrNull() ?: 0L,
            versionName = values["name"].orEmpty(),
            productName = values["product"].orEmpty(),
            releaseNotes = values["notes"]?.takeIf { it.isNotBlank() },
        )
        return manifest.takeIf { it.isUsable }
    }

    private fun unescape(value: String): String =
        value.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\")
}
