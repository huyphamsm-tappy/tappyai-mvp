package com.tappyai.app.chat

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tappyai.app.R
import com.tappyai.app.chat.data.OneBrainFrames
import java.net.URI

/** A source of the answer: the link text the model wrote and the page's host (web `AnswerSource`). */
internal data class AnswerSource(val label: String, val href: String, val host: String)

private val MARKDOWN_LINK = Regex("""\[([^\]\n]{1,80})\]\((https://[^)\s]{1,500})\)""")

/**
 * The pages the answer links to, in order, one per PAGE (markdown links with a safe https URL; the same page twice counts once) - the web's
 * `answerSources` (ArticleAnswer.tsx). Data already in the answer, nothing new fetched; another AI product's page is never a source
 * ([AiSourcePolicy], the second line after the server's filter). Works the same for a Free "light lookup" answer, which carries its sources
 * as links in the text.
 */
internal fun answerSources(text: String, max: Int = 12): List<AnswerSource> {
    val out = mutableListOf<AnswerSource>()
    val seen = mutableSetOf<String>()
    for (m in MARKDOWN_LINK.findAll(text)) {
        val href = m.groupValues[2]
        if (!OneBrainFrames.isSafeHttpsUrl(href) || AiSourcePolicy.isAiProductSource(href)) continue
        val uri = runCatching { URI(href) }.getOrNull() ?: continue
        val host = uri.host?.removePrefix("www.").orEmpty()
        if (host.isEmpty()) continue
        val page = host + uri.rawPath.orEmpty().trimEnd('/') + (uri.rawQuery?.let { "?$it" } ?: "")
        if (!seen.add(page)) continue
        out += AnswerSource(label = m.groupValues[1].replace(Regex("[*_`]"), "").trim().ifEmpty { host }, href = href, host = host)
        if (out.size >= max) break
    }
    return out
}

/** "Sources · N" under a finished answer: collapsed to one line, a tap opens the list of links (web `SourcesFooter`, iOS "Nguồn · N"). */
@Composable
internal fun SourcesFooter(text: String, modifier: Modifier = Modifier) {
    val sources = androidx.compose.runtime.remember(text) { answerSources(text) }
    if (sources.isEmpty()) return
    var open by rememberSaveable(text) { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    Column(modifier = modifier.testTag("sources-footer"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .clickable { open = !open }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("sources-toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_sources_button, sources.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(0.dp),
            )
        }
        if (open) {
            sources.forEach { s ->
                Column(modifier = Modifier.clickable { runCatching { uri.openUri(s.href) } }.padding(vertical = 2.dp)) {
                    Text(s.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text(s.host, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
