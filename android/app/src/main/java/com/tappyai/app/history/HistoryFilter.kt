package com.tappyai.app.history

import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Which conversations the history list shows (web chat workspace: all / pinned / archived). */
enum class HistorySegment { ALL, PINNED, ARCHIVED }

/** The day groups of the web history sidebar (`historyModel.ts` `buildGroups`): pinned first on "all", then today / the 7 days before today / older. */
enum class HistoryGroupKey { PINNED, TODAY, SEVEN_DAYS, OLDER }

data class HistoryGroup(val key: HistoryGroupKey, val items: List<Conversation>)

/**
 * The pure part of the chat history list (iOS `HistoryFilter`, web `historyModel.ts`): which rows a tab shows,
 * the title search without accents, the day groups and the cursor of the next, older page. No Android types, so it is plain-JUnit testable.
 */
object HistoryFilter {

    /** Rows per page of GET /api/conversations (web `HISTORY_PAGE_SIZE`). A page of exactly this size means "there may be more". */
    const val PAGE_SIZE = 40

    /** The calendar the web groups by: the Vietnam calendar day, whatever zone the phone is set to. */
    val VIETNAM: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

    private const val DAY_MS = 86_400_000L

    /**
     * Web `timeGroupOf`: today = the same Vietnam calendar day (a date in the future reads as today), seven days = the 7 days before the
     * start of today, everything else and an unreadable date (0 millis) = older.
     */
    fun timeGroup(updatedAtMillis: Long, nowMillis: Long): HistoryGroupKey {
        if (updatedAtMillis <= 0L) return HistoryGroupKey.OLDER
        val today = Instant.ofEpochMilli(nowMillis).atZone(VIETNAM).toLocalDate().atStartOfDay(VIETNAM).toInstant().toEpochMilli()
        return when {
            updatedAtMillis >= today -> HistoryGroupKey.TODAY
            updatedAtMillis >= today - 7 * DAY_MS -> HistoryGroupKey.SEVEN_DAYS
            else -> HistoryGroupKey.OLDER
        }
    }

    /**
     * Web `buildGroups`: on ALL the pinned ones come first in their own group, then the rest by day; on the other tabs everything is
     * grouped by day only. Newest first inside a group, empty groups dropped.
     */
    fun groups(items: List<Conversation>, segment: HistorySegment, nowMillis: Long): List<HistoryGroup> {
        val newestFirst = compareByDescending<Conversation> { it.updatedAtMillis }
        val pinned = if (segment == HistorySegment.ALL) items.filter { it.isPinned }.sortedWith(newestFirst) else emptyList()
        val rest = if (segment == HistorySegment.ALL) items.filter { !it.isPinned } else items
        val buckets = rest.groupBy { timeGroup(it.updatedAtMillis, nowMillis) }
        val out = mutableListOf<HistoryGroup>()
        if (pinned.isNotEmpty()) out += HistoryGroup(HistoryGroupKey.PINNED, pinned)
        for (key in listOf(HistoryGroupKey.TODAY, HistoryGroupKey.SEVEN_DAYS, HistoryGroupKey.OLDER)) {
            val list = buckets[key].orEmpty()
            if (list.isNotEmpty()) out += HistoryGroup(key, list.sortedWith(newestFirst))
        }
        return out
    }

    /**
     * ALL hides what was archived and puts pinned ones first; PINNED is the pinned ones that are not archived; ARCHIVED is the archived ones
     * (web `itemsForTab`). A title search narrows any of them; the server's order (newest first) is kept inside each part.
     */
    fun visible(items: List<Conversation>, segment: HistorySegment, query: String): List<Conversation> {
        val needle = fold(query.trim())
        val matched = if (needle.isEmpty()) items else items.filter { fold(it.title).contains(needle) }
        return when (segment) {
            HistorySegment.ALL -> {
                val live = matched.filter { !it.isArchived }
                live.filter { it.isPinned } + live.filter { !it.isPinned }
            }
            HistorySegment.PINNED -> matched.filter { it.isPinned && !it.isArchived }
            HistorySegment.ARCHIVED -> matched.filter { it.isArchived }
        }
    }

    /** Lower case and without accents. `đ` is a letter of its own (NFD leaves it alone); Vietnamese people type "da nang" for "Đà Nẵng". */
    fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace('đ', 'd').replace('Đ', 'd')
            .lowercase()

    /** The cursor for the next, older page: the `updated_at` of the last row held. Null when the last page was short (nothing older) or the cursor is empty. */
    fun nextCursor(lastPage: List<Conversation>, pageSize: Int = PAGE_SIZE): String? =
        nextCursorRaw(lastPage.size, lastPage.lastOrNull()?.updatedAtRaw, pageSize)

    /** Same rule on the raw numbers (the repository holds DTOs, not domain rows). */
    fun nextCursorRaw(pageCount: Int, lastUpdatedAt: String?, pageSize: Int = PAGE_SIZE): String? =
        if (pageCount >= pageSize && !lastUpdatedAt.isNullOrBlank()) lastUpdatedAt else null

    /** Appends an older page without showing a conversation twice (a row updated between two reads can sit on both pages). */
    fun appendPage(held: List<Conversation>, page: List<Conversation>): List<Conversation> {
        val known = held.map { it.id }.toHashSet()
        return held + page.filter { known.add(it.id) }
    }

    /** `HH:mm` of the Vietnam clock, the "when" of a row in the today group (web). */
    fun timeOfDay(millis: Long): String = Instant.ofEpochMilli(millis).atZone(VIETNAM).format(DateTimeFormatter.ofPattern("HH:mm"))

    /** `dd/MM/yyyy` of the Vietnam calendar, the "when" of a row a week old or more. */
    fun dateLabel(millis: Long): String = Instant.ofEpochMilli(millis).atZone(VIETNAM).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
}
