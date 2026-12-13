package io.github.kmpupdater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateManifestParserTest {

    @Test
    fun parsesLegacyRiPlayLine() {
        val manifest = UpdateManifestParser.parse("117-0.8.8-RiPlay")
        assertNotNull(manifest)
        assertEquals(117L, manifest.versionCode)
        assertEquals("0.8.8", manifest.normalizedVersionName())
        assertEquals("RiPlay", manifest.productName)
    }

    @Test
    fun parsesLegacyLineWithVPrefixAndCentralUpdatesLayout() {
        val manifest = UpdateManifestParser.parse("43-v0.0.43-Ri")
        assertNotNull(manifest)
        assertEquals(43L, manifest.versionCode)
        assertEquals("0.0.43", manifest.normalizedVersionName())
        assertEquals("Ri", manifest.productName)
    }

    @Test
    fun parsesLegacyLineWithHyphenInsideVersionName() {
        val manifest = UpdateManifestParser.parse("117-0.8.9-rc.1-RiPlay")
        assertNotNull(manifest)
        assertEquals(117L, manifest.versionCode)
        assertEquals("0.8.9-rc.1", manifest.normalizedVersionName())
        assertEquals("RiPlay", manifest.productName)
    }

    @Test
    fun parsesNameOnlyLine() {
        val manifest = UpdateManifestParser.parse("1.4.0")
        assertNotNull(manifest)
        assertEquals(0L, manifest.versionCode)
        assertEquals("1.4.0", manifest.normalizedVersionName())
        assertTrue(manifest.productName.isBlank())
    }

    @Test
    fun parsesKeyValueFormatWithCommentsAndNotes() {
        val manifest = UpdateManifestParser.parse(
            """
            # published by CI
            versionCode=120
            versionName=v1.2.0
            product=Demo
            notes=Bug fixes\nNew player
            """.trimIndent(),
        )
        assertNotNull(manifest)
        assertEquals(120L, manifest.versionCode)
        assertEquals("1.2.0", manifest.normalizedVersionName())
        assertEquals("Demo", manifest.productName)
        assertEquals("Bug fixes\nNew player", manifest.releaseNotes)
    }

    @Test
    fun parsesFlatJsonFormat() {
        val manifest = UpdateManifestParser.parse(
            """{"versionCode": 7, "versionName": "2.0.1", "product": "MyApp", "notes": "Hello"}""",
        )
        assertNotNull(manifest)
        assertEquals(7L, manifest.versionCode)
        assertEquals("2.0.1", manifest.normalizedVersionName())
        assertEquals("MyApp", manifest.productName)
        assertEquals("Hello", manifest.releaseNotes)
    }

    @Test
    fun toleratesWindowsLineEndings() {
        val manifest = UpdateManifestParser.parse("118-0.8.9-RiPlay\r\n")
        assertNotNull(manifest)
        assertEquals(118L, manifest.versionCode)
        assertEquals("0.8.9", manifest.normalizedVersionName())
    }

    @Test
    fun rejectsEmptyOrUnusableContent() {
        assertNull(UpdateManifestParser.parse(""))
        assertNull(UpdateManifestParser.parse("   \n\n  "))
        assertNull(UpdateManifestParser.parse("# only comments\n// nothing"))
        assertFalse(UpdateManifest(0L, "").isUsable)
    }
}
