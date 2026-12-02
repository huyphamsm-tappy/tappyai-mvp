package com.tappyai.app.chat.subject

import com.tappyai.app.history.AnswerMedia
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query
import java.net.URI
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The pictures the server found for the subject cards, the declared gallery and the itinerary stops of a reply (`tappy.subject_images.v1`,
 * web `answerDoc/subjectImages.ts`, iOS `SubjectImages`). A picture is matched to its card by a folded name key ([SubjectImages.key]), the same
 * on the web, so "Đà Nẵng" and "da  nang" meet. The frame comes from the saved media of the message ([AnswerMedia] already kept only https
 * pictures within the caps), so it is the same live and on a reopened chat.
 */
data class SubjectImagesFrame(
    val images: Map<String, String> = emptyMap(),
    val gallery: Map<String, String> = emptyMap(),
    val stops: Map<String, String> = emptyMap(),
) {
    val isEmpty: Boolean get() = images.isEmpty() && gallery.isEmpty() && stops.isEmpty()
}

object SubjectImages {
    /** Web `subjectKey`: diacritics removed, `đ` as `d`, lower case, whitespace collapsed, trimmed. */
    fun key(name: String): String {
        val lowered = name.lowercase().replace("đ", "d")
        val folded = Normalizer.normalize(lowered, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return folded.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** The frame of a stored or live `tappy.subject_images.v1` object, or null when no picture survives. Never throws. */
    fun frame(o: JsonObject): SubjectImagesFrame? = runCatching {
        val clean = AnswerMedia.sanitizeSubjectImages(o) ?: return@runCatching null
        val f = SubjectImagesFrame(read(clean["images"]), read(clean["gallery"]), read(clean["stops"]))
        f.takeUnless { it.isEmpty }
    }.getOrNull()

    /** The frame of a message: the last subject-images object among its saved media. */
    fun of(media: List<JsonObject>): SubjectImagesFrame? =
        media.lastOrNull { (it["kind"] as? JsonPrimitive)?.contentOrNull == AnswerMedia.SUBJECT_IMAGES }?.let(::frame)

    private fun read(raw: Any?): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (e in (raw as? JsonArray).orEmpty()) {
            val o = e as? JsonObject ?: continue
            val name = (o["name"] as? JsonPrimitive)?.contentOrNull ?: continue
            val src = (o["src"] as? JsonPrimitive)?.contentOrNull ?: continue
            val k = key(name)
            if (k.isNotEmpty()) out.putIfAbsent(k, src)
        }
        return out
    }

    private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
}

/** How the subject cards and the gallery are laid out (web `PresentationBlocks.tsx`, iOS `PresentationRules`). */
object SubjectRules {
    /** Three or more subjects, each with at most one point, read as a two-column table (subject | point), not as cards. */
    fun profilesAsTable(items: List<com.tappyai.app.chat.data.ProfileItem>): Boolean =
        items.size >= 3 && items.all { it.points.size <= 1 }

    enum class GalleryLayout { None, Wide, Pair, Trio }

    /** By how many pictures were found: 1 = a wide picture, 2 = side by side, 3 = one large and two small. */
    fun galleryLayout(pictures: Int): GalleryLayout = when (pictures) {
        1 -> GalleryLayout.Wide
        2 -> GalleryLayout.Pair
        3 -> GalleryLayout.Trio
        else -> GalleryLayout.None
    }

    /** The picture of a subject card: Wikipedia's first, then the server's subject picture, else none (the card then shows the initial tile). */
    fun pictureFor(name: String, wiki: Map<String, String>, server: Map<String, String>): String? {
        val k = SubjectImages.key(name)
        return wiki[k] ?: server[k]
    }

    /** The plan view with the server's pictures for the stops that had no photo of their own (`stops` of the frame, by [SubjectImages.key] of the stop name). */
    fun withStopPictures(view: com.tappyai.app.chat.plan.PlanCardView, stops: Map<String, String>): com.tappyai.app.chat.plan.PlanCardView {
        if (stops.isEmpty()) return view
        return view.copy(days = view.days.map { d ->
            d.copy(stops = d.stops.map { s -> if (s.photoUrl != null) s else s.copy(photoUrl = stops[SubjectImages.key(s.name)]) })
        })
    }

    /** The gallery shots that have a picture, in the declared order (a shot the server found no picture for is not drawn). */
    fun shots(items: List<com.tappyai.app.chat.data.GalleryItem>, pictures: Map<String, String>): List<Pair<String, String>> =
        items.mapNotNull { i -> pictures[SubjectImages.key(i.caption)]?.let { i.caption to it } }
}

/** One quick fact of a subject card (Wikidata, through the server). */
data class EntityFact(val label: String, val value: String)

/**
 * "Thông tin nhanh" of a subject card (web `lib/chat/entityFacts.ts`, iOS `EntityFacts`): real data with a real source, never written by a model.
 * The response is data, so it is re-checked here: bounded plain text, at most 8 pairs.
 */
object EntityFacts {
    const val MAX_FACTS = 8
    private const val MAX_LABEL = 40
    private const val MAX_VALUE = 160
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(body: String): List<EntityFact> {
        val o = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
        val list = o["facts"] as? JsonArray ?: return emptyList()
        val out = ArrayList<EntityFact>()
        for (item in list.take(MAX_FACTS)) {
            val f = item as? JsonObject ?: continue
            val label = clean(f["label"], MAX_LABEL)
            val value = clean(f["value"], MAX_VALUE)
            if (label.isNotEmpty() && value.isNotEmpty()) out += EntityFact(label, value)
        }
        return out
    }

    /** The Wikipedia title and language of an article link (`https://vi.wikipedia.org/wiki/Elon_Musk` gives "Elon Musk", vi); null for any other link. */
    fun wikiTitle(href: String): Pair<String, String>? {
        val uri = runCatching { URI(href) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host != "vi.wikipedia.org" && host != "en.wikipedia.org") return null
        val path = uri.path ?: return null
        if (!path.startsWith("/wiki/")) return null
        val title = path.removePrefix("/wiki/").replace('_', ' ').trim()
        if (title.isEmpty()) return null
        return title to (if (host.startsWith("vi")) "vi" else "en")
    }

    /**
     * The pictures of a batch answer of `GET /api/entity-profile?t=&t=` (web `lib/chat/entityProfiles.ts`): name the answer used gives a Wikimedia picture,
     * keyed by [SubjectImages.key]. A profile without a picture, or whose picture is not on a Wikimedia host, is left out.
     */
    fun profileImages(body: String): Map<String, String> {
        val o = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyMap()
        val list = o["profiles"] as? JsonArray ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (item in list.take(6)) {
            val p = item as? JsonObject ?: continue
            val name = (p["name"] as? JsonPrimitive)?.contentOrNull ?: continue
            val image = (p["image"] as? JsonPrimitive)?.contentOrNull ?: continue
            if (isWikimediaImage(image)) out.putIfAbsent(SubjectImages.key(name), image)
        }
        return out
    }

    internal fun isWikimediaImage(url: String): Boolean {
        if (url.length > 1024) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() != "https" || uri.userInfo != null) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "upload.wikimedia.org" || host == "thumb.wikimedia.org"
    }

    private fun clean(raw: Any?, max: Int): String {
        val s = (raw as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return ""
        val spaced = s.map { if (it.code < 0x20 || it.code == 0x7f) ' ' else it }.joinToString("")
        return spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(max)
    }
}

/** `GET /api/entity-facts?t=&w=&ui=` and `GET /api/entity-profile?t=&t=`: public routes (no sign-in needed). */
interface SubjectApi {
    @GET("api/entity-facts")
    suspend fun facts(@Query("t") title: String, @Query("w") wiki: String, @Query("ui") ui: String): ResponseBody

    @GET("api/entity-profile")
    suspend fun profiles(@Query("t") names: List<String>): ResponseBody
}

@Module
@InstallIn(SingletonComponent::class)
object SubjectModule {
    @Provides
    @Singleton
    fun provideSubjectApi(retrofit: Retrofit): SubjectApi = retrofit.create(SubjectApi::class.java)
}

@HiltViewModel
class SubjectViewModel @Inject constructor(private val api: SubjectApi) : androidx.lifecycle.ViewModel() {
    private companion object {
        // one ask per subject for the life of the app (the web keeps the same session cache)
        val factsCache = HashMap<String, List<EntityFact>>()
    }

    /** The quick facts of the subject whose Wikipedia page is [href]; empty when the link is no article or the server has none. */
    suspend fun facts(href: String, ui: String): List<EntityFact> {
        val (title, wiki) = EntityFacts.wikiTitle(href) ?: return emptyList()
        val key = "$wiki|$ui|${title.lowercase()}"
        factsCache[key]?.let { return it }
        val r = safeApiCall { api.facts(title, wiki, ui).use { it.string() } }
        val parsed = (r as? NetworkResult.Success)?.let { EntityFacts.parse(it.data) } ?: return emptyList()
        factsCache[key] = parsed
        return parsed
    }

    /** Wikipedia's picture of each name, asked once for the whole block; empty when none is found. */
    suspend fun wikiImages(names: List<String>): Map<String, String> {
        val asked = names.filter { it.isNotBlank() }.take(6)
        if (asked.isEmpty()) return emptyMap()
        val r = safeApiCall { api.profiles(asked).use { it.string() } }
        return (r as? NetworkResult.Success)?.let { EntityFacts.profileImages(it.data) } ?: emptyMap()
    }
}
