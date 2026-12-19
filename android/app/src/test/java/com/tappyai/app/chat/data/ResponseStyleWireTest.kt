package com.tappyai.app.chat.data

import com.tappyai.app.memory.ResponseLength
import com.tappyai.app.memory.ResponseTone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** iOS `ResponseStyle`: the chosen tone/length ride `/api/chat` as the object `{tone, length}` the web route reads. */
class ResponseStyleWireTest {
    private val json = Json { encodeDefaults = false }

    @Test
    fun `chips use the wire values the web route compares`() {
        assertEquals(setOf("friendly", "neutral", "formal"), ResponseTone.entries.map { it.wire }.toSet())
        assertEquals(setOf("short", "detailed"), ResponseLength.entries.map { it.wire }.toSet())
        assertEquals(ResponseStyleStore.TONES, ResponseTone.entries.map { it.wire }.toSet())
        assertEquals(ResponseStyleStore.LENGTHS, ResponseLength.entries.map { it.wire }.toSet())
    }

    @Test
    fun `nothing chosen sends no field, unknown values are dropped`() {
        assertNull(ResponseStyleStore.wire(null, null))
        assertNull(ResponseStyleStore.wire("loud", "huge"))
        assertEquals(ResponseStyleDto("formal", null), ResponseStyleStore.wire("formal", "huge"))
    }

    @Test
    fun `the request carries responseStyle as an object`() {
        val body = json.encodeToString(ChatRequest(emptyList(), responseStyle = ResponseStyleStore.wire("formal", "short")))
        assertTrue(body, body.contains("\"responseStyle\":{\"tone\":\"formal\",\"length\":\"short\"}"))
        assertTrue(!json.encodeToString(ChatRequest(emptyList())).contains("responseStyle"))
    }

    @Test
    fun `the repository sends the stored style and the chips store it`() {
        val repo = File("src/main/java/com/tappyai/app/chat/data/RealChatRepository.kt").readText()
        assertTrue(repo.contains("responseStyle = responseStyle.current()"))
        val vm = File("src/main/java/com/tappyai/app/memory/MemoryViewModel.kt").readText()
        assertTrue(vm.contains("styleStore.setTone(wire)") && vm.contains("styleStore.setLength(wire)"))
    }
}
