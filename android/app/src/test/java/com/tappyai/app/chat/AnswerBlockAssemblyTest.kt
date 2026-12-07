package com.tappyai.app.chat

import com.tappyai.app.chat.data.PresentationBlock
import com.tappyai.app.chat.data.PresentationFrame
import com.tappyai.app.chat.data.ProfileItem
import com.tappyai.app.chat.data.ProfilePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 07/12 (iOS AnswerBlockAssembly parity): one rule for every question, never a list of known names. */
class AnswerBlockAssemblyTest {
    private fun place(name: String, rank: Int = 0) = PlaceCardView(name = name, rank = rank)
    private fun profile(name: String, vararg leads: String) =
        ProfileItem(name, null, leads.map { ProfilePoint(it, "x") }, listOf("nguon"))

    @Test fun `nameKey folds accents case and punctuation`() {
        assertEquals("chaosohuyetthapcam", AnswerBlockAssembly.nameKey("Cháo Sò Huyết – Thập Cẩm"))
        assertEquals("dalat", AnswerBlockAssembly.nameKey("Đà Lạt"))
    }

    @Test fun `sameSubject needs equal keys or a contained name of at least five letters`() {
        assertTrue(AnswerBlockAssembly.sameSubject("Phở Thìn", "pho thin"))
        assertTrue(AnswerBlockAssembly.sameSubject("Quán Bún Chả Hương Liên", "Hương Liên"))
        assertFalse("too short to be a name", AnswerBlockAssembly.sameSubject("Bún Chả Hương Liên", "Bún"))
        assertFalse(AnswerBlockAssembly.sameSubject("", "abc"))
    }

    @Test fun `entries give a profile to at most one card`() {
        val e = AnswerBlockAssembly.entries(
            listOf(place("Phở Thìn"), place("Phở Thìn Lò Đúc", 1)),
            listOf(profile("Phở Thìn", "Giờ")),
        )
        assertEquals(1, e[0].points.size)
        assertTrue(e[1].points.isEmpty())
    }

    @Test fun `frameBesidePlaces - places drop profiles and compare, a text table drops only compare (iOS PresentationRules framed)`() {
        val cmp = PresentationBlock.Compare("c", null, listOf("A", "B"), emptyList(), null)
        val prof = PresentationBlock.Profiles("p", null, listOf(profile("a")))
        val ask = PresentationBlock.Ask("q", emptyList())
        val frame = PresentationFrame(listOf(cmp, prof, ask))
        assertEquals(listOf(ask), AnswerBlockAssembly.frameBesidePlaces(frame, hasPlaces = true, textHasTable = false)!!.blocks)
        assertEquals(listOf(prof, ask), AnswerBlockAssembly.frameBesidePlaces(frame, hasPlaces = false, textHasTable = true)!!.blocks)
        assertEquals(listOf(cmp, prof, ask), AnswerBlockAssembly.frameBesidePlaces(frame, hasPlaces = false, textHasTable = false)!!.blocks)
        assertNull(AnswerBlockAssembly.frameBesidePlaces(PresentationFrame(listOf(cmp)), hasPlaces = true, textHasTable = false))
    }

    @Test fun `textHasTable needs header, dashes row and a row`() {
        assertTrue(AnswerBlockAssembly.textHasTable("Intro\n\n| A | B |\n|---|:--:|\n| 1 | 2 |\n"))
        assertTrue(AnswerBlockAssembly.textHasTable("A | B\n--- | ---\n1 | 2"))
        assertFalse(AnswerBlockAssembly.textHasTable("A | B\n--- | ---"))
        assertFalse(AnswerBlockAssembly.textHasTable("just text\n- a | b\n- c"))
    }

    @Test fun `frameWithoutProfiles drops them and is null when nothing is left`() {
        val only = PresentationFrame(listOf(PresentationBlock.Profiles("p", null, listOf(profile("a")))))
        assertNull(AnswerBlockAssembly.frameWithoutProfiles(only))
        val mixed = PresentationFrame(listOf(PresentationBlock.Profiles("p", null, emptyList()), PresentationBlock.Ask("q", emptyList())))
        assertEquals(1, AnswerBlockAssembly.frameWithoutProfiles(mixed)!!.blocks.size)
    }

    @Test fun `shownPoints hides only what the card already prints`() {
        val pts = listOf(ProfilePoint("Giờ tối nay", "mở"), ProfilePoint("Đánh giá", "4/5"), ProfilePoint("Đặt giao", "Có"))
        assertEquals(listOf("Đặt giao"), AnswerBlockAssembly.shownPoints(pts, true, true).map { it.lead })
        assertEquals(3, AnswerBlockAssembly.shownPoints(pts, false, false).size)
    }

    @Test fun `splitLead splits the opening paragraph and refuses other openings`() {
        assertEquals("Mở đầu." to "Phần sau.", splitLead("Mở đầu.\n\nPhần sau."))
        assertEquals("Một đoạn." to "", splitLead("Một đoạn."))
        assertNull(splitLead("## Tiêu đề\n\nnội dung"))
        assertNull(splitLead("- gạch đầu dòng\n\nnội dung"))
        assertNull(splitLead("  "))
    }

    @Test fun `rating pill uses the language's decimal mark and k for thousands`() {
        assertEquals("4,8 (3,0k)", placeRatingPill(4.8, 3000, true))
        assertEquals("4.6 (120)", placeRatingPill(4.6, 120, false))
        assertEquals("4,0", placeRatingPill(4.0, null, true))
        assertNull(placeRatingPill(null, 10, true))
    }
}
