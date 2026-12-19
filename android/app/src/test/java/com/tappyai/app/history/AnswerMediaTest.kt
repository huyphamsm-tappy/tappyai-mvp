package com.tappyai.app.history

import com.tappyai.app.chat.data.DocMediaItem
import com.tappyai.app.history.data.StoredMessageDto
import com.tappyai.app.history.data.toDomain
import com.tappyai.app.history.data.toDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Web `answerMedia.ts`: the pictures and place cards saved with an assistant reply come back on a reopened chat and are sent back on every save, inside the server's caps. */
class AnswerMediaTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private fun obj(s: String) = json.parseToJsonElement(s).jsonObject

    private val doc = """{"kind":"tappy.doc_media.v1","v":1,"items":[{"title":"Hoi An","src":"https://upload.wikimedia.org/a.jpg","source":"wikipedia","href":"https://vi.wikipedia.org/wiki/Hoi_An"},{"title":"Bad","src":"http://x.vn/a.jpg","source":"web"},{"title":"Local","src":"https://localhost/a.jpg","source":"web"}]}"""
    private val subject = """{"kind":"tappy.subject_images.v1","v":1,"images":[{"name":"Pho","src":"https://x.vn/p.jpg"},{"name":"pho","src":"https://x.vn/p2.jpg"},{"name":"Bun","src":"javascript:alert(1)"}],"gallery":[{"name":"Cap 1","src":"https://x.vn/g.jpg"}],"stops":[{"name":"Cho","src":"https://x.vn/c.jpg"}]}"""
    private val places = """{"kind":"tappy.places.v1","v":1,"domain":"food","ranked":true,"items":[{"id":"a","name":"Quan A","image":"https://x.vn/a.jpg","rating":4.5},{"id":"b","name":"Quan B","image":"http://x.vn/b.jpg"}],"mapsSearchUrl":"https://www.google.com/maps/search/x","picked":["a"],"shown":3}"""

    private fun stored(media: String) = json.parseToJsonElement(media)

    @Test
    fun `the three kinds are read back, everything else is ignored`() {
        val m = AnswerMedia.readStored(stored("[$doc,$subject,$places,{\"kind\":\"tappy.turn_status.v1\",\"v\":1},{\"kind\":\"tappy.doc_media.v2\",\"v\":2},7]"))
        assertEquals(listOf("tappy.doc_media.v1", "tappy.subject_images.v1", "tappy.places.v1"), m.map { it["kind"]!!.jsonPrimitive.content })
        assertTrue(AnswerMedia.readStored(null).isEmpty())
        assertTrue(AnswerMedia.readStored(stored("{\"a\":1}")).isEmpty())
    }

    @Test
    fun `doc media keeps only https pictures of a real host, with the source and the page it came from`() {
        val items = AnswerMedia.docMediaOf(AnswerMedia.readStored(stored("[$doc]")))
        assertEquals(listOf(DocMediaItem("Hoi An", "https://upload.wikimedia.org/a.jpg", "wikipedia")), items)
        val kept = AnswerMedia.readStored(stored("[$doc]")).single()["items"]!!.jsonArray.single().jsonObject
        assertEquals("https://vi.wikipedia.org/wiki/Hoi_An", kept["href"]!!.jsonPrimitive.content)
        assertTrue(AnswerMedia.readStored(stored("[{\"kind\":\"tappy.doc_media.v1\",\"v\":1,\"items\":[{\"title\":\"x\",\"src\":\"http://x.vn/a.jpg\"}]}]")).isEmpty())
    }

    @Test
    fun `subject images follow the web rules - one per name, https only, caps per list`() {
        val s = AnswerMedia.readStored(stored("[$subject]")).single()
        assertEquals(listOf("Pho"), s["images"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertEquals(1, s["gallery"]!!.jsonArray.size)
        assertEquals(1, s["stops"]!!.jsonArray.size)
        val many = """{"kind":"tappy.subject_images.v1","v":1,"images":[${(1..9).joinToString(",") { "{\"name\":\"N$it\",\"src\":\"https://x.vn/$it.jpg\"}" }}]}"""
        assertEquals(6, AnswerMedia.readStored(stored("[$many]")).single()["images"]!!.jsonArray.size)
        assertTrue(AnswerMedia.readStored(stored("[{\"kind\":\"tappy.subject_images.v1\",\"v\":1,\"images\":[{\"name\":\"a\",\"src\":\"http://x\"}]}]")).isEmpty())
    }

    @Test
    fun `place cards come back as the live view with a broken picture address dropped from its card`() {
        val view = AnswerMedia.placesOf(AnswerMedia.readStored(stored("[$places]")))
        assertNotNull(view)
        assertEquals(listOf("Quan A", "Quan B"), view!!.items.map { it.name })
        assertEquals("https://x.vn/a.jpg", view.items[0].image)
        assertNull(view.items[1].image)
        assertEquals(listOf("a"), view.picked)
        assertEquals(3, view.shown)
        assertEquals("https://www.google.com/maps/search/x", view.mapsSearchUrl)
        // a preliminary set or one with no cards is not kept
        assertTrue(AnswerMedia.readStored(stored("[{\"kind\":\"tappy.places.v1\",\"v\":1,\"preliminary\":true,\"items\":[{\"name\":\"A\"}]}]")).isEmpty())
        assertTrue(AnswerMedia.readStored(stored("[{\"kind\":\"tappy.places.v1\",\"v\":1,\"items\":[]}]")).isEmpty())
    }

    @Test
    fun `an assistant row keeps its media through read, domain and the next save body`() {
        val dto = json.decodeFromString<StoredMessageDto>("""{"role":"assistant","content":"Xin chao","media":[$doc,$places]}""")
        val domain = dto.toDomain()
        assertEquals(2, domain.media.size)
        val body = json.parseToJsonElement(json.encodeToString(domain.toDto())).jsonObject
        assertEquals(2, body["media"]!!.jsonArray.size)
        // a user row has none, and a row without media sends none (the key is left out)
        assertTrue(json.decodeFromString<StoredMessageDto>("""{"role":"user","content":"hi","media":[$doc]}""").toDomain().media.isEmpty())
        assertFalse(json.parseToJsonElement(json.encodeToString(json.decodeFromString<StoredMessageDto>("""{"role":"assistant","content":"x"}""").toDomain().toDto())).jsonObject.containsKey("media"))
    }

    @Test
    fun `a live reply's media is its pictures, its subject images and a FINAL place set, in that order`() {
        val live = AnswerMedia.forLive(listOf(DocMediaItem("A", "https://x.vn/a.jpg", "web")), obj(subject), obj(places), placesFinal = true)
        assertEquals(listOf("tappy.doc_media.v1", "tappy.subject_images.v1", "tappy.places.v1"), live.map { it["kind"]!!.jsonPrimitive.content })
        assertEquals(listOf("tappy.doc_media.v1", "tappy.subject_images.v1"), AnswerMedia.forLive(listOf(DocMediaItem("A", "https://x.vn/a.jpg", "web")), obj(subject), obj(places), placesFinal = false).map { it["kind"]!!.jsonPrimitive.content })
        assertTrue(AnswerMedia.forLive(emptyList(), null, null, placesFinal = true).isEmpty())
    }

    private fun bigPlaces(n: Int): JsonObject = obj(
        """{"kind":"tappy.places.v1","v":1,"domain":"food","items":[${(1..n).joinToString(",") { "{\"id\":\"p$it\",\"name\":\"Quan so $it\",\"address\":\"${"d".repeat(400)}\"}" }}],"picked":["p1","p$n"],"shown":$n}""",
    )

    @Test
    fun `place cards over 32 KB lose their LAST cards until they fit, picked and shown follow`() {
        val fitted = AnswerMedia.fitMessage(listOf(bigPlaces(120))).single()
        assertTrue(fitted.toString().length <= AnswerMedia.MAX_PLACES_BYTES)
        val n = fitted["items"]!!.jsonArray.size
        assertTrue(n in 2..119)
        assertEquals(listOf("p1"), fitted["picked"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(n, fitted["shown"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `pictures over 24 KB leave the annotation that does not fit out whole`() {
        fun img(list: String, n: Int) = (1..n).joinToString(",") { "{\"name\":\"$list$it\",\"src\":\"https://x.vn/${"p".repeat(1900)}$list$it.jpg\"}" }
        val bigSubject = AnswerMedia.sanitize(obj("""{"kind":"tappy.subject_images.v1","v":1,"images":[${img("i", 6)}],"gallery":[${img("g", 3)}],"stops":[${img("s", 10)}]}"""))!!
        assertTrue(bigSubject.toString().length > AnswerMedia.MAX_PICTURES_BYTES)
        val kept = AnswerMedia.fitMessage(listOf(AnswerMedia.sanitize(obj(doc))!!, bigSubject))
        assertEquals(listOf("tappy.doc_media.v1"), kept.map { it["kind"]!!.jsonPrimitive.content })
    }

    @Test
    fun `the conversation budget keeps the newest messages first and a message loses only its media`() {
        // each message carries about 20 KB of place cards: 256 KB holds only some of thirty
        val per = List(30) { listOf(bigPlaces(45)) }
        val one = AnswerMedia.fitMessage(per[0]).single().let { JsonArray(listOf(it)).toString().length + 9 }
        val out = AnswerMedia.budget(per, textBytes = 1000)
        val kept = out.count { it.isNotEmpty() }
        assertEquals(AnswerMedia.MAX_TOTAL_BYTES / one, kept)
        assertTrue(kept in 2..29)
        assertTrue(out.last().isNotEmpty())
        assertTrue(out.first().isEmpty())
        // text alone close to the row cap: no media at all
        assertTrue(AnswerMedia.budget(per, textBytes = AnswerMedia.ROW_BYTES - 100).all { it.isEmpty() })
    }
}
