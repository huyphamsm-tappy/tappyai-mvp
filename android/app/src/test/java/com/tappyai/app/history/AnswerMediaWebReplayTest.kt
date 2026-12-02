package com.tappyai.app.history

import com.tappyai.app.history.data.ConversationDto
import com.tappyai.app.history.data.decodeMessages
import com.tappyai.app.history.data.toDomain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Replays a `GET /api/conversations` row shaped EXACTLY as the web route returns it (read from `src/app/api/conversations/route.ts`
 * + `lib/chat/answerMedia.ts` + `lib/chat/aiMedia.ts` + `lib/chat/documentMeta.ts` and their tests, origin/main 6c060e3):
 *  - the user turn carries `attachments: [{ path, contentType, name?, width?, height?, url }]` (a fresh signed link on every read);
 *  - the assistant turn carries `media` (`tappy.doc_media.v1`, `tappy.subject_images.v1`, the FINAL `tappy.places.v1` view with only the
 *    stored keys of a card) and a computed `document: { kind:'report', title, sourceCount }` when it is a report.
 * The place cards use the real field types of the web `LivePlace` (a hotel's `stars` is a number such as 4.5, `reasons` are
 * `{ attribute, evidence }`, `openingHoursWeek` a map, `stayOffer` an object the card ignores), so a type that does not fit would drop the
 * WHOLE card set when a chat is reopened.
 */
class AnswerMediaWebReplayTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private val hotel = """{"id":"stay:agoda:1","domain":"travel","kind":"stay","name":"Khách sạn Biển Xanh","image":"https://pix8.agoda.net/hotelImages/1/a.jpg","address":"12 Trần Phú, Nha Trang","stars":4.5,"rating":8.6,"ratingCount":1204,"priceSignal":"từ 1.200.000 ₫","stayOffer":{"platform":"Agoda","price":1200000,"currency":"VND","url":"https://www.agoda.com/vi-vn/?cid=1974819","checkedAt":"2026-12-01T03:00:00Z"},"distanceKm":0.8,"categories":["Khách sạn"],"flags":["wifi"],"rank":0,"shortlistPosition":1,"recommended":true,"matchVerdict":"fits","reasons":[{"attribute":"stars","evidence":"4.5 sao","params":{"stars":"4.5"}}],"actions":[{"kind":"book","urlKind":"direct","url":"https://www.agoda.com/vi-vn/?cid=1974819","labelKey":"v3.action.viewOn","platform":"Agoda","attributed":true},{"kind":"call","urlKind":"direct","url":"tel:02838221234","labelKey":"v3.action.call"}]}"""
    private val venue = """{"id":"place:google:g-1","domain":"food","kind":"place","name":"Phở Lệ","image":"https://lh3.googleusercontent.com/p/AF1Qip=w408-h306-k-no","address":"10 Lê Duẩn, Quận 1","rating":4.4,"ratingCount":1281,"openingHours":"10:00 – 22:00","openNow":true,"phone":"028 3822 1234","priceLevel":2,"priceRangeText":"100.000–200.000 ₫","openingHoursWeek":{"Thứ hai":"10:00 – 22:00","Chủ nhật":"10:00 – 22:00"},"tappyRating":{"avg":4.5,"count":3},"distanceKm":1.2,"categories":["Nhà hàng Việt Nam"],"flags":["wifi","outdoorSeating"],"rank":1,"shortlistPosition":2,"reasons":[{"attribute":"rationale","evidence":"gần"}],"tradeOff":{"attribute":"price","evidence":"đắt hơn"},"actions":[{"kind":"maps","urlKind":"direct","url":"https://www.google.com/maps?q=1","labelKey":"v3.action.maps"},{"kind":"review","urlKind":"search","url":"https://www.youtube.com/results?search_query=Ph%E1%BB%9F%20L%E1%BB%87%20review","labelKey":"v3.action.reviewSearch","platform":"YouTube","attributed":false}]}"""
    private val brokenImage = """{"id":"place:google:g-2","domain":"food","kind":"place","name":"Cơm Tấm Ba Ghiền","image":"http://cdn.example/not-https.jpg","address":"11 Lê Duẩn","rank":2,"actions":[]}"""

    private val places = """{"kind":"tappy.places.v1","v":1,"domain":"food","ranked":true,"items":[$venue,$hotel,$brokenImage],"mapsSearchUrl":"https://www.google.com/maps/search/quan+an","picked":["place:google:g-1"],"shown":3}"""
    private val doc = """{"kind":"tappy.doc_media.v1","v":1,"items":[{"title":"Phở","src":"https://upload.wikimedia.org/pho.jpg","source":"wikipedia"},{"title":"Bún chả","src":"https://images.example.com/bun-cha.jpg","source":"web"}]}"""
    private val subject = """{"kind":"tappy.subject_images.v1","v":1,"images":[{"name":"Hồ Gươm","src":"https://images.example.com/hg.jpg"}]}"""

    private val row = """{"id":"c1","title":"Quán phở","category":"general","updated_at":"2026-12-02T01:02:03.456+00:00","is_pinned":false,"is_archived":false,"project_id":null,
      "messages":[
        {"role":"user","content":"Quán phở gần đây? [Attached with this message: photo]","attachments":[{"path":"ai/11111111-1111-4111-8111-111111111111/1764000000000-ab12cd34.jpg","contentType":"image/jpeg","name":"photo.jpg","width":1200,"height":1600,"url":"https://abc.supabase.co/storage/v1/object/sign/chat-media/ai/x.jpg?token=T"}]},
        {"role":"assistant","content":"# Báo cáo phở\n\nNội dung","document":{"kind":"report","title":"Báo cáo phở","sourceCount":3},"media":[$doc,$subject,$places]},
        {"role":"assistant","content":"cũ, không có media"}]}"""

    private fun messages() = json.decodeFromString<ConversationDto>(row).decodeMessages(json).map { it.toDomain() }

    @Test
    fun `the user photo reference with its signed link and the report document come through`() {
        val m = messages()
        assertEquals(3, m.size)
        val photo = m[0].attachments.single()
        assertEquals("image/jpeg", photo.contentType)
        assertTrue(photo.url!!.startsWith("https://"))
        assertEquals("report", m[1].document!!.kind)
        assertEquals(3, m[1].document!!.sourceCount)
        assertTrue(m[2].media.isEmpty())
        assertNull(m[2].document)
    }

    @Test
    fun `the place cards of a web-shaped final view are all read, a hotel with half stars included`() {
        val view = AnswerMedia.placesOf(messages()[1].media)
        assertNotNull("the whole card set must survive a half-star hotel", view)
        assertEquals(listOf("Phở Lệ", "Khách sạn Biển Xanh", "Cơm Tấm Ba Ghiền"), view!!.items.map { it.name })
        assertEquals(4.5, view.items[1].stars!!, 0.0)
        assertEquals(listOf("place:google:g-1"), view.picked)
        assertEquals(3, view.shown)
        assertEquals("gần", view.items[0].reasons.single().evidence)
        assertEquals(2, view.items[1].actions.size)
        // a card picture that is not https is dropped from its card, the card stays
        assertNull(view.items[2].image)
        assertEquals("https://lh3.googleusercontent.com/p/AF1Qip=w408-h306-k-no", view.items[0].image)
    }

    @Test
    fun `the pictures of the answer are read and the three annotations are all kept for the next save`() {
        val media = messages()[1].media
        assertEquals(listOf("tappy.doc_media.v1", "tappy.subject_images.v1", "tappy.places.v1"), media.map { it["kind"].toString().trim('"') })
        assertEquals(listOf("Phở", "Bún chả"), AnswerMedia.docMediaOf(media).map { it.title })
        assertEquals(3, AnswerMedia.fitMessage(media).size)
    }
}
