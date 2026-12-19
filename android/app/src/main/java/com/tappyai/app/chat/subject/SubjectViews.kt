package com.tappyai.app.chat.subject

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tappyai.app.R
import com.tappyai.app.chat.data.PresentationBlock
import com.tappyai.core.designsystem.component.TappyImage

/** A picture that fails to load is a quiet tile, never an error. */
@Composable
internal fun SubjectPicture(url: String, modifier: Modifier, onFailed: () -> Unit = {}) {
    // The whole picture on a white tile, like the web (`object-contain`) and iOS 2c70828: a product shot on a white ground was cropped to its
    // dark middle by a fill, so a real picture looked like a black square (owner UAT 06/12).
    TappyImage(
        url = url,
        contentDescription = null,
        modifier = modifier.background(androidx.compose.ui.graphics.Color.White).padding(2.dp),
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        // a picture that is still loading or failed shows a quiet tile, never an empty white square (owner UAT 07/12)
        placeholder = { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) },
        onError = {
            LaunchedEffect(url) { onFailed() }
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
        },
    )
}

/**
 * The subject cards the model declared (web `PresentationBlocks.tsx`, iOS `ProfileCardsView`): three or more subjects with one point each as a
 * two-column table, else one card per subject with a 104 dp picture (Wikipedia's, asked once for the block, else the server's, else the initial on a quiet tile).
 */
@Composable
internal fun ProfilesBlock(
    b: PresentationBlock.Profiles,
    serverImages: Map<String, String>,
    /** The server's Wikipedia entities of the reply: the one that names a subject gives its picture, summary and page (iOS `AnswerBlockAssembly.entities`). */
    entities: List<com.tappyai.app.chat.MediaBlock.Entity> = emptyList(),
    viewModel: SubjectViewModel = hiltViewModel(),
) {
    val asTable = SubjectRules.profilesAsTable(b.items)
    var wiki by remember(b) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(b) {
        if (!asTable) wiki = viewModel.wikiImages(b.items.map { it.name })
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("presentation-profiles")) {
        b.title?.takeIf { it.isNotBlank() }?.let { com.tappyai.app.chat.SectionEyebrow(it) }
        if (asTable) ProfileTable(b) else b.items.forEach { item ->
            val entity = entities.firstOrNull { com.tappyai.app.chat.AnswerBlockAssembly.sameSubject(it.name, item.name) }
            // the entity's own picture first, else Wikipedia's (asked once for the block), else the server's
            KnowledgeCard(
                name = item.name, subtitle = item.subtitle, summary = entity?.summary, points = item.points, sources = item.sources,
                picture = entity?.image ?: SubjectRules.pictureFor(item.name, wiki, serverImages), wikiHref = entity?.href, tag = "presentation-profile",
            )
        }
    }
}

@Composable
private fun ProfileTable(b: PresentationBlock.Profiles) {
    val border = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).then(Modifier.background(MaterialTheme.colorScheme.surface)).testTag("presentation-profile-table")) {
        b.items.forEachIndexed { i, item ->
            if (i > 0) HorizontalDivider(color = border)
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(110.dp))
                item.points.firstOrNull()?.let { p ->
                    Text((p.lead?.let { "$it: " } ?: "") + p.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * The knowledge card (iOS `EntityKnowledgeBlock`): one look for a subject the model profiled AND for the server's Wikipedia entity. [summary] is
 * the Wikipedia text, drawn (5 lines) only when the card has neither a subtitle nor points; [wikiHref] adds the Wikipedia link at the foot.
 */
@Composable
internal fun KnowledgeCard(
    name: String,
    subtitle: String?,
    summary: String?,
    points: List<com.tappyai.app.chat.data.ProfilePoint>,
    sources: List<String>,
    picture: String?,
    wikiHref: String?,
    tag: String,
    extraFacts: List<com.tappyai.app.chat.data.ProfilePoint> = emptyList(),
) {
    val item = remember(name, subtitle, points, sources) { com.tappyai.app.chat.data.ProfileItem(name, subtitle, points + extraFacts, sources) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag(tag), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        // iOS EntityKnowledgeBlock (mockup v206 knowledge card): the square picture, the name with its tick, the one-line description, the facts
        // in an inner box (a dated run as a small timeline), the sources. A part with no data is not drawn. (No «Xem hồ sơ» sheet on Android.)
        val colors = MaterialTheme.colorScheme
        val layout = remember(item) { ProfileLayout.of(item.points) }
        val facts = layout.intro + layout.chips + layout.rows
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EntityPicture(picture, item.name, 64.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(item.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                        androidx.compose.material3.Icon(
                            Icons.Filled.Verified, contentDescription = null, tint = com.tappyai.app.chat.BlockColors.sky, modifier = Modifier.size(16.dp),
                        )
                    }
                    val sub = item.subtitle?.takeIf { it.isNotBlank() }
                    if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    else if (!summary.isNullOrBlank() && points.isEmpty()) {
                        Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (facts.isNotEmpty() || layout.timeline != null) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surfaceVariant.copy(alpha = 0.5f)).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    facts.forEach { FactRow(it) }
                    layout.timeline?.forEach { step ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(step.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = com.tappyai.app.chat.BlockColors.sky, modifier = Modifier.width(64.dp))
                            Text(step.text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            if (item.sources.isNotEmpty()) {
                Text(
                    stringResource(R.string.pres_profile_sources) + ": " + item.sources.joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            if (wikiHref != null) {
                Text(
                    stringResource(R.string.media_wikipedia),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier = Modifier.clickable { runCatching { uri.openUri(wikiHref) } }.padding(vertical = 4.dp),
                )
            }
        }
    }
}

/** A fact: «Nhãn» in a 92 dp muted column and its value beside it; a point with no label is one full-width line. */
@Composable
private fun FactRow(point: com.tappyai.app.chat.data.ProfilePoint) {
    val lead = point.lead?.takeIf { it.isNotBlank() }
    if (lead != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(lead, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(92.dp))
            Text(point.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
    } else {
        Text(point.text, style = MaterialTheme.typography.bodySmall)
    }
}

/** A subject's picture whole on a white tile (like the web's object-contain), or its initial on a blue gradient: never an invented picture. */
@Composable
private fun EntityPicture(url: String?, name: String, size: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape(14.dp)
    // a picture that cannot load: the initial, not a grey block that stays forever (iOS EntityPicture)
    var failed by remember(url) { mutableStateOf(false) }
    if (url != null && !failed) {
        Box(Modifier.size(size).clip(shape)) { SubjectPicture(url, Modifier.fillMaxSize(), onFailed = { failed = true }) }
    } else {
        Box(
            Modifier.size(size).clip(shape).background(
                Brush.linearGradient(listOf(Color(0xFF3B82F6), com.tappyai.app.chat.BlockColors.sky)),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Text(name.trim().take(1).uppercase(), fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

/**
 * Two or three pictures of what the answer is about (web gallery, iOS `GalleryBlockView`). A shot is drawn only when the server found its picture;
 * a gallery with none draws nothing, and the card never carries an address of its own.
 */
@Composable
internal fun GalleryBlock(b: PresentationBlock.Gallery, pictures: Map<String, String>) {
    val shots = remember(b, pictures) { SubjectRules.shots(b.items, pictures) }
    val layout = SubjectRules.galleryLayout(shots.size)
    if (layout == SubjectRules.GalleryLayout.None) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("presentation-gallery")) {
        b.title?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        // iOS 3ce8bf7 + 4a70506 (mockup v206): one picture fills the width; several are a swipeable row of tiles (168 x 112) whose next tile
        // peeks in from the right, so nothing overflows and the peek tells the reader to swipe.
        if (shots.size == 1) {
            Shot(shots[0], Modifier.fillMaxWidth(), 150.dp)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                shots.forEach { Shot(it, Modifier.width(168.dp), 112.dp) }
            }
        }
    }
}

/** A gallery tile: the picture with a dark gradient at the foot and the caption written on it, a hairline around (mockup v206). */
@Composable
private fun Shot(shot: Pair<String, String>, modifier: Modifier, height: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.height(height).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)) {
        SubjectPicture(shot.second, Modifier.fillMaxSize())
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f)),
            ),
        )
        Text(
            shot.first,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}
