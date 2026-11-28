package com.tappyai.app.reviews.data

import android.content.Context

/**
 * The viewer's own "watch without sound" choice, ONE CLIP AT A TIME (web owner decision 2026-11-26:
 * `mutedClips` in `components/explore/VideoPlayer.tsx`, keyed by the clip's url). The speaker button
 * mutes the clip it is on, never the feed; coming back to a muted clip keeps it muted.
 *
 * The web keeps the set for the visit only; here it is REMEMBERED ON THE DEVICE (handoff 4.7), so it
 * is written to SharedPreferences. Bounded ([MAX_KEYS], oldest dropped first) so a long-lived
 * install cannot grow it without limit.
 */
internal class MutedClipSet(initial: List<String> = emptyList(), private val maxKeys: Int = MAX_KEYS) {
    private val keys = LinkedHashSet(initial.filter { it.isNotBlank() })

    fun isMuted(key: String?): Boolean = key != null && key in keys

    /** Marks / unmarks [key]; returns true when the set changed (so the caller knows to save). */
    fun setMuted(key: String?, muted: Boolean): Boolean {
        if (key.isNullOrBlank()) return false
        val changed = if (muted) {
            keys.remove(key) // re-adding moves it to the "newest" end
            keys.add(key)
        } else {
            keys.remove(key)
        }
        while (keys.size > maxKeys) keys.remove(keys.first())
        return changed
    }

    fun snapshot(): List<String> = keys.toList()

    companion object {
        const val MAX_KEYS = 300
    }
}

/** The on-device copy of [MutedClipSet]. Every read/write is guarded: no storage means "not muted". */
internal object ClipMuteStore {
    private const val PREFS = "tappy_clip_mute"
    private const val KEY = "muted_clip_urls"
    private const val SEPARATOR = "\n"

    @Volatile private var cache: MutedClipSet? = null

    private fun load(context: Context): MutedClipSet = cache ?: synchronized(this) {
        cache ?: run {
            val saved = runCatching {
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            }.getOrNull()
            MutedClipSet(saved?.split(SEPARATOR).orEmpty()).also { cache = it }
        }
    }

    fun isMuted(context: Context, clipUrl: String?): Boolean = load(context).isMuted(clipUrl)

    fun setMuted(context: Context, clipUrl: String?, muted: Boolean) {
        val set = load(context)
        if (!set.setMuted(clipUrl, muted)) return
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, set.snapshot().joinToString(SEPARATOR)).apply()
        }
    }
}
