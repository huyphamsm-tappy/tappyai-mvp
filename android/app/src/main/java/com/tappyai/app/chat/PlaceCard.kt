package com.tappyai.app.chat

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyImage
import com.tappyai.core.designsystem.component.isOpenableLink
import com.tappyai.core.designsystem.theme.TappyShapes
import com.tappyai.core.designsystem.theme.TappySpacing
import com.tappyai.core.designsystem.theme.tappyCategoryColors
import java.net.URI

/**
 * The place DECISION on Android — the counterpart of web's `PlaceDecision.tsx`.
 *
 * The INFORMATION is web's, field for field (the Web Chat Information Contract audit,
 * 2026-09-12): the same facts on a card, the same actions in the same groups, the same filter
 * rule, the same badges. The PRESENTATION is the phone's:
 *
 *   filter chips  →  ONE merchant card per viewport, swiped horizontally  →  page dots  →  map CTA
 *
 * Web draws three cards in a desktop grid and lets the filter count stand for the rest; a phone
 * has one column, and three full cards stacked under a reply are a wall. So the same ranked set is
 * a pager: card #1 first, #2 one swipe away, every merchant reachable. Nothing about the SET
 * changes — the server's order is the page order, the filters only choose which pages exist,
 * and a card's "#N" is its position in the server's list even when a chip has hidden #1.
 *
 * Every card renders what the server already decided and states nothing of its own:
 *
 *   - every row is conditional on the server having supplied the value. A place the source knew
 *     only a name and a map link for renders a name and a map button — never a placeholder;
 *   - the filters only choose WHICH rows show, never a different order — nothing is re-sorted,
 *     re-scored or re-grouped on the client;
 *   - a chip appears only when at least one row satisfies it AND at least one does not (web
 *     `buildFilters`);
 *   - "#N" and "Phổ biến" appear only where web puts them — when the engine actually RANKED the
 *     set, and for the top place with enough ratings for the word to mean something.
 *
 * Row for row this is web's `PlaceCard` (design/v3-phase4, ported 2026-09-12): rating with its
 * count or the hotel class; Tappy's own rating; address; the phone NUMBER; hours and the open
 * state; price band and distance; the provider's price range; a snippet reference price; chips;
 * "Vì sao" — the ranker's reasons; the trade-off; then the actions. What the wire carries but web
 * does not draw — ids, verdicts, the published week of hours — is not drawn here either.
 *
 * WHY SOME DURABLE CARDS ARE THINNER THAN THE LIVE ONE. The live card is built from the `8:`
 * annotation, which is never stored; the durable card from the message text, which is. Google
 * Places content must not be stored, so a Google-sourced row persists only its identifiers and
 * our own derived values (`mayPersist` on the server). A licensing outcome, not a bug.
 */

/** Enough Google ratings that "popular" is a description rather than a flourish (web parity). */
private const val POPULAR_MIN_RATINGS = 100

/** Web `filterRated`: a rating this high is what the chip means by "top rated". */
internal const val RATED_MIN = 4.5

/** Web parity: only the first two provider categories become chips. */
internal const val CATEGORY_CHIPS = 2

/**
 * How many merchants the carousel pages through — web `VISIBLE`. The owner's rule (2026-09-12):
 * the first three fully, the rest through "Tất cả (N)" and "Xem tất cả trên bản đồ".
 */
internal const val PLACES_VISIBLE = 3

/** Web parity: `priceBand` in PlaceDecision.tsx — one to four `₫`, or nothing at all. */
internal fun priceBand(level: Int?): String? =
    if (level == null || level < 1 || level > 4) null else "₫".repeat(level)

// ── Filters (pure — the rule web's `buildFilters` uses, tested directly) ────────────────────

enum class PlaceFilterId { All, Open, Rated, Wifi, Outdoor, Vegetarian }

data class PlaceFilter(val id: PlaceFilterId, val matches: (PlaceCardView) -> Boolean)

/**
 * The filter row, derived from the rows themselves.
 *
 * `All` is always first. Every other chip is offered only when it would actually change the
 * result: at least one row matches and at least one does not. A chip every row passes (or none
 * does) is pure noise and is not built.
 */
internal fun placeFilters(items: List<PlaceCardView>): List<PlaceFilter> {
    val candidates = listOf(
        PlaceFilter(PlaceFilterId.Open) { it.openNow == true },
        PlaceFilter(PlaceFilterId.Rated) { (it.rating ?: 0.0) >= RATED_MIN },
        PlaceFilter(PlaceFilterId.Wifi) { "wifi" in it.flags },
        PlaceFilter(PlaceFilterId.Outdoor) { "outdoorSeating" in it.flags },
        PlaceFilter(PlaceFilterId.Vegetarian) { "vegetarian" in it.flags },
    )
    val useful = candidates.filter { f ->
        val n = items.count(f.matches)
        n > 0 && n < items.size
    }
    return listOf(PlaceFilter(PlaceFilterId.All) { true }) + useful
}

/**
 * The pages of the carousel: EVERY row the chip admits, in SERVER order — web parity with the
 * horizontal carousel (owner decision 2026-09-17): a swipe reveals the next card, nothing is cut
 * at three. [PLACES_VISIBLE] only decides when the chip row must show the count.
 */
internal fun carouselPlaces(items: List<PlaceCardView>, filter: PlaceFilter): List<PlaceCardView> =
    items.filter(filter.matches)

/**
 * Item 2 (2026-09-19): the cards above the fold. With [shown] set and the "All" chip active and the
 * fold closed, only the first [shown] cards page; a chip shows every admitted row (a chip that
 * could only choose among three is decoration). Opening the fold is a client action — never a
 * new turn, never a new search. Web parity: `PlaceDecision.tsx`.
 */
internal fun foldedPlaces(items: List<PlaceCardView>, shown: Int?, expanded: Boolean, filter: PlaceFilter): Pair<List<PlaceCardView>, Int> {
    val folded = shown != null && shown > 0 && !expanded && filter.id == PlaceFilterId.All && items.size > shown
    val pages = carouselPlaces(if (folded) items.take(shown!!) else items, filter)
    val hidden = if (folded) items.drop(shown!!).count(filter.matches) else 0
    return pages to hidden
}

/**
 * Web parity: the chip row shows when a chip can actually change the result, and also when the
 * payload holds more rows than the carousel pages through — the count is then the honest answer
 * to "is this all of them?".
 */
internal fun showsFilterRow(items: List<PlaceCardView>, filters: List<PlaceFilter>): Boolean =
    filters.size > 1 || items.size > PLACES_VISIBLE

// ── Actions (pure) ──────────────────────────────────────────────────────────────────────────

/**
 * Web parity (`PlaceDecision.tsx`): the commerce handoff the user ASKED for — the action the
 * canonical list ranks first (`commerce.primary`) — leads the card (owner decision 2026-09-17:
 * commerce / affiliate CTA before Maps); then the map button, then ordering, and anything else is
 * a secondary button.
 */
data class GroupedActions(
    val lead: PlaceCardAction?,
    val maps: PlaceCardAction?,
    /** UAT4 P1-b: order / delivery / booking / reservation / ticket / purchase — rendered BEFORE Maps. */
    val books: List<PlaceCardAction>,
    val others: List<PlaceCardAction>,
    /** iOS 62549dd: every usable action in the SERVER's order — the card draws one wrapping row of these. */
    val ordered: List<PlaceCardAction> = emptyList(),
)

/** Web `BOOK_KINDS` (PlaceDecision.tsx): the actions that DO the thing. */
internal val BOOK_KINDS = setOf("order", "delivery", "booking", "reservation", "ticket", "purchase")

/**
 * iOS `PlaceActionStyle.icon`: a symbol per KIND the server stated (it derives the kind from what the search returned: a phone → call,
 * a site → website, a booking page → booking …); an unknown kind gets the globe a website has. Nothing is keyed to a place.
 */
internal fun placeActionIcon(kind: String): androidx.compose.ui.graphics.vector.ImageVector = when (kind) {
    "maps" -> Icons.Filled.Place
    "directions" -> Icons.Filled.Directions
    "call" -> Icons.Filled.Call
    "review" -> Icons.Filled.StarBorder
    "order", "delivery" -> Icons.Filled.ShoppingBag
    "booking", "reservation" -> Icons.Filled.CalendarMonth
    "ticket" -> Icons.Filled.ConfirmationNumber
    "purchase" -> Icons.Filled.ShoppingCart
    "social" -> Icons.Filled.People
    else -> Icons.Filled.Language
}

/**
 * iOS `PlaceActionStyle.isLead`: when the card's FIRST action finishes a plan (order, book, buy, tickets) it is the filled button.
 * A keyword search on a delivery/booking platform («Tìm trên GrabFood» for a venue that is not on it) is not a booking of THIS place:
 * never the filled button (iOS 79b5485, owner UAT 05/12). Only a direct link may lead.
 */
internal fun isLeadAction(first: PlaceCardAction?): Boolean =
    first != null && first.urlKind != "search" && (first.kind in BOOK_KINDS || first.commerce?.primary == true)

/**
 * What the card's button area draws, from the server's ordered actions (iOS `PlaceCardBlock`, 79b5485 / 6d63cf0): the filled lead; else the
 * hotel's own booking page from the price check; further booking actions as outline buttons; ONE compact row Maps · Web · Call (· Save,
 * drawn by the card); then the review buttons — only a review the server vouches belongs to THIS place (`attributed`), or the place's own
 * social page (a direct link). A review action that is a keyword search on a platform returned other people's clips: not drawn.
 */
data class CardActionLayout(
    val lead: PlaceCardAction?,
    val stayBookUrl: String?,
    val stayBookPlatform: String?,
    val moreBooks: List<PlaceCardAction>,
    val maps: PlaceCardAction?,
    val website: PlaceCardAction?,
    val call: PlaceCardAction?,
    val reviews: List<PlaceCardAction>,
)

internal fun cardActionLayout(ordered: List<PlaceCardAction>, stayOffer: StayOffer?): CardActionLayout {
    val lead = ordered.firstOrNull()?.takeIf { isLeadAction(it) }
    val stayUrl = if (lead == null) stayOffer?.url?.takeIf { isOpenableLink(it) } else null
    return CardActionLayout(
        lead = lead,
        stayBookUrl = stayUrl,
        stayBookPlatform = if (stayUrl != null) stayOffer?.platform else null,
        moreBooks = ordered.filter { it.kind in BOOK_KINDS && it !== lead },
        maps = ordered.firstOrNull { it.kind == "maps" || it.kind == "directions" },
        website = ordered.firstOrNull { it !== lead && it.kind !in UTILITY_SKIP_KINDS && it.kind !in BOOK_KINDS },
        call = ordered.firstOrNull { it.kind == "call" },
        reviews = ordered.filter { (it.kind == "review" && it.attributed == true) || (it.kind == "social" && it.urlKind != "search") },
    )
}

private val UTILITY_SKIP_KINDS = setOf("maps", "directions", "call", "review", "social")

/**
 * An action with no URL is not a button — it is a lie, and the live projection drops it for the
 * same reason. Grouping is by `kind`, exactly as `PlaceDecision.tsx` groups.
 */
internal fun groupActions(actions: List<PlaceCardAction>): GroupedActions {
    val usable = actions.filter { it.url.isNotBlank() }
    val lead = usable.firstOrNull { it.commerce?.primary == true }
    val maps = usable.firstOrNull { it !== lead && (it.kind == "maps" || it.kind == "directions") }
    val books = usable.filter { it !== lead && it !== maps && it.kind in BOOK_KINDS }
    val others = usable.filter { it !== lead && it !== maps && it !in books }
    return GroupedActions(lead, maps, books, others, ordered = usable)
}

/** Web `actionLabel.ts` HOST_BRAND: the platform a URL's host names, when the action did not say. */
private val HOST_BRAND: List<Pair<Regex, String>> = listOf(
    Regex("""(^|\.)youtube\.com$|(^|\.)youtu\.be$""") to "YouTube",
    Regex("""(^|\.)tiktok\.com$""") to "TikTok",
    Regex("""(^|\.)google\.""") to "Google",
    Regex("""(^|\.)shopee\.""") to "Shopee",
    Regex("""(^|\.)lazada\.""") to "Lazada",
    Regex("""(^|\.)tiki\.vn$""") to "Tiki",
    Regex("""(^|\.)shopeefood\.""") to "ShopeeFood",
    Regex("""(^|\.)grab\.com$""") to "GrabFood",
    Regex("""(^|\.)be\.com\.vn$""") to "BeFood",
    Regex("""(^|\.)booking\.com$""") to "Booking.com",
    Regex("""(^|\.)agoda\.""") to "Agoda",
    Regex("""(^|\.)facebook\.com$""") to "Facebook",
    Regex("""(^|\.)vexere\.""") to "Vexere",
)

/**
 * Web `platformOf`: the action's own `platform`, else the brand its host names, else the host's
 * first label capitalised. `tel:` and anything unparseable name nothing.
 */
internal fun platformOf(action: PlaceCardAction): String? {
    action.platform?.takeIf { it.isNotBlank() }?.let { return it }
    val host = runCatching { URI(action.url).host }.getOrNull()?.removePrefix("www.") ?: return null
    for ((re, brand) in HOST_BRAND) if (re.containsMatchIn(host)) return brand
    val first = host.substringBefore('.')
    return first.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercaseChar() }
}

/**
 * The resource and argument a label resolves to — kept as data so the mapping is testable
 * without a Compose host. A PORT of web `resolveActionLabel`, keyed on `kind`, `urlKind` and
 * `attributed` exactly as web is (the wire's `labelKey` is not what web shows):
 *
 *   - `review`: attributed content is "Review trên {platform}", anything else is a search —
 *     "Tìm review trên {platform}" — and without a platform the generic wording;
 *   - a `search` URL says so: rooms/tickets/orders/products are "Tìm … trên {platform}";
 *   - a direct URL keeps the plain verb for its kind; an unknown kind reads as a website.
 */
internal fun actionLabelSpec(action: PlaceCardAction): Pair<Int, String?> {
    val platform = platformOf(action)
    fun withPlatform(key: Int, fallback: Int): Pair<Int, String?> =
        if (platform != null) key to platform else fallback to null

    if (action.kind == "review") {
        return if (action.attributed == true) {
            withPlatform(R.string.place_action_review_on, R.string.place_action_review)
        } else {
            withPlatform(R.string.place_action_review_search_on, R.string.place_action_review_search_generic)
        }
    }
    if (action.urlKind == "search") {
        return when (action.kind) {
            "booking", "reservation" -> withPlatform(R.string.place_action_booking_search_on, R.string.place_action_search_generic)
            "ticket" -> withPlatform(R.string.place_action_ticket_search_on, R.string.place_action_search_generic)
            else -> withPlatform(R.string.place_action_search_on, R.string.place_action_search_generic)
        }
    }
    val res = when (action.kind) {
        "maps" -> R.string.place_action_maps
        "directions" -> R.string.place_action_directions
        "website" -> R.string.place_action_website
        "call" -> R.string.place_action_call
        "order" -> R.string.place_action_order
        "delivery" -> R.string.place_action_delivery
        "booking" -> R.string.place_action_booking
        "reservation" -> R.string.place_action_reservation
        "ticket" -> R.string.place_action_ticket
        "purchase" -> R.string.place_action_purchase
        "social" -> R.string.place_action_social
        else -> R.string.place_action_website
    }
    return res to null
}

/** A number the way web prints it: `4.5` stays `4.5`, `4.0` prints as `4` (shared with the shopping card). */
internal fun numberText(n: Double): String =
    if (n == Math.floor(n) && !n.isInfinite()) n.toLong().toString() else n.toString()

@Composable
internal fun actionLabel(action: PlaceCardAction): String {
    if (action.commerce != null) {
        // A commerce handoff arrives with a SERVER-resolved key (`v3.action.purchaseLoginOn` +
        // platform) and renders "Mua trên TikTok Shop · cần đăng nhập" from the same decision
        // web renders — never re-derived here. See CommerceActionLabel.kt.
        val label = placeActionLabel(action.labelKey, action.urlKind, action.platform)
        return if (label.platform != null) stringResource(label.resId, label.platform) else stringResource(label.resId)
    }
    val (res, arg) = actionLabelSpec(action)
    return if (arg != null) stringResource(res, arg) else stringResource(res)
}

/** A URL's identity for de-duplication: the same page with a different query is the same page. */
internal fun urlKey(url: String): String = url.substringBefore('?')

/**
 * Web parity (`ChatInterface.tsx`): a model-written `[CTA_BUTTONS]` entry that points at a page a
 * card already offers is a duplicate button, and is dropped. Pure render-time filtering — the
 * message keeps every button it was given.
 */
internal fun ctaButtonsOutsideCards(
    buttons: List<CtaButton>,
    places: List<PlaceCardView>,
    mapsSearchUrl: String?,
): List<CtaButton> {
    if (places.isEmpty() && mapsSearchUrl == null) return buttons
    val cardUrls = buildSet {
        places.forEach { p -> p.actions.forEach { add(urlKey(it.url)) } }
        mapsSearchUrl?.let { add(urlKey(it)) }
    }
    return buttons.filterNot { it.url.isNotBlank() && urlKey(it.url) in cardUrls }
}

// ── The facts one card shows (pure — what the composable draws, and nothing else) ───────────

/** A chip on the card: an amenity the provider stated (worded by the client) or a raw provider category. */
sealed class PlaceChip {
    data class Amenity(val flag: String) : PlaceChip()
    data class Category(val name: String) : PlaceChip()
}

/**
 * Everything a card renders, as data. The composable maps each field to exactly one row, so a
 * test that reads this knows what the user sees; a field that is null draws nothing.
 *
 * The mapping is web `PlaceCard`'s, row for row: rating with its count; a hotel class only when
 * there is no guest rating; address; hours and/or the open state; price band and/or distance;
 * amenity chips then at most two category chips; the trade-off; the grouped actions.
 */
data class PlaceCardFacts(
    val name: String,
    /** The vertical, carried only for the recommendation_click event. */
    val domain: String,
    /** 1-based position in the SERVER's list, or null when the set was not ranked. */
    val rankLabel: Int?,
    val lead: Boolean,
    val popular: Boolean,
    val image: String?,
    val rating: Double?,
    /** Shown only next to a rating, as on web. */
    val ratingCount: Int?,
    /** Shown only when there is no rating, as on web. */
    val stars: Double?,
    /** TappyAI's own aggregate — a second, labelled rating (web `tappy-rating`). */
    val tappyRating: LiveTappyRating?,
    val address: String?,
    /** The number as information, beside the dialler (web `place-phone`). */
    val phone: String?,
    val openingHours: String?,
    val openNow: Boolean?,
    val priceBand: String?,
    val distanceKm: Double?,
    /** The provider's own band, a plain fact (web `price-range-text`). */
    val priceRangeText: String?,
    /** A snippet price, always hedged as a reference (web `referencePrice`). */
    val priceSignal: String?,
    /** A hotel's realtime reference price with platform and check time (web `stayOfferLine`). */
    val stayOffer: StayOffer? = null,
    val chips: List<PlaceChip>,
    /** The ranker's positive case, joined like web: "Vì sao: a · b". */
    val reasons: List<String>,
    val tradeOff: String?,
    val actions: GroupedActions,
)

internal fun placeCardFacts(place: PlaceCardView, position: Int, ranked: Boolean, copy: PlaceCardCopy = PlaceCardCopy.PASSTHROUGH): PlaceCardFacts {
    val lead = ranked && position == 0
    val amenities = place.flags.filter { it == "wifi" || it == "outdoorSeating" || it == "vegetarian" }
    return PlaceCardFacts(
        name = place.name,
        domain = place.domain,
        rankLabel = if (ranked) position + 1 else null,
        lead = lead,
        popular = lead && (place.ratingCount ?: 0) >= POPULAR_MIN_RATINGS,
        image = place.image?.takeIf { it.isNotBlank() },
        rating = place.rating,
        ratingCount = if (place.rating != null) place.ratingCount else null,
        stars = if (place.rating == null) place.stars else null,
        tappyRating = place.tappyRating,
        address = place.address?.takeIf { it.isNotBlank() },
        phone = place.phone?.takeIf { it.isNotBlank() },
        openingHours = place.openingHours?.takeIf { it.isNotBlank() },
        openNow = place.openNow,
        priceBand = priceBand(place.priceLevel),
        distanceKm = place.distanceKm,
        // F-050: the provider band as a reader understands it ("dưới 100.000 ₫", never "1-100.000 ₫").
        priceRangeText = copy.formatPriceBand(place.priceRangeText),
        priceSignal = place.priceSignal?.takeIf { it.isNotBlank() },
        stayOffer = place.stayOffer,
        chips = amenities.map { PlaceChip.Amenity(it) } +
            place.categories.filter { it.isNotBlank() }.take(CATEGORY_CHIPS).map { PlaceChip.Category(it) },
        // F-050: the ranker's reason said in the reader's language, from its params (web reasonText).
        // iOS 9391ad6: the card's own line («4.3 · 255 đánh giá») already says rating and review count, so those reasons are not repeated.
        reasons = copy.reasonList(place.reasons, hasRatingLine = place.rating != null),
        tradeOff = place.tradeOff?.let { copy.reasonText(it.attribute, it.evidence, it.params) }?.takeIf { it.isNotBlank() },
        actions = groupActions(place.actions),
    )
}

// ── The section ─────────────────────────────────────────────────────────────────────────────

/**
 * The turn's place decision: filter chips, the merchant pager, its position dots, the map CTA.
 *
 * Empty in, nothing out: a turn that carried no places renders no frame at all rather than an
 * empty section. [ranked] is the server's `ranked` flag — false means the order is the
 * provider's and no position means anything, so no "#N" is printed. [mapsSearchUrl] is the
 * server-built "see everything on the map" destination; the durable payload does not carry one.
 */
/**
 * Callbacks a place / product card reports through. [onRendered]/[onHandoff] are the commerce
 * handoff (CCP event 6); [onCardTap] is the GA4 `recommendation_click` — the vertical only, fired
 * when the user taps a recommended card's action. Absent in previews and tests.
 */
data class CommerceActionCallbacks(
    val onRendered: (LiveCommerceFacts) -> Unit = {},
    val onHandoff: (LiveCommerceFacts, Boolean) -> Unit = { _, _ -> },
    val onCardTap: (String) -> Unit = {},
    /** GA4 `shopping_search_click` — the marketplace platform enum only (see sellerPlatform). */
    val onSearchLinkTap: (String) -> Unit = {},
)

@Composable
fun PlaceDecisionSection(
    places: List<PlaceCardView>,
    ranked: Boolean,
    mapsSearchUrl: String?,
    modifier: Modifier = Modifier,
    commerce: CommerceActionCallbacks = CommerceActionCallbacks(),
    /** Item 2: cards above the fold (server `shown`); null renders every card. */
    shown: Int? = null,
    /** The card's «Lưu» (iOS 6d63cf0): saves the place to favorites; null draws no Save button (the streaming preview). */
    onSavePlace: (suspend (placeId: String, name: String, address: String, type: String) -> Boolean)? = null,
    /** The model's `profiles` points, matched to the cards by subject name (iOS `AnswerBlockAssembly.entries`). */
    profiles: List<com.tappyai.app.chat.data.ProfileItem> = emptyList(),
) {
    if (places.isEmpty()) return
    val context = LocalContext.current
    var expanded by rememberSaveable(places) { mutableStateOf(false) }
    // iOS `PlaceBlockList` / the mockup: the cards stacked in the server's order (no carousel, no filter chips), the fold the server chose
    // («Xem thêm N chỗ»), then the Maps link. A profile the model wrote for a place becomes the lines of that card's «ĐẶC TRƯNG NỔI BẬT» box.
    val entries = remember(places, profiles) { AnswerBlockAssembly.entries(places, profiles) }
    val foldable = shown != null && shown > 0 && entries.size > shown
    val visible = if (foldable && !expanded) entries.take(shown!!) else entries
    val hiddenCount = entries.size - visible.size
    // F-050: reason and price-band copy in the app language (web reasonText / formatPriceBandText).
    val copy = rememberPlaceCardCopy()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
    ) {
        val keys = remember(visible) { pageKeys(visible.map { "${it.place.rank}:${it.place.name}" }) }
        visible.forEachIndexed { i, entry ->
            androidx.compose.runtime.key(keys[i]) {
                PlaceCardBlock(
                    facts = placeCardFacts(entry.place, position = places.indexOf(entry.place), ranked = ranked, copy = copy),
                    points = entry.points,
                    sources = entry.sources,
                    commerce = commerce,
                    onSave = onSavePlace,
                )
            }
        }

        if (foldable) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.fillMaxWidth().testTag("place-show-more"),
            ) {
                Text(
                    if (expanded) stringResource(R.string.place_show_less)
                    else stringResource(R.string.place_show_more, hiddenCount),
                )
            }
        }

        if (!mapsSearchUrl.isNullOrBlank()) {
            ExploreMapFooter(onClick = { openUrl(context, mapsSearchUrl) })
        }
    }
}

@Composable
private fun ExploreMapFooter(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TappyShapes.card)
            .border(1.dp, colors.outlineVariant, TappyShapes.card)
            .clickable(onClick = onClick)
            .padding(horizontal = TappySpacing.md, vertical = TappySpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Map, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.place_explore_map),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
            Text(
                text = stringResource(R.string.place_explore_map_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

/**
 * One distinct key per pager page, in order: a repeat of the same "rank:name" (two branches of one chain with the default rank) gets "#2",
 * "#3"... The first keeps its plain key, so removing a page above does not hand its state to the next one.
 */
internal fun pageKeys(base: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return base.map { key ->
        val n = (seen[key] ?: 0) + 1
        seen[key] = n
        if (n == 1) key else "$key#$n"
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    // A URL the server built. A device with nothing able to open it is not worth a crash on a
    // card the user can still read. Only http(s): the CTA buttons check the scheme too (review 02/11).
    if (!isOpenableLink(url)) return
    // iOS parity (07/12): a clip opens in the installed TikTok / YouTube app, the web page when there is none (or it refuses the address).
    val app = appDeepLink(url)
    if (app != null && runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app))) }.isSuccess) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

internal fun openPlaceUrl(context: android.content.Context, url: String) = openUrl(context, url)

/**
 * Opens the destination the server built and, for a commerce handoff, reports it.
 *
 * 🚨 THE URL IS OPENED VERBATIM. No rewrite, no fallback to a homepage, no other merchant: the
 * action's URL is the one the Commerce Capability Platform validated, and a device with nothing
 * able to open it reports a failed handoff rather than crashing a card the user can still read.
 */
internal fun openPlaceAction(context: android.content.Context, action: PlaceCardAction, callbacks: CommerceActionCallbacks) {
    // A review clip (no commerce handoff) opens in the installed TikTok / YouTube app (iOS parity 07/12); a commerce URL stays verbatim.
    val app = if (action.commerce == null && isOpenableLink(action.url)) appDeepLink(action.url) else null
    val opened = isOpenableLink(action.url) && ((app != null && runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app)))
    }.isSuccess) || runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(action.url)))
    }.isSuccess)
    action.commerce?.let { callbacks.onHandoff(it, opened) }
}

