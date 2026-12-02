package com.tappyai.app.chat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `8:` kind tappy.presentation.v1, re-read with the web contract's bounds (src/lib/presentation/contract.ts + read.ts). */
class PresentationFramesTest {

    private fun frame(blocks: String, links: String = "{}") =
        """8:[{"kind":"tappy.presentation.v1","v":1,"presentation":{"v":1,"blocks":[$blocks]},"links":$links}]"""

    private fun read(line: String): PresentationFrame? = (ChatStreamFrames.events(line).singleOrNull() as? ChatStreamEvent.Presentation)?.frame

    @Test fun `compare - columns, rows, pick`() {
        val f = read(frame("""{"id":"c1","type":"compare","title":"Hai máy","columns":["A","B"],"rows":[{"label":"Giá","cells":["1tr","2tr"]},{"label":"Pin","cells":["x"]}],"pick":1}"""))!!
        val c = f.blocks.single() as PresentationBlock.Compare
        assertEquals("Hai máy", c.title)
        assertEquals(listOf("A", "B"), c.columns)
        assertEquals(1, c.rows.size) // the row whose cell count differs from the columns is dropped
        assertEquals(1, c.pick)
    }

    @Test fun `compare - one column, bad pick, text marker are refused`() {
        assertNull(read(frame("""{"id":"c","type":"compare","columns":["A"],"rows":[{"label":"x","cells":["1"]}]}""")))
        assertNull(read(frame("""{"id":"c","type":"compare","columns":["A","B"],"rows":[{"label":"x","cells":["1","2"]}],"pick":5}""")))
        assertNull(read(frame("""{"id":"c","type":"compare","columns":["A","B"],"rows":[{"label":"x","cells":["[TAPPY_PLAN]","2"]}]}""")))
    }

    @Test fun `profiles - points with lead, sources are names not links`() {
        val f = read(frame("""{"id":"p","type":"profiles","items":[{"name":"Vinfast","subtitle":"Xe điện","points":[{"lead":"Giá","text":"từ 300tr"},{"text":""}],"sources":["VnExpress","https://x.vn","VnExpress"]},{"name":"vinfast","points":[{"text":"dup"}]},{"name":"Rỗng","points":[]}]}"""))!!
        val p = f.blocks.single() as PresentationBlock.Profiles
        assertEquals(listOf("Vinfast"), p.items.map { it.name })
        assertEquals(listOf(ProfilePoint("Giá", "từ 300tr")), p.items[0].points)
        assertEquals(listOf("VnExpress"), p.items[0].sources)
    }

    @Test fun `ask - at most 3 questions and 6 distinct options`() {
        val opts = (1..9).joinToString(",") { "\"o${it % 7}\"" }
        val f = read(frame("""{"id":"a","type":"ask","questions":[{"text":"Q1","options":[$opts]},{"text":"Q2","options":[]},{"text":"Q3","options":["x"]},{"text":"Q4","options":["y"]},{"text":"Q5","options":["z"]}]}"""))!!
        val a = f.blocks.single() as PresentationBlock.Ask
        assertEquals(listOf("Q1", "Q3", "Q4"), a.questions.map { it.text })
        assertEquals(6, a.questions[0].options.size)
    }

    @Test fun `booking needs a valid https link for its own id`() {
        val b = """{"id":"b1","type":"booking","kind":"hotel","title":"Khách sạn A","detail":"2 đêm","providerId":"agoda","ref":"r1"}"""
        val ok = """{"b1":{"url":"https://tappyai.app/go/at?x=1","label":"Agoda","providerId":"agoda","handoff":"guest"}}"""
        val booking = read(frame(b, ok))!!.blocks.single() as PresentationBlock.Booking
        assertEquals("Agoda", booking.link.label)
        assertEquals("hotel", booking.kind)
        assertNull(read(frame(b)))
        assertNull(read(frame(b, """{"b1":{"url":"http://x.vn/a","label":"Agoda","providerId":"agoda","handoff":"guest"}}""")))
        assertNull(read(frame(b, """{"b2":{"url":"https://x.vn/a","label":"Agoda","providerId":"agoda","handoff":"guest"}}""")))
        assertNull(read(frame(b, """{"b1":{"url":"https://x.vn/a","label":"Agoda","providerId":"agoda","handoff":"weird"}}""")))
        assertNull(read(frame(b, """{"b1":{"url":"https://chatgpt.com/c/1","label":"x","providerId":"agoda","handoff":"guest"}}""")))
    }

    @Test fun `a gallery is read, unknown blocks are skipped, known ones around them stay`() {
        val f = read(frame("""{"id":"g","type":"gallery","items":[{"caption":"a","query":"b"},{"caption":"c","query":"d"}]},{"id":"z","type":"hologram"},{"id":"a","type":"ask","questions":[{"text":"Q","options":["x"]}]}"""))!!
        assertEquals(listOf("g", "a"), f.blocks.map { it.id })
    }

    @Test fun `wrong version, no blocks, duplicate id and garbage never crash`() {
        assertTrue(ChatStreamFrames.events("""8:[{"kind":"tappy.presentation.v1","v":2,"presentation":{"v":1,"blocks":[]}}]""").isEmpty())
        assertTrue(ChatStreamFrames.events("""8:[{"kind":"tappy.presentation.v1","v":1,"presentation":"x"}]""").isEmpty())
        assertTrue(ChatStreamFrames.events("""8:[{"kind":"tappy.presentation.v1","v":1,"presentation":{"v":1,"blocks":[]}}]""").isEmpty())
        val dup = read(frame("""{"id":"a","type":"ask","questions":[{"text":"Q","options":["x"]}]},{"id":"a","type":"ask","questions":[{"text":"R","options":["y"]}]}"""))!!
        assertEquals(1, dup.blocks.size)
    }
}
