package io.github.kmpupdater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VersionInfoTest {

    @Test
    fun versionCodeWinsWhenBothAreKnown() {
        val remote = VersionInfo(118L, "0.0.1")
        val local = VersionInfo(117L, "99.99.99")
        assertTrue(remote.isNewerThan(local))
        assertFalse(local.isNewerThan(remote))
    }

    @Test
    fun versionNameIsComparedNumerically() {
        assertTrue(VersionInfo(0L, "1.10.0").isNewerThan(VersionInfo(0L, "1.9.9")))
        assertFalse(VersionInfo(0L, "1.9.9").isNewerThan(VersionInfo(0L, "1.10.0")))
        assertFalse(VersionInfo(0L, "1.0").isNewerThan(VersionInfo(0L, "1.0.0")))
    }

    @Test
    fun handlesVPrefix() {
        assertEquals("0.8.9", normalizeVersionName("v0.8.9"))
        assertEquals("0.8.9", normalizeVersionName(" V0.8.9 "))
        assertEquals("version", normalizeVersionName("version"))
        assertTrue(VersionInfo(0L, "v0.9.0").isNewerThan(VersionInfo(0L, "0.8.9")))
    }

    @Test
    fun prereleaseIsNotNewerThanTheFinalRelease() {
        assertFalse(VersionInfo(0L, "1.0.0-rc1").isNewerThan(VersionInfo(0L, "1.0.0")))
        assertTrue(VersionInfo(0L, "1.0.0").isNewerThan(VersionInfo(0L, "1.0.0-rc1")))
    }

    @Test
    fun equalVersionsAreNotNewer() {
        assertFalse(VersionInfo(117L, "0.8.8").isNewerThan(VersionInfo(117L, "0.8.8")))
        assertFalse(VersionInfo(0L, "1.2.3").isNewerThan(VersionInfo(0L, "1.2.3")))
    }
}
