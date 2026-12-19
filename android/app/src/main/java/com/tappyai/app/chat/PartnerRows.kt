package com.tappyai.app.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tappyai.app.brand.BrandLogo
import com.tappyai.app.brand.hasBrandLogo
import com.tappyai.app.chat.data.OneBrainFrames

/** One platform link the server appended under an answer. */
internal data class PartnerLink(val name: String, val url: String) {
    /** The label without the platform suffix the server appends («… — 331.049đ/đêm · Agoda» -> «… — 331.049đ/đêm»); iOS `title`. */
    val title: String
        get() {
            for (suffix in PARTNER_SUFFIXES) if (name.endsWith(suffix)) return name.dropLast(suffix.length).trim()
            return name
        }

    /** The small partner caption under the title, only when the title does not already say the partner (iOS `captionBrand`). */
    val captionBrand: String?
        get() = brandName()?.takeIf { !title.contains(it, ignoreCase = true) }

    private fun brandName(): String? = when (partnerRank(name)) {
        0 -> "Vexere"
        1 -> "Agoda"
        2 -> "Lazada"
        else -> null
    }
}

private val PARTNER_SUFFIXES = listOf(" · Agoda", " · Vexere", " · Lazada")

/**
 * The answer text without the server's two link lines, and those links in the order they draw.
 * [partners]: "🔗 Liên kết đối tác:" (Vexere, Agoda, Lazada); [more]: "📎 Tham khảo thêm:" (every other platform, shown as chips).
 */
internal data class PartnerRows(val text: String, val partners: List<PartnerLink>, val more: List<PartnerLink>) {
    val isEmpty: Boolean get() = partners.isEmpty() && more.isEmpty()
}

/**
 * Pulls the two lines the SERVER writes at the end of a reply (web `systemLinkLines`, streamEnrichment: `🔗 Liên kết đối tác: [Agoda](url) · [Vexere](url)`
 * and `📎 Tham khảo thêm: [X](url) · [Y](url)`, or their English labels) out of the text, so they draw as cells and not as prose (iOS 28/11).
 * It reads those two fixed labels only: nothing in the model's own sentences is searched or rewritten. A labelled line with no usable
 * https link stays where it is. The partner cells go Vexere, Agoda, Lazada, then any other, each group in the order the line had it.
 */
internal fun extractPartnerRows(markdown: String): PartnerRows {
    if (PARTNER_LABELS.none { markdown.contains(it) } && MORE_LABELS.none { markdown.contains(it) }) return PartnerRows(markdown, emptyList(), emptyList())
    val kept = mutableListOf<String>()
    val partners = mutableListOf<PartnerLink>()
    val more = mutableListOf<PartnerLink>()
    for (line in markdown.split("\n")) {
        val t = line.trim()
        val target = when {
            PARTNER_LABELS.any { t.startsWith(it) } -> partners
            MORE_LABELS.any { t.startsWith(it) } -> more
            else -> null
        }
        val links = if (target == null) emptyList() else linksOf(t)
        if (target != null && links.isNotEmpty()) target += links else kept += line
    }
    val text = kept.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trimEnd()
    return PartnerRows(text, partners.sortedBy { partnerRank(it.name) }, more.distinctBy { it.url })
}

private val PARTNER_LABELS = listOf("🔗 Liên kết đối tác:", "🔗 Partner links:")
private val MORE_LABELS = listOf("📎 Tham khảo thêm:", "📎 More options:")
private val LINK = Regex("""\[((?:\\.|[^\]\n])+)\]\((https://[^)\s]+)\)""")
private val ESCAPED = Regex("""\\([\\`*_{}\[\]()#+\-.!|~>])""")

private fun linksOf(line: String): List<PartnerLink> = LINK.findAll(line).mapNotNull { m ->
    val url = m.groupValues[2]
    if (!OneBrainFrames.isSafeHttpsUrl(url) || AiSourcePolicy.isAiProductSource(url)) return@mapNotNull null
    val name = m.groupValues[1].replace(ESCAPED, "$1").trim().ifEmpty { return@mapNotNull null }
    PartnerLink(name, url)
}.toList()

/** Vexere (coach), Agoda (hotel), Lazada (shop), then the rest: the order of the iOS cells. */
internal fun partnerRank(name: String): Int = when {
    name.contains("vexere", ignoreCase = true) -> 0
    name.contains("agoda", ignoreCase = true) -> 1
    name.contains("lazada", ignoreCase = true) -> 2
    else -> 3
}

private fun partnerIcon(name: String): ImageVector = when (partnerRank(name)) {
    0 -> Icons.Filled.DirectionsBus
    1 -> Icons.Filled.Hotel
    2 -> Icons.Filled.ShoppingCart
    else -> Icons.AutoMirrored.Filled.OpenInNew
}

/** The partner cells (coach / bed / cart, the brand's logo when the registry has it) and the "more" chips under an answer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PartnerRowsView(rows: PartnerRows, modifier: Modifier = Modifier) {
    if (rows.isEmpty) return
    val uri = LocalUriHandler.current
    Column(modifier = modifier.testTag("partner-rows"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.partners.forEach { link ->
            OutlinedCard(
                modifier = Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(link.url) } },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (hasBrandLogo(link.name)) BrandLogo(partnerName = link.name, size = 32.dp, decorative = true)
                    else Icon(partnerIcon(link.name), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(link.title, fontWeight = FontWeight.SemiBold)
                        link.captionBrand?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (hasBrandLogo(link.name)) Icon(partnerIcon(link.name), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (rows.more.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.more.forEach { link ->
                    AssistChip(onClick = { runCatching { uri.openUri(link.url) } }, label = { Text(link.name) })
                }
            }
        }
    }
}
