package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `[TAPPY_MEDIA]` (web mediaHosts.ts, iOS MediaBlock): the allow-lists, the block kinds, and that a raw block never reaches the reader. */
class MediaBlocksTest {
    private fun wrap(json: String) = "[TAPPY_MEDIA]$json[/TAPPY_MEDIA]"
    private val wiki = "https://vi.wikipedia.org/wiki/Elon_Musk"
    private val img = "https://upload.wikimedia.org/a.jpg"

    @Test
    fun `image and page hosts follow the allow-lists, https and no internal names`() {
        assertTrue(MediaBlocks.isAllowedImage(img))
        assertTrue(MediaBlocks.isAllowedImage("https://i1-vnexpress.vnecdn.net/x.jpg"))
        assertFalse(MediaBlocks.isAllowedImage("http://upload.wikimedia.org/a.jpg"))
        assertFalse(MediaBlocks.isAllowedImage("https://evil.com/a.jpg"))
        assertFalse(MediaBlocks.isAllowedImage("https://127.0.0.1/a.jpg"))
        assertFalse(MediaBlocks.isAllowedImage("https://user:pw@upload.wikimedia.org/a.jpg"))
        assertFalse(MediaBlocks.isAllowedImage(null))
        assertTrue(MediaBlocks.isAllowedPage(wiki))
        assertFalse(MediaBlocks.isAllowedPage("https://vi.wikipedia.org/w/index.php?title=X"))
        assertTrue(MediaBlocks.isAllowedPage("https://vnexpress.net/bai-viet-1.html"))
        assertFalse(MediaBlocks.isAllowedPage("https://example.com/bai"))
    }

    @Test
    fun `an entity block becomes a subject card, with the picture only when it is on a Wikimedia host`() {
        val p = MediaBlocks.parse("Hi " + wrap("""{"v":1,"kind":"entity","entity":{"name":"Elon Musk","summary":"Doanh nhan","image":"$img","href":"$wiki"}}"""))
        assertEquals("Hi", p.text)
        val e = (p.blocks.single() as MediaBlock.Entities).entities.single()
        assertEquals(img, e.image)
        val noPic = MediaBlocks.parse(wrap("""{"v":1,"kind":"entity","entity":{"name":"A","summary":"B","image":"https://evil.com/x.jpg","href":"$wiki"}}"""))
        assertNull((noPic.blocks.single() as MediaBlock.Entities).entities.single().image)
        assertTrue(MediaBlocks.parse(wrap("""{"v":1,"kind":"entity","entity":{"name":"A","summary":"B","href":"https://evil.com/wiki/A"}}""")).blocks.isEmpty())
    }

    @Test
    fun `entities keep three at most and no duplicate page`() {
        fun e(n: Int, href: String = "https://vi.wikipedia.org/wiki/P$n") = """{"name":"N$n","summary":"S","href":"$href"}"""
        val p = MediaBlocks.parse(wrap("""{"v":1,"kind":"entities","entities":[${e(1)},${e(2)},${e(1, "https://vi.wikipedia.org/wiki/P1")},${e(3)},${e(4)}]}"""))
        assertEquals(listOf("N1", "N2", "N3"), (p.blocks.single() as MediaBlock.Entities).entities.map { it.name })
    }

    @Test
    fun `news items need an allowed picture and page, the label falls back to the host`() {
        val p = MediaBlocks.parse(
            wrap("""{"v":1,"kind":"news","items":[{"src":"https://i1.vnecdn.net/a.jpg","href":"https://vnexpress.net/a.html","title":"T"},{"src":"https://evil.com/a.jpg","href":"https://vnexpress.net/b.html"}]}"""),
        )
        val n = (p.blocks.single() as MediaBlock.News).items.single()
        assertEquals("vnexpress.net", n.label)
        assertEquals("T", n.title)
    }

    @Test
    fun `option cards are bounded text, the link must be safe https, at most six`() {
        val opts = (1..8).joinToString(",") { """{"name":"O$it","figure":"1 trieu","highlights":["a","b","c","d","e","f"],"href":"${if (it == 1) "https://shop.vn/a" else "http://shop.vn/a"}","linkLabel":"Xem"}""" }
        val b = MediaBlocks.parse(wrap("""{"v":1,"kind":"options","title":"Chon","options":[$opts,{"name":""}]}""")).blocks.single() as MediaBlock.Options
        assertEquals("Chon", b.title)
        assertEquals(6, b.options.size)
        assertEquals("https://shop.vn/a", b.options[0].href)
        assertEquals("Xem", b.options[0].linkLabel)
        assertNull(b.options[1].href)
        assertNull(b.options[1].linkLabel)
        assertEquals(5, b.options[0].highlights.size)
    }

    @Test
    fun `a topic banner is a closed list with its own pictures on the web host`() {
        val t = MediaBlocks.parse(wrap("""{"v":1,"kind":"topic","topic":"currency","variant":2}""")).blocks.single() as MediaBlock.Topic
        assertEquals(2, t.variant)
        assertEquals("https://tappyai.vn/topics/topic-currency-2.webp", MediaBlocks.topicImageUrl("currency", 2, "https://tappyai.vn/"))
        assertEquals("https://tappyai.vn/topics/topic-gold.webp", MediaBlocks.topicImageUrl("gold", 0, "https://tappyai.vn"))
        assertNull(MediaBlocks.topicImageUrl("gold", 2, "https://tappyai.vn"))
        assertNull(MediaBlocks.topicImageUrl("pizza", 0, "https://tappyai.vn"))
        // an out-of-range variant falls back to the first picture; an unknown topic is nothing
        assertEquals(0, (MediaBlocks.parse(wrap("""{"v":1,"kind":"topic","topic":"gold","variant":9}""")).blocks.single() as MediaBlock.Topic).variant)
        assertTrue(MediaBlocks.parse(wrap("""{"v":1,"kind":"topic","topic":"pizza"}""")).blocks.isEmpty())
    }

    @Test
    fun `a malformed, wrong-version, orphan or still-arriving block is stripped and shows nothing`() {
        assertEquals("a b", MediaBlocks.parse("a " + wrap("{not json") + " b").text.replace("  ", " "))
        assertTrue(MediaBlocks.parse(wrap("""{"v":2,"kind":"topic","topic":"gold"}""")).blocks.isEmpty())
        val partial = MediaBlocks.parse("Answer [TAPPY_MEDIA]{\"v\":1,\"kind\":\"ent")
        assertEquals("Answer", partial.text)
        assertEquals("Answer", MediaBlocks.parse("Answer [/TAPPY_MEDIA]").text)
        assertEquals("plain", MediaBlocks.parse("plain").text)
    }

    @Test
    fun `the reply parser strips the media block, keeps the cards and the rest of the text`() {
        val reply = "Elon Musk la ai?\n" + wrap("""{"v":1,"kind":"entity","entity":{"name":"Elon Musk","summary":"Doanh nhan","href":"$wiki"}}""") + "\n[FOLLOWUPS]Tiep|Them[/FOLLOWUPS]"
        val parsed = ChatResponseParser.parse(reply)
        assertFalse(parsed.text.contains("TAPPY_MEDIA"))
        assertFalse(parsed.streamText.contains("TAPPY_MEDIA"))
        assertEquals(1, parsed.mediaBlocks.size)
        assertTrue(parsed.text.startsWith("Elon Musk la ai?"))
        assertEquals(listOf("Tiep", "Them"), parsed.followups)
        // while it is still arriving nothing leaks
        assertFalse(ChatResponseParser.parse("Xin chao [TAPPY_MEDIA]{\"v\":1,\"ki").text.contains("TAPPY"))
    }
}
