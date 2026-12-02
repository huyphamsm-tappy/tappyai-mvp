package com.tappyai.app.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tappyai.app.R
import com.tappyai.app.chat.subject.EntityFact
import com.tappyai.app.chat.subject.SubjectViewModel
import com.tappyai.core.designsystem.component.TappyImage

/**
 * The server's `[TAPPY_MEDIA]` block as native cards (web `MediaBlocks.tsx`, iOS `MediaBlocksView`): a strip of news pictures, one to three Wikipedia
 * subject cards (with their quick facts from Wikidata when the server has them), the option cards of a recommendation, or a topic banner. Every
 * address in [blocks] already passed the host allow-lists in [MediaBlocks]: pictures load only from those hosts, and a tap opens only an article page
 * of the listed outlets / Wikipedia, or the safe https link the server attached to an option.
 */
@Composable
internal fun MediaBlocksView(blocks: List<MediaBlock>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().testTag("chat-media-blocks"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MediaBlock.News -> NewsStrip(block.items)
                is MediaBlock.Entities -> block.entities.forEach { EntityCard(it) }
                is MediaBlock.Options -> OptionsGrid(block)
                is MediaBlock.Topic -> TopicBanner(MediaBlocks.topicImageUrl(block.key, block.variant))
            }
        }
    }
}

private val cardShape = RoundedCornerShape(12.dp)

@Composable
private fun Picture(url: String?, height: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    TappyImage(
        url = url,
        contentDescription = null,
        modifier = modifier.fillMaxWidth().height(height).background(MaterialTheme.colorScheme.surfaceVariant),
        onError = {},
    )
}

/** The fixed picture of a live-information topic (1536 x 512 on the web, so 3:1). A picture that does not load takes no room. */
@Composable
private fun TopicBanner(url: String?) {
    if (url == null) return
    TappyImage(
        url = url,
        contentDescription = null,
        modifier = Modifier.fillMaxWidth().aspectRatio(3f).clip(cardShape).testTag("media-topic-banner"),
        onError = {},
    )
}

@Composable
private fun NewsStrip(items: List<MediaBlock.NewsItem>) {
    val uri = LocalUriHandler.current
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            Column(
                Modifier.width(200.dp).clip(cardShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .clickable { runCatching { uri.openUri(item.href) } },
            ) {
                Picture(item.src, 112.dp)
                Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text(item.title, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The subject card: picture, name, summary, the quick facts (only the ones Wikidata has), and the Wikipedia link. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntityCard(entity: MediaBlock.Entity, viewModel: SubjectViewModel = hiltViewModel()) {
    val uri = LocalUriHandler.current
    var facts by remember(entity.href) { mutableStateOf<List<EntityFact>>(emptyList()) }
    val ui = if (java.util.Locale.getDefault().language == "en") "en" else "vi"
    LaunchedEffect(entity.href, ui) { facts = viewModel.facts(entity.href, ui) }
    Column(Modifier.fillMaxWidth().clip(cardShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).testTag("media-entity")) {
        if (entity.image != null) Picture(entity.image, 160.dp)
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(entity.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(entity.summary, style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis)
            if (facts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testTag("entity-facts")) {
                    Text(stringResource(R.string.media_quick_facts), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        facts.forEach { f ->
                            Text(
                                "${f.label}: ${f.value}",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.media_wikipedia),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { runCatching { uri.openUri(entity.href) } }.padding(vertical = 4.dp),
            )
        }
    }
}

/**
 * The option cards of a recommendation (web `OptionCards`): badge, name, the one figure shown large, verdict, highlights, extras, caveat and the link the
 * server attached. No picture (there is no owned picture for such an item). Two columns when there is room, one on a narrow screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionsGrid(block: MediaBlock.Options) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("media-options")) {
        block.title?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
            block.options.forEach { OptionCard(it, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun OptionCard(o: MediaBlock.Option, modifier: Modifier) {
    val uri = LocalUriHandler.current
    Column(
        modifier.widthIn(min = 150.dp).clip(cardShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        o.badge?.let {
            Text(
                it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(o.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        o.figure?.let {
            Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            o.figureNote?.let { n -> Text(n, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        o.verdict?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        o.highlights.forEach { Text("✓ $it", style = MaterialTheme.typography.bodySmall) }
        o.extras.forEach { Text("+ $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        o.caveat?.let { Text(it, style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        o.href?.let { href ->
            Text(
                o.linkLabel ?: runCatching { java.net.URI(href).host }.getOrNull() ?: href,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { runCatching { uri.openUri(href) } }.padding(vertical = 4.dp),
            )
        }
    }
}
