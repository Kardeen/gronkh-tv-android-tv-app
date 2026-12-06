package dev.hans.gronkhtv.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reine Logik rund um Release-Vergleich, Notizen und APK-Auswahl. */
class UpdateApiTest {

    @Test
    fun `patch update ist neuer`() {
        assertTrue(UpdateApi.isNewer("v1.0.1", "1.0.0"))
    }

    @Test
    fun `gleiche version ist kein update`() {
        assertFalse(UpdateApi.isNewer("v1.0.0", "1.0.0"))
    }

    @Test
    fun `aeltere version ist kein update`() {
        assertFalse(UpdateApi.isNewer("v0.9.9", "1.0.0"))
    }

    @Test
    fun `suffix zaehlt nicht als update`() {
        assertFalse(UpdateApi.isNewer("v1.0.0-beta1", "1.0.0"))
    }

    @Test
    fun `kaputter tag ist kein update`() {
        assertFalse(UpdateApi.isNewer("kaputt", "1.0.0"))
    }

    @Test
    fun `version wird geparst`() {
        assertEquals(listOf(12, 3, 4), UpdateApi.parseVersion("v12.3.4"))
    }

    @Test
    fun `changelog verliert full changelog und markdown`() {
        val out = UpdateApi.trimChangelog(
            "## What's Changed\n* Fix **A** by @x\n\n**Full Changelog**: https://x"
        )
        assertFalse(out.contains("Full Changelog"))
        assertFalse(out.contains("**"))
        assertTrue(out.contains("Fix A"))
    }

    @Test
    fun `changelog respektiert limits`() {
        val out = UpdateApi.trimChangelog(
            (1..40).joinToString("\n") { "Zeile $it" },
            maxLines = 5,
            maxChars = 200
        )
        assertEquals(5, out.lines().size)
    }

    @Test
    fun `digest wird normalisiert`() {
        assertEquals("abc123", UpdateApi.parseDigest("sha256:ABC123"))
        assertNull(UpdateApi.parseDigest(null))
        assertNull(UpdateApi.parseDigest("nonsense"))
    }

    @Test
    fun `apk wird aus assets gewaehlt`() {
        val apk = GhAsset("a.apk", 1, "u", null)
        assertEquals(apk, UpdateApi.pickApk(listOf(GhAsset("a.zip", 1, "u", null), apk)))
        assertNull(UpdateApi.pickApk(emptyList()))
    }
}
