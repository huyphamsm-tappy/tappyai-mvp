package com.tappyai.app.config

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MinimumVersionTest {

    private fun blocked(min: String?, code: Int = 13, name: String = "1.0.1") = MinimumVersion.isUpdateRequired(min, code, name)

    @Test
    fun `an absent, blank or unreadable flag never blocks anybody`() {
        assertFalse(blocked(null))
        assertFalse(blocked(""))
        assertFalse(blocked("   "))
        assertFalse(blocked("abc"))
        assertFalse(blocked("true"))
        assertFalse(blocked("-5"))
        assertFalse(blocked("1.x"))
    }

    @Test
    fun `a whole number is compared with the versionCode`() {
        assertTrue(blocked("14"))
        assertFalse("equal is allowed", blocked("13"))
        assertFalse(blocked("12"))
    }

    @Test
    fun `a dotted version is compared with the versionName numerically, ignoring a build suffix`() {
        assertTrue(blocked("1.0.2"))
        assertTrue(blocked("1.1"))
        assertTrue(blocked("2.0.0"))
        assertFalse("equal is allowed", blocked("1.0.1"))
        assertFalse(blocked("1.0"))
        assertFalse(blocked("0.9.9"))
        assertTrue("numeric, not textual: 1.0.10 > 1.0.9", blocked("1.0.10", name = "1.0.9"))
        assertFalse("a debug suffix is ignored", blocked("1.0.1", name = "1.0.1-debug"))
        assertTrue(blocked("1.0.2", name = "1.0.1-uat"))
        assertFalse("an unreadable installed name never blocks", blocked("2.0.0", name = "dev"))
    }

    @Test
    fun `the raw flag accepts a number or a dotted string and nothing else`() {
        assertEquals("14", MinimumVersion.readRaw(JsonPrimitive(14)))
        assertEquals("14", MinimumVersion.readRaw(JsonPrimitive("14")))
        assertEquals("1.0.2", MinimumVersion.readRaw(JsonPrimitive(" 1.0.2 ")))
        assertNull(MinimumVersion.readRaw(null))
        assertNull(MinimumVersion.readRaw(JsonNull))
        assertNull(MinimumVersion.readRaw(JsonPrimitive(true)))
        assertNull(MinimumVersion.readRaw(JsonPrimitive("soon")))
    }

    @Test
    fun `server samples 14, 1-1-0, empty, abc and padded 14`() {
        assertEquals("14", MinimumVersion.readRaw(JsonPrimitive("14")))
        assertEquals("1.1.0", MinimumVersion.readRaw(JsonPrimitive("1.1.0")))
        assertNull(MinimumVersion.readRaw(JsonPrimitive("")))
        assertNull(MinimumVersion.readRaw(JsonPrimitive("abc")))
        assertEquals("14", MinimumVersion.readRaw(JsonPrimitive(" 14 ")))
        assertTrue(blocked(MinimumVersion.readRaw(JsonPrimitive(" 14 "))))
        assertTrue(blocked(MinimumVersion.readRaw(JsonPrimitive("1.1.0"))))
        assertFalse(blocked(MinimumVersion.readRaw(JsonPrimitive(""))))
        assertFalse(blocked(MinimumVersion.readRaw(JsonPrimitive("abc"))))
    }

    @Test
    fun `exploreVideoPipeline flag maps to the clip path, absent keeps the 404 probe`() {
        val json = Json { ignoreUnknownKeys = true }
        fun flag(s: String) = json.decodeFromString<ProductFlagsDto>(s).flags.exploreVideoPipeline
        assertNull(flag("""{"flags":{}}"""))
        assertEquals(true, flag("""{"flags":{"exploreVideoPipeline":true}}"""))
        assertEquals(false, flag("""{"flags":{"exploreVideoPipeline":false}}"""))
        assertEquals(ClipPath.Legacy, ExploreVideoRoute.decide(false, knownOff = false))
        assertEquals(ClipPath.Legacy, ExploreVideoRoute.decide(false, knownOff = true))
        assertEquals(ClipPath.Pipeline, ExploreVideoRoute.decide(true, knownOff = false))
        assertEquals(ClipPath.Pipeline, ExploreVideoRoute.decide(true, knownOff = true))
        assertEquals(ClipPath.Pipeline, ExploreVideoRoute.decide(null, knownOff = false))
        assertEquals(ClipPath.Legacy, ExploreVideoRoute.decide(null, knownOff = true))
    }

    @Test
    fun `the config DTO decodes with the field absent, present as a string, and present as a number`() {
        val json = Json { ignoreUnknownKeys = true }
        assertNull(json.decodeFromString<ProductFlagsDto>("""{"flags":{"publicShare":true,"iosMinVersion":"1.1.0"}}""").flags.androidMinVersion)
        assertEquals("1.0.2", MinimumVersion.readRaw(json.decodeFromString<ProductFlagsDto>("""{"flags":{"androidMinVersion":"1.0.2"}}""").flags.androidMinVersion))
        assertEquals("14", MinimumVersion.readRaw(json.decodeFromString<ProductFlagsDto>("""{"flags":{"androidMinVersion":14}}""").flags.androidMinVersion))
        assertNull(MinimumVersion.readRaw(json.decodeFromString<ProductFlagsDto>("""{"flags":{"androidMinVersion":null}}""").flags.androidMinVersion))
    }

    @Test
    fun `the activity refreshes the flag at start and turns it into a soft suggestion, never a blocking screen (02-12, iOS suggest)`() {
        val src = File("src/main/java/com/tappyai/app/MainActivity.kt").readText()
        assertTrue(src.contains("LaunchedEffect(Unit) { productFlags.refresh() }"))
        assertTrue(src.contains("SoftUpdate.shouldSuggest(minVersion, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME,"))
        assertFalse(src.contains("UpdateRequiredScreen()"))
        // the rule behind the suggestion is still this file's comparison
        assertTrue(File("src/main/java/com/tappyai/app/config/SoftUpdate.kt").readText().contains("MinimumVersion.isUpdateRequired(minRaw, versionCode, versionName)"))
    }
}
