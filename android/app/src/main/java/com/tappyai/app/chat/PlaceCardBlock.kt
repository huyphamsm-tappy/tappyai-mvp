package com.tappyai.app.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Place
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.app.chat.data.ProfilePoint
import com.tappyai.core.designsystem.component.TappyImage
import com.tappyai.core.designsystem.theme.TappySpacing

/** The look of the shared answer blocks (mockup v206 / iOS `BlockTheme`): gold call to action, sky accents, green for "open". */
internal object BlockColors {
    val gold = Color(0xFFF5B82E)
    val onGold = Color(0xFF1A1300)
    val sky = Color(0xFF38BDF8)
    val green = Color(0xFF10B981)
}

private val CARD_SHAPE = RoundedCornerShape(20.dp)
private val INNER_SHAPE = RoundedCornerShape(14.dp)
internal val BUTTON_SHAPE = RoundedCornerShape(12.dp)
private val COVER_HEIGHT = 156.dp

/**
 * The one card for a restaurant, a stay, a shop, any place the server returns — mockup v206 `renderPlaceCard`, iOS `PlaceCardBlock`.
 *
 * Cover picture with the category badge, the rating and the name on it; the status line; the «ĐẶC TRƯNG NỔI BẬT» box with the points that belong
 * to this place; the gold call to action; Maps / Web / Call / Save; the review buttons. Every part is drawn only from what the server sent:
 * no picture → a compact header, no points → no box, no booking action → no gold button, no phone → no Call button.
 */
@Composable
internal fun PlaceCardBlock(
    facts: PlaceCardFacts,
    points: List<ProfilePoint>,
    sources: List<String>,
    commerce: CommerceActionCallbacks = CommerceActionCallbacks(),
    onSave: (suspend (placeId: String, name: String, address: String, type: String) -> Boolean)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val vi = LocalConfiguration.current.locales[0].language == "vi"
    val grouped = facts.actions
    // CCP event 6: every commerce action on a drawn card is reported once.
    LaunchedEffect(grouped) {
        grouped.lead?.commerce?.let(commerce.onRendered)
        (grouped.books + grouped.others).forEach { a -> a.commerce?.let(commerce.onRendered) }
    }
    val badge = facts.chips.filterIsInstance<PlaceChip.Category>().firstOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() }
    val ratingPill = placeRatingPill(facts.rating, facts.ratingCount, vi)
    val hasStatus = facts.openingHours != null || facts.openNow != null
    val shown = remember(points, hasStatus, ratingPill) { AnswerBlockAssembly.shownPoints(points, hasStatus, ratingPill != null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CARD_SHAPE)
            .background(colors.surface)
            .border(1.dp, colors.outlineVariant, CARD_SHAPE)
            .semantics(mergeDescendants = false) {}
            .testTag("place-card-block"),
    ) {
        CardHeader(facts, badge, ratingPill)
        Column(
            modifier = Modifier.padding(TappySpacing.md),
            verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
        ) {
            if (hasStatus) StatusRow(facts.openNow, facts.openingHours)
            facts.stayOffer?.let { offer ->
                stayOfferLine(
                    offer, vi,
                    stringResource(R.string.place_stay_price_night),
                    stringResource(R.string.place_stay_price_total),
                    stringResource(R.string.place_stay_guests),
                )?.let { line ->
                    Text(text = line, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = colors.onSurface, modifier = Modifier.testTag("place-stay-offer"))
                }
            }
            facts.priceRangeText?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            if (shown.isNotEmpty()) Highlights(shown, sources)
            CardActions(facts, commerce, onSave)
        }
    }
}

@Composable
private fun CardHeader(facts: PlaceCardFacts, badge: String?, ratingPill: String?) {
    val colors = MaterialTheme.colorScheme
    if (facts.image != null) {
        // The cover is a box of fixed height that takes exactly the card's width; the picture fills it (cropped): a wide photo can never
        // push the card past the screen edge (iOS 6d63cf0).
        Box(modifier = Modifier.fillMaxWidth().height(COVER_HEIGHT)) {
            TappyImage(url = facts.image, contentDescription = null, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))),
            )
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopStart).padding(TappySpacing.xs),
                verticalAlignment = Alignment.Top,
            ) {
                badge?.let { OverlayPill { Text(it, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1) } }
                Spacer(Modifier.weight(1f))
                ratingPill?.let { RatingPill(it) }
            }
            Column(modifier = Modifier.align(Alignment.BottomStart).padding(TappySpacing.sm), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                NameLine(facts.name, Color.White)
                facts.address?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 2) }
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(TappySpacing.md),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (badge != null || ratingPill != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    badge?.let { OverlayPill { Text(it, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1) } }
                    Spacer(Modifier.weight(1f))
                    ratingPill?.let { RatingPill(it) }
                }
            }
            NameLine(facts.name, colors.onSurface)
            facts.address?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
    }
}

@Composable
private fun NameLine(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.Filled.NorthEast, contentDescription = null, tint = color.copy(alpha = 0.8f), modifier = Modifier.size(12.dp))
    }
}

@Composable
private fun OverlayPill(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) { content() }
}

@Composable
private fun RatingPill(text: String) {
    OverlayPill {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Icons.Filled.Star, contentDescription = null, tint = BlockColors.gold, modifier = Modifier.size(11.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

/** «Đang mở · Mở cả ngày»: the server's own open flag and hours line, nothing computed here. */
@Composable
private fun StatusRow(open: Boolean?, hours: String?) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (open != null) {
            val tint = if (open) BlockColors.green else Color(0xFFEF4444)
            Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
            Text(
                stringResource(if (open) R.string.place_card_open_now else R.string.place_card_closed_now).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = tint,
            )
        }
        hours?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, modifier = Modifier.weight(1f, fill = false)) }
    }
}

/** The mockup's «ĐẶC TRƯNG NỔI BẬT» box: the points of the matching profile, with their sources. */
@Composable
private fun Highlights(points: List<ProfilePoint>, sources: List<String>) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(INNER_SHAPE)
            .background(colors.surfaceVariant.copy(alpha = 0.45f))
            .border(1.dp, colors.outlineVariant, INNER_SHAPE)
            .padding(TappySpacing.sm)
            .testTag("place-card-highlights"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(R.string.place_highlights_title),
            fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp, color = BlockColors.sky,
        )
        points.forEach { p ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.padding(top = 7.dp).size(4.dp).clip(CircleShape).background(BlockColors.sky))
                Text(
                    buildAnnotatedString {
                        if (!p.lead.isNullOrEmpty()) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onSurface)) { append(p.lead + ": ") }
                        withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append(p.text) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (sources.isNotEmpty()) {
            Text(
                stringResource(R.string.place_sources_prefix) + ": " + sources.joinToString(", "),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            )
        }
    }
}

/** The card's lead is the gold button; the hotel's own booking is gold too (iOS `goldButton` / `stayButton`). */
@Composable
internal fun GoldActionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(BUTTON_SHAPE)
            .background(BlockColors.gold)
            .clickable(onClick = onClick)
            .padding(horizontal = TappySpacing.sm, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = BlockColors.onGold, modifier = Modifier.size(15.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = BlockColors.onGold, maxLines = 2)
    }
}

@Composable
private fun OutlineActionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(BUTTON_SHAPE)
            .border(1.dp, colors.outlineVariant, BUTTON_SHAPE)
            .clickable(onClick = onClick)
            .padding(horizontal = TappySpacing.sm, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = BlockColors.sky, modifier = Modifier.size(14.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
    }
}

/** One cell of the compact Maps · Web · Call · Save row (iOS `utilityButton`): icon over a one-line label, equal widths. */
@Composable
private fun UtilityCell(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(BUTTON_SHAPE)
            .border(1.dp, colors.outlineVariant, BUTTON_SHAPE)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, contentDescription = null, tint = BlockColors.sky, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = colors.onSurface, maxLines = 1)
    }
}

/** The buttons of the card, laid out by [cardActionLayout]: gold lead / own booking, outline bookings, the utility row, the two-up reviews. */
@Composable
private fun CardActions(
    facts: PlaceCardFacts,
    commerce: CommerceActionCallbacks,
    onSave: (suspend (placeId: String, name: String, address: String, type: String) -> Boolean)?,
) {
    val context = LocalContext.current
    val layout = remember(facts.actions.ordered, facts.stayOffer) { cardActionLayout(facts.actions.ordered, facts.stayOffer) }
    val hasUtility = layout.maps != null || layout.website != null || layout.call != null || onSave != null
    val tap: (PlaceCardAction) -> Unit = { a ->
        commerce.onCardTap(facts.domain)
        if (a.kind == "maps" || a.kind == "directions") openPlaceUrl(context, a.url) else openPlaceAction(context, a, commerce)
    }
    layout.lead?.let { a -> GoldActionButton(actionLabel(a), placeActionIcon(a.kind), Modifier.testTag("place-card-cta")) { tap(a) } }
    layout.stayBookUrl?.let { url ->
        GoldActionButton(stringResource(R.string.place_stay_book, layout.stayBookPlatform.orEmpty()), Icons.Filled.Hotel, Modifier.testTag("place-card-cta")) {
            commerce.onCardTap(facts.domain)
            openPlaceUrl(context, url)
        }
    }
    layout.moreBooks.forEach { a -> OutlineActionButton(actionLabel(a), placeActionIcon(a.kind)) { tap(a) } }
    if (hasUtility) {
        var saved by androidx.compose.runtime.saveable.rememberSaveable(facts.name, facts.address) { androidx.compose.runtime.mutableStateOf(false) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs), modifier = Modifier.fillMaxWidth()) {
            layout.maps?.let { a -> UtilityCell(stringResource(R.string.place_action_maps_short), Icons.Filled.Place, Modifier.weight(1f)) { tap(a) } }
            layout.website?.let { a -> UtilityCell(stringResource(R.string.place_action_website_short), Icons.Filled.Language, Modifier.weight(1f)) { tap(a) } }
            layout.call?.let { a -> UtilityCell(stringResource(R.string.place_action_call_short), Icons.Filled.Call, Modifier.weight(1f)) { tap(a) } }
            if (onSave != null) {
                UtilityCell(
                    stringResource(if (saved) R.string.place_action_saved else R.string.place_action_save),
                    if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    Modifier.weight(1f).testTag("place-card-save"),
                ) {
                    if (!saved) {
                        saved = true
                        scope.launch {
                            val ok = runCatching { onSave("place_" + (facts.name + "|" + facts.address.orEmpty()).hashCode(), facts.name, facts.address.orEmpty(), "place") }.getOrDefault(false)
                            if (!ok) saved = false
                        }
                    }
                }
            }
        }
    }
    // the mockup's review row: two to a line (one alone takes the line)
    layout.reviews.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs), modifier = Modifier.fillMaxWidth()) {
            pair.forEach { a -> OutlineActionButton(actionLabel(a), placeActionIcon(a.kind), Modifier.weight(1f)) { tap(a) } }
        }
    }
}
