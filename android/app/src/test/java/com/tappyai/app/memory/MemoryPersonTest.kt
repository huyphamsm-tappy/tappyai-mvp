package com.tappyai.app.memory

import com.tappyai.app.memory.data.MemoryResponseDto
import com.tappyai.app.memory.data.toDomain
import com.tappyai.app.memory.data.toPatchDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Tappy biet" follows web + iOS: the destination city and the three person groups (work, projects, goals); a PATCH never erases what it does not hold. */
class MemoryPersonTest {
    // the app's own Json (core:network NetworkModule): ignoreUnknownKeys, lenient, coerceInputValues; encodeDefaults stays false
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private fun read(body: String): Memory = json.decodeFromString<MemoryResponseDto>(body).memory!!.toDomain()

    private val withPerson = """{"memory":{"location_base":"Ha Noi","discovery_city":"Da Nang","preferences":{"food":["pho"],"work":["thiet ke","ke toan"],"projects":["ung dung"],"goals":[]},"budget":{},"history":[]}}"""

    @Test
    fun `destination and person groups are read`() {
        val m = read(withPerson)
        assertEquals("Da Nang", m.discoveryCity)
        assertEquals(listOf("thiet ke", "ke toan"), m.preferences.work)
        assertEquals(listOf("ung dung"), m.preferences.projects)
        assertEquals(emptyList<String>(), m.preferences.goals)
    }

    @Test
    fun `fact count follows web and iOS - destination counts and each group up to three`() {
        val m = read(withPerson)
        // location 1 + destination 1 + food 1 + work 2 + projects 1 + goals 0
        assertEquals(6, m.factCount())
        val many = m.copy(preferences = m.preferences.copy(work = List(9) { "w$it" }))
        assertEquals(1 + 1 + 1 + 3 + 1, many.factCount())
    }

    @Test
    fun `an older server without the new fields still reads, groups not held`() {
        val m = read("""{"memory":{"location_base":"Ha Noi","preferences":{"food":["pho"]},"budget":{},"history":[]}}""")
        assertNull(m.discoveryCity)
        assertNull(m.preferences.work)
        assertNull(m.preferences.projects)
        assertNull(m.preferences.goals)
    }

    private fun patchOf(m: Memory): JsonObject = json.parseToJsonElement(json.encodeToString(m.toPatchDto())).jsonObject

    @Test
    fun `a group the app does not hold is left out of the patch so the server keeps it`() {
        val prefs = patchOf(read("""{"memory":{"preferences":{"food":["pho"]},"budget":{},"history":[]}}""")).getValue("preferences").jsonObject
        assertFalse(prefs.containsKey("work"))
        assertFalse(prefs.containsKey("projects"))
        assertFalse(prefs.containsKey("goals"))
    }

    @Test
    fun `a group the person emptied is sent as an empty list and removes it`() {
        val m = read(withPerson)
        val emptied = m.copy(preferences = m.preferences.copy(projects = emptyList()))
        val prefs = patchOf(emptied).getValue("preferences").jsonObject
        assertEquals(JsonArray(emptyList()), prefs["projects"])
        assertEquals(2, (prefs["work"] as JsonArray).size)
    }

    @Test
    fun `removing the destination clears discovery_city and keeps the rest`() {
        val m = read(withPerson).copy(discoveryCity = null)
        val p = patchOf(m)
        assertEquals(JsonNull, p["discovery_city"])
        assertEquals("Ha Noi", p["location_base"].toString().trim('"'))
        assertTrue(p.getValue("preferences").jsonObject.containsKey("work"))
    }
}
