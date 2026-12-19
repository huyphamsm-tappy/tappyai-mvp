package com.tappyai.app.chat.subject

import com.tappyai.app.chat.data.ProfilePoint
import com.tappyai.core.designsystem.component.MarkdownPresentation
import com.tappyai.core.designsystem.component.MarkdownPresentation.TimelineEntry

/**
 * How one subject card is arranged, ported from iOS `PresentationRules.profileLayout` (mockup 03/01): the intro first, short labelled facts, the
 * dated points as a small timeline, every other point as a row. Decided from the points' own shape (lead + text length), never from the subject.
 * Each point lands in exactly one place.
 */
object ProfileLayout {
    data class Layout(
        val intro: List<ProfilePoint> = emptyList(),
        val chips: List<ProfilePoint> = emptyList(),
        val timeline: List<TimelineEntry>? = null,
        val rows: List<ProfilePoint> = emptyList(),
    )

    const val MAX_CHIP_TEXT = 28
    private val INTRO_LEADS = setOf("giới thiệu", "tổng quan", "overview", "about", "introduction")

    /** At least two points whose lead is a year or a span of years (web ff2f59c: the key moments); null otherwise. */
    fun timeline(points: List<ProfilePoint>): List<TimelineEntry>? {
        val dated = points.mapNotNull { p ->
            val lead = p.lead?.trim().orEmpty()
            if (lead.isEmpty()) return@mapNotNull null
            MarkdownPresentation.timelineEntry("$lead: ${p.text}")?.takeIf { it.label == lead }
        }
        return dated.takeIf { it.size >= 2 }
    }

    fun of(points: List<ProfilePoint>): Layout {
        val timeline = timeline(points)
        val datedLeads = timeline.orEmpty().map { it.label }.toSet()
        val intro = mutableListOf<ProfilePoint>()
        val chips = mutableListOf<ProfilePoint>()
        val rows = mutableListOf<ProfilePoint>()
        for (p in points) {
            val lead = p.lead?.trim().orEmpty()
            when {
                lead.isNotEmpty() && lead in datedLeads -> Unit
                lead.isEmpty() || lead.lowercase() in INTRO_LEADS -> intro += p
                p.text.length <= MAX_CHIP_TEXT -> chips += p
                else -> rows += p
            }
        }
        return Layout(intro, chips, timeline, rows)
    }
}
