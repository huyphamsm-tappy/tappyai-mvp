package com.tappyai.app.history

import com.tappyai.app.history.data.ConversationDto
import com.tappyai.app.history.data.ConversationFlagsRequestDto
import com.tappyai.app.history.data.toDomain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Chat history: pin, archive, search, day groups and older pages (web `historyModel.ts`, iOS `HistoryFilterTests`). */
class HistoryFilterTest {
    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    private fun item(id: String, title: String, pinned: Boolean = false, archived: Boolean = false, iso: String = "2026-11-20T00:00:00Z") =
        Conversation(id = id, title = title, category = "general", updatedAtMillis = at(iso), messageCount = 2, isPinned = pinned, isArchived = archived, updatedAtRaw = iso)

    // "Now" is 2026-11-25 10:00 in Vietnam (UTC+7) = 03:00 UTC. Today starts at 2026-11-24T17:00:00Z.
    private val now = at("2026-11-25T03:00:00Z")

    @Test fun `all hides archived and puts pinned first`() {
        val list = listOf(item("a", "A"), item("b", "B", pinned = true), item("c", "C", archived = true))
        assertEquals(listOf("b", "a"), HistoryFilter.visible(list, HistorySegment.ALL, "").map { it.id })
    }

    @Test fun `pinned and archived tabs`() {
        val list = listOf(item("a", "A", pinned = true), item("b", "B", pinned = true, archived = true), item("c", "C", archived = true))
        assertEquals(listOf("a"), HistoryFilter.visible(list, HistorySegment.PINNED, "").map { it.id })
        assertEquals(listOf("b", "c"), HistoryFilter.visible(list, HistorySegment.ARCHIVED, "").map { it.id })
    }

    @Test fun `search ignores case and Vietnamese accents`() {
        val list = listOf(item("a", "Quán phở ngon"), item("b", "Du lịch Đà Nẵng"))
        assertEquals(listOf("a"), HistoryFilter.visible(list, HistorySegment.ALL, "PHO").map { it.id })
        assertEquals(listOf("b"), HistoryFilter.visible(list, HistorySegment.ALL, "da nang").map { it.id })
        assertEquals(2, HistoryFilter.visible(list, HistorySegment.ALL, "  ").size)
        assertEquals(listOf("b"), HistoryFilter.visible(list, HistorySegment.ALL, "Đà Nẵng").map { it.id })
    }

    @Test fun `cursor only when the page was full and keeps the raw timestamp`() {
        val full = (0 until 40).map { item("i$it", "t", iso = "2026-11-${10 + it % 10}T00:00:00.123456Z") }
        assertEquals(full.last().updatedAtRaw, HistoryFilter.nextCursor(full))
        assertTrue(HistoryFilter.nextCursor(full)!!.endsWith(".123456Z"))
        assertNull(HistoryFilter.nextCursor(full.take(10)))
        assertNull(HistoryFilter.nextCursor(emptyList()))
        assertNull(HistoryFilter.nextCursorRaw(40, ""))
    }

    @Test fun `an older page is added without showing a conversation twice`() {
        val held = listOf(item("a", "A"), item("b", "B"))
        val merged = HistoryFilter.appendPage(held, listOf(item("b", "B"), item("c", "C")))
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    @Test fun `time group uses the Vietnam calendar day`() {
        // 00:30 Vietnam time on the 25th is still the 24th in UTC, but it is today for the web.
        assertEquals(HistoryGroupKey.TODAY, HistoryFilter.timeGroup(at("2026-11-24T17:30:00Z"), now))
        // 23:30 Vietnam time on the 24th is yesterday: inside the 7 days.
        assertEquals(HistoryGroupKey.SEVEN_DAYS, HistoryFilter.timeGroup(at("2026-11-24T16:30:00Z"), now))
        // Exactly 7 days before the start of today still counts; one second earlier does not.
        assertEquals(HistoryGroupKey.SEVEN_DAYS, HistoryFilter.timeGroup(at("2026-11-17T17:00:00Z"), now))
        assertEquals(HistoryGroupKey.OLDER, HistoryFilter.timeGroup(at("2026-11-17T16:59:59Z"), now))
        assertEquals(HistoryGroupKey.OLDER, HistoryFilter.timeGroup(0L, now))
        assertEquals(HistoryGroupKey.TODAY, HistoryFilter.timeGroup(at("2026-12-30T00:00:00Z"), now))
    }

    @Test fun `groups put pinned first on all, newest first, and drop empty ones`() {
        val list = listOf(
            item("old", "Old", iso = "2026-10-01T00:00:00Z"),
            item("t1", "T1", iso = "2026-11-25T01:00:00Z"),
            item("t2", "T2", iso = "2026-11-25T02:00:00Z"),
            item("p", "P", pinned = true, iso = "2026-10-02T00:00:00Z"),
        )
        val all = HistoryFilter.groups(list, HistorySegment.ALL, now)
        assertEquals(listOf(HistoryGroupKey.PINNED, HistoryGroupKey.TODAY, HistoryGroupKey.OLDER), all.map { it.key })
        assertEquals(listOf("p"), all[0].items.map { it.id })
        assertEquals(listOf("t2", "t1"), all[1].items.map { it.id })
        val pinnedTab = HistoryFilter.groups(list.filter { it.isPinned }, HistorySegment.PINNED, now)
        assertEquals(listOf(HistoryGroupKey.OLDER), pinnedTab.map { it.key })
        assertTrue(HistoryFilter.groups(emptyList(), HistorySegment.ALL, now).isEmpty())
    }

    @Test fun `clock labels follow the Vietnam zone`() {
        assertEquals("00:30", HistoryFilter.timeOfDay(at("2026-11-24T17:30:00Z")))
        assertEquals("25/11/2026", HistoryFilter.dateLabel(at("2026-11-24T17:30:00Z")))
    }

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test fun `rows read the flags and an older server reads false`() {
        val rows = json.decodeFromString<List<ConversationDto>>(
            """[{"id":"a","title":"A","updated_at":"2026-11-20T00:00:00.5Z","is_pinned":true,"is_archived":false,"messages":[]},{"id":"b","title":"B","updated_at":"2026-11-20T00:00:00Z","is_pinned":null}]""",
        ).map { it.toDomain() }
        assertEquals(listOf(true, false), rows.map { it.isPinned })
        assertEquals(listOf(false, false), rows.map { it.isArchived })
        assertEquals("2026-11-20T00:00:00.5Z", rows[0].updatedAtRaw)
    }

    @Test fun `a pin sends only the id and the flag`() {
        val body = json.encodeToString(ConversationFlagsRequestDto.serializer(), ConversationFlagsRequestDto(id = "c1", pinned = true))
        assertEquals("""{"id":"c1","pinned":true}""", body)
        assertFalse(body.contains("messages"))
        assertFalse(body.contains("title"))
        assertFalse(body.contains("archived"))
        assertEquals("""{"id":"c1","archived":false}""", json.encodeToString(ConversationFlagsRequestDto.serializer(), ConversationFlagsRequestDto(id = "c1", archived = false)))
    }
}
