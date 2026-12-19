package com.tappyai.app.history

import com.tappyai.app.chat.PLACES_ANNOTATION_KIND
import com.tappyai.app.chat.PlacesLiveView
import com.tappyai.app.chat.data.DocMediaItem
import com.tappyai.app.chat.data.OneBrainFrames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

/**
 * The pictures and place cards INSIDE an answer, kept with the saved conversation (web `lib/chat/answerMedia.ts`, owner 1/12/2026: a reopened chat shows them again).
 *
 * A saved assistant message carries `media`: the live annotations of that reply, re-validated, as REFERENCES - https picture URLs plus the names they belong to, never bytes:
 *  - `tappy.doc_media.v1` `{ v:1, items:[{ title, src, source:"wikipedia"|"web", href? }] }`: the pictures of a report's sections or a list's items;
 *  - `tappy.subject_images.v1` `{ v:1, images:[{ name, src }], gallery?, stops? }`: the pictures of subject cards, a gallery and itinerary stops;
 *  - `tappy.places.v1`: exactly the place-card frame the live chat sent.
 * Every save replaces the whole row, so the media of the OLD assistant messages must be sent back with each save or the server drops it. A picture whose address no longer
 * works is hidden by the renderer (onError); the server checks and limits everything again, the budget here only keeps a save from being refused. Pure, no I/O.
 */
internal object AnswerMedia {
    const val DOC_MEDIA = OneBrainFrames.DOC_MEDIA_KIND
    const val SUBJECT_IMAGES = "tappy.subject_images.v1"
    const val PLACES = PLACES_ANNOTATION_KIND

    /** The picture annotations (doc media + subject images) of one message never take more than this (server `ANSWER_MEDIA_MAX_MESSAGE_BYTES`). */
    const val MAX_PICTURES_BYTES = 24 * 1024
    /** The place cards of one message never take more than this (server `PLACES_MAX_MESSAGE_BYTES`). */
    const val MAX_PLACES_BYTES = 32 * 1024
    /** All the media of one conversation never takes more than this (server `ANSWER_MEDIA_MAX_TOTAL_BYTES`). */
    const val MAX_TOTAL_BYTES = 256 * 1024
    /** The conversation row cap (server `CONVERSATION_PAYLOAD_BYTES`) and the room kept for everything else in it. */
    const val ROW_BYTES = 512 * 1024
    private const val ROW_HEADROOM = 4096

    private const val MAX_SUBJECT_IMAGES = 6
    private const val MAX_GALLERY_IMAGES = 3
    private const val MAX_STOP_IMAGES = 10

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.kind(): String? = str("kind")
    private fun JsonObject.version(): Double? = (this["v"] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toDoubleOrNull()
    private fun clean(s: String?, max: Int) = s.orEmpty().replace(Regex("""[\u0000-\u001f<>]"""), " ").replace(Regex("""\s+"""), " ").trim().take(max)
    private fun size(o: JsonElement) = o.toString().toByteArray(Charsets.UTF_8).size

    private fun safeSrc(s: String?): String? = s?.takeIf { it.length <= 2048 && OneBrainFrames.isSafeHttpsUrl(it) }

    // ---- reading what the server stored ---------------------------------------------------------

    /** The `media` of a stored assistant message: only the three known kinds at version 1, each re-validated; anything else is dropped. A missing or odd value gives nothing. */
    fun readStored(raw: JsonElement?): List<JsonObject> {
        val list = raw as? JsonArray ?: return emptyList()
        return list.mapNotNull { (it as? JsonObject)?.let(::sanitize) }
    }

    /** One annotation as it may be shown or sent: re-validated by its own kind's rules, or null. */
    fun sanitize(o: JsonObject): JsonObject? = when (o.kind()) {
        DOC_MEDIA -> sanitizeDocMedia(o)
        SUBJECT_IMAGES -> sanitizeSubjectImages(o)
        PLACES -> sanitizePlaces(o)
        else -> null
    }

    private fun sanitizeDocMedia(o: JsonObject): JsonObject? {
        if (o.version() != 1.0) return null
        val items = OneBrainFrames.docMedia(o)
        if (items.isEmpty()) return null
        // `href` (the page a picture came from) is kept when it is a safe https address
        val hrefs = (o["items"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject) }
        return docMediaJson(items, hrefs)
    }

    /** The doc-media annotation of live [items] (the stream's own frame is parsed into them), in the shape the server stores. */
    fun docMediaJson(items: List<DocMediaItem>, withHrefs: List<JsonObject> = emptyList()): JsonObject = buildJsonObject {
        put("kind", DOC_MEDIA)
        put("v", 1)
        put("items", buildJsonArray {
            items.forEach { i ->
                add(buildJsonObject {
                    put("title", i.title)
                    put("src", i.src)
                    put("source", i.source)
                    withHrefs.firstOrNull { it.str("src") == i.src }?.str("href")?.let(::safeSrc)?.let { put("href", it) }
                })
            }
        })
    }

    private fun imageList(o: JsonObject, key: String, cap: Int): JsonArray? {
        val list = o[key] as? JsonArray ?: return null
        val seen = HashSet<String>()
        val out = list.mapNotNull { e ->
            val io = e as? JsonObject ?: return@mapNotNull null
            val name = clean(io.str("name"), 80).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val src = safeSrc(io.str("src")) ?: return@mapNotNull null
            if (!seen.add(name.lowercase())) return@mapNotNull null
            buildJsonObject { put("name", name); put("src", src) }
        }.take(cap)
        return out.takeIf { it.isNotEmpty() }?.let { JsonArray(it) }
    }

    /** Port of web `sanitizeSubjectImages`: at most 6 card pictures, 3 gallery pictures and 10 stop pictures, each with a name and a safe https address; nothing valid gives null. */
    fun sanitizeSubjectImages(o: JsonObject): JsonObject? {
        if (o.kind() != SUBJECT_IMAGES || o.version() != 1.0) return null
        val images = imageList(o, "images", MAX_SUBJECT_IMAGES)
        val gallery = imageList(o, "gallery", MAX_GALLERY_IMAGES)
        val stops = imageList(o, "stops", MAX_STOP_IMAGES)
        if (images == null && gallery == null && stops == null) return null
        return buildJsonObject {
            put("kind", SUBJECT_IMAGES)
            put("v", 1)
            put("images", images ?: JsonArray(emptyList()))
            gallery?.let { put("gallery", it) }
            stops?.let { put("stops", it) }
        }
    }

    private fun sanitizePlaces(o: JsonObject): JsonObject? {
        // a preliminary set is never a final view; a frame the app cannot read as cards is not kept
        if ((o["preliminary"] as? JsonPrimitive)?.contentOrNull == "true") return null
        val view = readPlaces(o) ?: return null
        return if (view.items.isNotEmpty()) o else null
    }

    /** The place cards of a stored or live frame as the renderer reads them: a picture whose address is not a safe https one is dropped from its card. */
    fun readPlaces(o: JsonObject): PlacesLiveView? {
        val view = runCatching { json.decodeFromJsonElement<PlacesLiveView>(o) }.getOrNull() ?: return null
        if (view.items.isEmpty()) return null
        return view.copy(items = view.items.map { p -> if (p.image != null && safeSrc(p.image) == null) p.copy(image = null) else p })
    }

    // ---- what a message's media is, from the pieces of one reading ------------------------------

    /** The stored media of a message: its pictures and its place cards, read back into what the reader draws. */
    fun docMediaOf(media: List<JsonObject>): List<DocMediaItem> =
        media.firstOrNull { it.kind() == DOC_MEDIA }?.let(OneBrainFrames::docMedia).orEmpty()

    fun placesOf(media: List<JsonObject>): PlacesLiveView? =
        media.lastOrNull { it.kind() == PLACES }?.let(::readPlaces)

    /** The annotations of a live reply, in the server's order (doc media, subject images, places); only the ones that hold something. */
    fun forLive(docMedia: List<DocMediaItem>, subject: JsonObject?, places: JsonObject?, placesFinal: Boolean): List<JsonObject> = listOfNotNull(
        docMedia.takeIf { it.isNotEmpty() }?.let { docMediaJson(it) },
        subject?.let(::sanitizeSubjectImages),
        places?.takeIf { placesFinal }?.let(::sanitizePlaces),
    )

    // ---- the budget: a save must never be refused because of its media --------------------------

    /**
     * Holds one message's media to its caps: the picture annotations to 24 KB in all (one that does not fit is left out whole), the place cards to 32 KB by dropping
     * the LAST cards (the ones behind "Xem them") until they fit; a set that still does not fit is left out.
     */
    fun fitMessage(media: List<JsonObject>): List<JsonObject> {
        val pictures = ArrayList<JsonObject>()
        var used = 2
        for (a in media.filter { it.kind() == DOC_MEDIA || it.kind() == SUBJECT_IMAGES }) {
            val n = size(a) + 1
            if (used + n > MAX_PICTURES_BYTES) continue
            used += n
            pictures += a
        }
        val places = media.lastOrNull { it.kind() == PLACES }?.let(::fitPlaces)
        return pictures + listOfNotNull(places)
    }

    private fun fitPlaces(o: JsonObject): JsonObject? {
        var items = (o["items"] as? JsonArray)?.toList().orEmpty()
        fun build(list: List<JsonElement>): JsonObject {
            val ids = list.mapNotNull { (it as? JsonObject)?.str("id") }.toSet()
            return JsonObject(o.filterKeys { it != "items" && it != "picked" && it != "shown" } + buildMap<String, JsonElement> {
                put("items", JsonArray(list))
                (o["picked"] as? JsonArray)?.let { p -> put("picked", JsonArray(p.filter { (it as? JsonPrimitive)?.contentOrNull in ids })) }
                (o["shown"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.let { put("shown", JsonPrimitive(minOf(it, list.size))) }
            })
        }
        var view = build(items)
        while (items.size > 1 && size(view) > MAX_PLACES_BYTES) { items = items.dropLast(1); view = build(items) }
        return view.takeIf { items.isNotEmpty() && size(it) <= MAX_PLACES_BYTES }
    }

    /**
     * The media of every message of a conversation, held to the budget (web `applyMediaBudget`): each message to its own caps, then the whole to 256 KB or what is left of the
     * 512 KB row once the text alone is counted, newest messages first; a message whose media does not fit loses ONLY its media. [textBytes] is the size of the messages without media.
     */
    fun budget(perMessage: List<List<JsonObject>>, textBytes: Int): List<List<JsonObject>> {
        val room = maxOf(0, minOf(MAX_TOTAL_BYTES, ROW_BYTES - textBytes - ROW_HEADROOM))
        val fitted = perMessage.map { if (it.isEmpty()) it else fitMessage(it) }
        var used = 0
        val keep = HashSet<Int>()
        for (i in fitted.indices.reversed()) {
            if (fitted[i].isEmpty()) continue
            val n = JsonArray(fitted[i]).toString().toByteArray(Charsets.UTF_8).size + 9 // bytes, not characters: Vietnamese text is 2-3 bytes a letter
            if (used + n > room) continue
            used += n
            keep += i
        }
        return fitted.mapIndexed { i, m -> if (i in keep) m else emptyList() }
    }
}
