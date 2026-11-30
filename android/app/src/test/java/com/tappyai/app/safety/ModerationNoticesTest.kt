package com.tappyai.app.safety

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModerationNoticesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun `the flag is read from p8 and closed when absent`() {
        assertFalse(SafetyFlags.from(null).moderationNotices)
        assertFalse(SafetyFlags.from(P8SafetyDto()).moderationNotices)
        assertTrue(SafetyFlags.from(P8SafetyDto(moderationNotices = true)).moderationNotices)
    }

    @Test fun `an appeal needs 10 to 1000 characters after trimming`() {
        assertFalse(isValidAppeal("short"))
        assertFalse(isValidAppeal("   123456789   "))
        assertTrue(isValidAppeal("1234567890"))
        assertTrue(isValidAppeal("a".repeat(1000)))
        assertFalse(isValidAppeal("a".repeat(1001)))
    }

    @Test fun `the server list parses with an appeal, without one, and with unknown keys`() {
        val body = """{"decisions":[
            {"id":"a","created_at":"2026-11-20T01:02:03+00:00","rule_group":"spam","feature":"post","severity":1,"outcome":"restricted","restrict_days":3,"content_type":"review","strike_expires_at":null,"appeal":null,"can_appeal":true},
            {"id":"b","created_at":"2026-11-01T00:00:00Z","rule_group":"zzz","outcome":"future_thing","appeal":{"status":"pending","created_at":"x"},"can_appeal":false}]}"""
        val dto = json.decodeFromString(ModerationDecisionsDto.serializer(), body)
        assertEquals(2, dto.decisions.size)
        assertEquals(NoticeOutcome.Restricted, NoticeOutcome.fromWire(dto.decisions[0].outcome))
        assertEquals(3, dto.decisions[0].restrictDays)
        assertTrue(dto.decisions[0].canAppeal)
        assertNull(NoticeOutcome.fromWire(dto.decisions[1].outcome))
        assertEquals("pending", dto.decisions[1].appeal?.status)
        assertNotNull(appealStatusRes("pending"))
        assertNull(appealStatusRes("brand_new"))
        assertNull(ruleGroupRes("zzz"))
        assertNotNull(ruleGroupRes("child_safety"))
    }

    @Test fun `404 means the feature is off and shows no notices, other failures are errors`() {
        assertEquals(NoticesLoad.Loaded(emptyList()), noticesFor(404, null))
        assertEquals(NoticesLoad.Failed, noticesFor(500, null))
        assertEquals(NoticesLoad.Failed, noticesFor(401, null))
        assertEquals(1, (noticesFor(200, ModerationDecisionsDto(listOf(ModerationDecisionDto(id = "x")))) as NoticesLoad.Loaded).notices.size)
    }

    @Test fun `dates show as yyyy-MM-dd`() {
        assertEquals("2026-11-20", noticeDate("2026-11-20T01:02:03+00:00"))
        assertEquals("oops", noticeDate("oops"))
    }

    @Test fun `Settings draws the entry only behind the server flag and a signed-in member`() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/java/com/tappyai/app").isDirectory }
        val s = File(root, "app/src/main/java/com/tappyai/app/profile/SettingsScreen.kt").readText().replace("\r\n", "\n")
        assertTrue(s.contains("if (safetyFlags.moderationNotices && !viewModel.isAnonymous)"))
    }
}
