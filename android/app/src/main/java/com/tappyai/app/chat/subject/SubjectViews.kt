package com.tappyai.app.chat.subject

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
internal fun SubjectPicture(url: String, modifier: Modifier) {
    // The whole picture on a white tile, like the web (`object-contain`) and iOS 2c70828: a product shot on a white ground was cropped to its
    // dark middle by a fill, so a real picture looked like a black square (owner UAT 06/12).
    TappyImage(
        url = url,
        contentDescription = null,
        modifier = modifier.background(androidx.compose.ui.graphics.Color.White).padding(2.dp),
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        // a picture that is still loading or failed shows a quiet tile, never an empty white square (owner UAT 07/12)
        placeholder = { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) },
        onError = { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) },
    )
}

/**
 * The subject cards the model declared (web `PresentationBlocks.tsx`, iOS `ProfileCardsView`): three or more subjects with one point each as a
 * two-column table, else one card per subject with a 104 dp picture (Wikipedia's, asked once for the block, else the server's, else the initial on a quiet tile).
 */
@Composable
internal fun ProfilesBlock(b: PresentationBlock.Profiles, serverImages: Map<String, String>, viewModel: SubjectViewModel = hiltViewModel()) {
    val asTable = SubjectRules.profilesAsTable(b.items)
    var wiki by remember(b) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(b) {
        if (!asTable) wiki = viewModel.wikiImages(b.items.map { it.name })
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("presentation-profiles")) {
        b.title?.takeIf { it.isNotBlank() }?.let { com.tappyai.app.chat.SectionEyebrow(it) }
        if (asTable) ProfileTable(b) else b.items.forEach { ProfileCard(it, SubjectRules.pictureFor(it.name, wiki, serverImages)) }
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

@Composable
private fun ProfileCard(item: com.tappyai.app.chat.data.ProfileItem, picture: String?) {
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag("presentation-profile"), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (picture != null) {
                SubjectPicture(picture, Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)))
            } else {
                // no picture found anywhere: the subject's initial on a quiet tile, never an invented picture
                Box(
                    modifier = Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(item.name.trim().take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineMedium)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item.points.forEach { p ->
                    Text(
                        buildAnnotatedString {
                            if (p.lead != null) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(p.lead + " ") }
                            append(p.text)
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (item.sources.isNotEmpty()) {
                    Text(
                        stringResource(R.string.pres_profile_sources) + ": " + item.sources.joinToString(", "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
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
