package com.tappyai.app.chat.subject

import com.tappyai.app.chat.data.GalleryItem
import com.tappyai.app.chat.data.PresentationBlock
import com.tappyai.app.chat.data.PresentationFrames
import com.tappyai.app.chat.data.ProfileItem
import com.tappyai.app.chat.data.ProfilePoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The subject cards: quick facts (/api/entity-facts), Wikipedia pictures (/api/entity-profile), the server's subject pictures and the gallery (web + iOS). */
class SubjectDataTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun obj(s: String) = json.parseToJsonElement(s).jsonObject

    @Test
    fun `the name key folds diacritics, d-stroke, case and spaces like the web`() {
        assertEquals("da nang", SubjectImages.key("  Đà   Nẵng "))
        assertEquals(SubjectImages.key("Da Nang"), SubjectImages.key("ĐÀ NẴNG"))
        assertEquals("", SubjectImages.key("   "))
    }

    @Test
    fun `a stored subject frame is read by key, https only, first picture of a name wins`() {
        val f = SubjectImages.frame(
            obj("""{"kind":"tappy.subject_images.v1","v":1,"images":[{"name":"Phở","src":"https://x.vn/a.jpg"},{"name":"pho","src":"https://x.vn/b.jpg"},{"name":"Bún","src":"http://x.vn/c.jpg"}],"gallery":[{"name":"Cảnh 1","src":"https://x.vn/g.jpg"}],"stops":[{"name":"Chợ Bến Thành","src":"https://x.vn/s.jpg"}]}"""),
        )!!
        assertEquals(mapOf("pho" to "https://x.vn/a.jpg"), f.images)
        assertEquals("https://x.vn/g.jpg", f.gallery["canh 1"])
        assertEquals("https://x.vn/s.jpg", f.stops["cho ben thanh"])
    }

    @Test
    fun `a frame without a usable picture, or of another kind, is nothing`() {
        assertNull(SubjectImages.frame(obj("""{"kind":"tappy.subject_images.v1","v":1,"images":[{"name":"A","src":"javascript:1"}]}""")))
        assertNull(SubjectImages.frame(obj("""{"kind":"tappy.doc_media.v1","v":1,"images":[]}""")))
        assertNull(SubjectImages.of(emptyList()))
    }

    @Test
    fun `of() takes the last subject frame among the saved media`() {
        val a = obj("""{"kind":"tappy.doc_media.v1","v":1,"items":[]}""")
        val b = obj("""{"kind":"tappy.subject_images.v1","v":1,"images":[{"name":"A","src":"https://x.vn/1.jpg"}]}""")
        assertEquals("https://x.vn/1.jpg", SubjectImages.of(listOf(a, b))!!.images["a"])
    }

    @Test
    fun `quick facts are bounded plain text, at most eight, a pair needs both sides`() {
        val rows = (1..10).joinToString(",") { """{"label":"L$it","value":"V$it"}""" }
        val facts = EntityFacts.parse("""{"facts":[{"label":"Sinh","value":"1971\n06"},{"label":"","value":"x"},{"value":"y"},$rows]}""")
        // eight entries are looked at (as iOS), two of them are not a pair
        assertEquals(6, facts.size)
        assertEquals(EntityFact("Sinh", "1971 06"), facts[0])
        assertEquals(emptyList<EntityFact>(), EntityFacts.parse("not json"))
        assertEquals(emptyList<EntityFact>(), EntityFacts.parse("""{"facts":"no"}"""))
        assertEquals(160, EntityFacts.parse("""{"facts":[{"label":"A","value":"${"v".repeat(400)}"}]}""")[0].value.length)
    }

    @Test
    fun `a wikipedia link gives its title and language, any other link gives nothing`() {
        assertEquals("Elon Musk" to "vi", EntityFacts.wikiTitle("https://vi.wikipedia.org/wiki/Elon_Musk"))
        assertEquals("Hội An" to "en", EntityFacts.wikiTitle("https://en.wikipedia.org/wiki/H%E1%BB%99i_An"))
        assertNull(EntityFacts.wikiTitle("https://example.com/wiki/Elon_Musk"))
        assertNull(EntityFacts.wikiTitle("https://vi.wikipedia.org/w/index.php?title=X"))
        assertNull(EntityFacts.wikiTitle("not a link"))
    }

    @Test
    fun `profile pictures come only from wikimedia hosts and are keyed by name`() {
        val m = EntityFacts.profileImages(
            """{"profiles":[{"name":"Phở","image":"https://upload.wikimedia.org/a.jpg"},{"name":"Bún","image":"https://evil.com/b.jpg"},{"name":"Cơm"},{"name":"Gỏi","image":"http://upload.wikimedia.org/c.jpg"}]}""",
        )
        assertEquals(mapOf("pho" to "https://upload.wikimedia.org/a.jpg"), m)
        assertTrue(EntityFacts.profileImages("[]").isEmpty())
    }

    @Test
    fun `three subjects with one point each are a table, otherwise cards`() {
        fun p(n: Int) = ProfileItem("N", null, List(n) { ProfilePoint(null, "t") }, emptyList())
        assertTrue(SubjectRules.profilesAsTable(listOf(p(1), p(1), p(0))))
        assertFalse(SubjectRules.profilesAsTable(listOf(p(1), p(1))))
        assertFalse(SubjectRules.profilesAsTable(listOf(p(1), p(2), p(1))))
    }

    @Test
    fun `the card picture is Wikipedia first, then the server, else none`() {
        assertEquals("w", SubjectRules.pictureFor("Phở", mapOf("pho" to "w"), mapOf("pho" to "s")))
        assertEquals("s", SubjectRules.pictureFor("Phở", emptyMap(), mapOf("pho" to "s")))
        assertNull(SubjectRules.pictureFor("Phở", emptyMap(), emptyMap()))
    }

    @Test
    fun `the gallery layout follows how many pictures were found and a shot without a picture is not drawn`() {
        assertEquals(SubjectRules.GalleryLayout.None, SubjectRules.galleryLayout(0))
        assertEquals(SubjectRules.GalleryLayout.Wide, SubjectRules.galleryLayout(1))
        assertEquals(SubjectRules.GalleryLayout.Pair, SubjectRules.galleryLayout(2))
        assertEquals(SubjectRules.GalleryLayout.Trio, SubjectRules.galleryLayout(3))
        val shots = SubjectRules.shots(listOf(GalleryItem("Cảnh A", "q"), GalleryItem("Cảnh B", "q")), mapOf("canh b" to "u"))
        assertEquals(listOf("Cảnh B" to "u"), shots)
    }

    @Test
    fun `a declared gallery is read with two or three captions, no address in the query`() {
        fun frame(images: String) = obj("""{"v":1,"kind":"tappy.presentation.v1","presentation":{"v":1,"blocks":[{"id":"g1","type":"gallery","images":$images}]}}""")
        val ok = PresentationFrames.read(frame("""[{"caption":"A","query":"a b"},{"caption":"B","query":"b c"},{"caption":"C","query":"c"},{"caption":"D","query":"d"}]"""))
        assertEquals(3, (ok!!.blocks.single() as PresentationBlock.Gallery).items.size)
        assertNull(PresentationFrames.read(frame("""[{"caption":"A","query":"a"}]""")))
        assertNull(PresentationFrames.read(frame("""[{"caption":"A","query":"https://x.vn"},{"caption":"B","query":"b"}]""")))
        assertNotNull(PresentationFrames.read(frame("""[{"caption":"A","query":"a"},{"caption":"B","query":"b"}]""")))
    }
}
