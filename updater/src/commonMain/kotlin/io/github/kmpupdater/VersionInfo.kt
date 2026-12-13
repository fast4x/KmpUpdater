package io.github.kmpupdater

import kotlin.math.max

/**
 * Version of the running app or of a remote release.
 *
 * [versionCode] is the leading numeric component used by Android (and by the
 * `code-version-product` version file). [versionName] is the human readable
 * version, e.g. `0.8.9` or `1.4.0-rc.1`.
 *
 * Comparison rules:
 *  - when BOTH version codes are greater than zero, the code decides (this is
 *    the Android/RiPlay behaviour and is immune to weird version names);
 *  - otherwise the version names are compared segment by segment, splitting on
 *    `.`: `1.10.0` is newer than `1.9.9` (numeric, not lexicographic).
 */
data class VersionInfo(
    val versionCode: Long = 0L,
    val versionName: String = "",
) {
    /** `true` when `this` is strictly newer than [other]. */
    fun isNewerThan(other: VersionInfo): Boolean {
        if (versionCode > 0L && other.versionCode > 0L) {
            return versionCode > other.versionCode
        }
        return isVersionNameNewer(versionName, other.versionName)
    }

    /** Compact representation used in logs/diagnostics. */
    fun describe(): String =
        if (versionCode > 0L) "$versionName ($versionCode)" else versionName

    override fun toString(): String = describe()
}

/**
 * Normalizes a version name read from a version file or from the platform:
 * trims, removes surrounding quotes and drops a leading `v`/`V` when followed
 * by a digit (`v0.0.43` -> `0.0.43`).
 */
fun normalizeVersionName(raw: String): String {
    var name = raw.trim().removeSurrounding("\"").removeSurrounding("'").trim()
    if (name.length > 1 && (name[0] == 'v' || name[0] == 'V') && name[1].isDigit()) {
        name = name.substring(1)
    }
    return name
}

/**
 * Semantic-ish comparison of version names. Numeric components win over
 * non-numeric ones, so `1.0.0` is considered newer than `1.0.0-rc1`
 * (`9` vs `9-rc1` -> the numeric component wins).
 */
internal fun isVersionNameNewer(remote: String, local: String): Boolean {
    val remoteParts = normalizeVersionName(remote).split('.')
    val localParts = normalizeVersionName(local).split('.')
    val size = max(remoteParts.size, localParts.size)

    for (index in 0 until size) {
        val remotePart = remoteParts.getOrNull(index).orEmpty()
        val localPart = localParts.getOrNull(index).orEmpty()
        val remoteNumber = remotePart.toLongOrNull()
        val localNumber = localPart.toLongOrNull()

        when {
            remoteNumber != null && localNumber != null ->
                if (remoteNumber != localNumber) return remoteNumber > localNumber

            remoteNumber != null -> return true
            localNumber != null -> return false
            remotePart != localPart -> return remotePart > localPart
        }
    }
    return false
}
