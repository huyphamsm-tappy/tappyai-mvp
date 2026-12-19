package com.tappyai.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tappyai.core.designsystem.R
import com.tappyai.core.designsystem.theme.TappyAITheme
import com.tappyai.core.designsystem.theme.TappyShapes
import com.tappyai.core.designsystem.theme.TappySpacing

/**
 * Lightweight, **dependency-free** Markdown renderer. Deliberately not a full CommonMark
 * implementation — it covers the MVP subset only:
 *   headings (#/##/###), **bold**, *italic*, `inline code`, fenced ``` code blocks,
 *   bullet lists, numbered lists, > blockquotes, --- horizontal rules, and [links](url)
 *   rendered as styled text (no click handling yet).
 * and (A4, 02/11) GFM tables, scrolling sideways when wide.
 * Explicitly out of scope: raw HTML, nested lists, task lists, LaTeX, Mermaid,
 * markdown images.
 *
 * **The public API is intentionally just `TappyMarkdown(markdown, modifier)`** so the internals
 * can later be swapped for a full Markdown library without touching a single call site. It
 * renders with the ambient `LocalContentColor` / `LocalTextStyle` (Material `Text` defaults),
 * so the *caller* (e.g. [TappyChatBubble]) owns color and base typography — this component owns
 * only the Markdown-to-UI mapping.
 */
@Composable
fun TappyMarkdown(
    markdown: String,
    modifier: Modifier = Modifier,
    /**
     * iOS ee41fe7: an answer with three or more `##` headings is drawn as sections the reader can fold, every one OPEN by itself. The chat
     * passes true for a whole reply (the view's shape must not change when streaming ends).
     */
    foldable: Boolean = false,
    /** iOS numberHeadings: level-2 headings of the whole answer, and how many sit in the runs drawn before this one (null = this text alone). */
    headingsTotal: Int? = null,
    headingsBefore: Int = 0,
) {
    // Bold is balanced per line BEFORE parsing: the inline scan below emits an unterminated `**`
    // literally, so an unmatched one (model slip, guard cut, pair split by a line break) must be
    // gone by then (owner UAT 2026-09-28; mirrors web formatMessage).
    val blocks = remember(markdown, headingsTotal, headingsBefore) {
        val parsed = parseMarkdownBlocks(MarkdownNormalize.balanceBoldPerLine(markdown))
        val total = headingsTotal ?: parsed.count { it is MdBlock.Heading && it.level == 2 }
        var k = 0
        parsed.map { b ->
            if (b is MdBlock.Heading && b.level == 2) b.copy(text = MarkdownPresentation.numberedHeading(b.text, k++, headingsBefore, total)) else b
        }
    }
    val split = remember(blocks, foldable) {
        if (foldable) MarkdownPresentation.sections(blocks) { it is MdBlock.Heading && it.level == 2 } else null
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TappySpacing.md),
    ) {
        if (split == null) {
            blocks.forEach { block -> MarkdownBlock(block) }
        } else {
            split.lead.forEach { block -> MarkdownBlock(block) }
            split.sections.forEach { section -> FoldableSection(section.heading, section.body) }
        }
    }
}

/** One foldable section: its `##` heading is the button (chevron turns), the body shows while open. Starts open. */
@Composable
private fun FoldableSection(heading: MdBlock, body: List<MdBlock>) {
    var folded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { folded = !folded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) { MarkdownBlock(heading) }
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).rotate(if (folded) -90f else 0f),
            )
        }
        if (!folded) body.forEach { block -> MarkdownBlock(block) }
    }
}

/**
 * Exactly the characters [TappyMarkdown] puts on screen for [markdown] — block by block, one line
 * each — with the same bold balancing, link labels ("Google Maps", never the URL) and " · " between
 * adjacent links. For tests that assert what a reader sees (no `**`, no raw URL, no glued links)
 * without a device; it runs the same inline scan the renderer uses.
 */
fun markdownVisibleText(markdown: String): String =
    parseMarkdownBlocks(MarkdownNormalize.balanceBoldPerLine(markdown)).joinToString("\n") { block ->
        val inline = { s: String -> buildInlineAnnotated(s, Color.Unspecified, Color.Unspecified).text }
        when (block) {
            is MdBlock.Heading -> inline(block.text)
            is MdBlock.Paragraph -> inline(block.text)
            is MdBlock.CodeBlock -> block.code
            is MdBlock.BulletList -> block.items.joinToString("\n") { "• " + inline(it) }
            is MdBlock.NumberedList -> block.items.mapIndexed { i, it -> "${block.start + i}. " + inline(it) }.joinToString("\n")
            is MdBlock.Quote -> inline(block.text)
            MdBlock.Rule -> "—"
            // one line per row, cells apart by a tab: what a reader sees as columns
            is MdBlock.Table -> (listOf(block.header) + block.rows).joinToString("\n") { row -> row.joinToString("\t") { inline(it) } }
        }
    }

// ---------------------------------------------------------------------------------------------
// Block model + parser (pure Kotlin, no Compose — trivially unit-testable and lib-swappable).
// ---------------------------------------------------------------------------------------------

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val code: String) : MdBlock
    data class BulletList(val items: List<String>) : MdBlock
    /** [start] = the model's own first number (02/11, web ArticleAnswer `<ol start>`): a list broken by a paragraph keeps counting. */
    data class NumberedList(val items: List<String>, val start: Int = 1) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock
    /** A4 (02/11, web parity: formatMessage draws GFM tables): a header row, its body rows; cells are inline markdown. */
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
}

// A GFM table: a `| a | b |` row followed by its separator `|---|:---:|`; a pipe line without that separator stays a paragraph.
private val TABLE_ROW_REGEX = Regex("""^\s*\|.*\|\s*$""")
private val TABLE_SEPARATOR_REGEX = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")

private fun isTableStart(lines: List<String>, i: Int) =
    i + 1 < lines.size && TABLE_ROW_REGEX.matches(lines[i]) && '|' in lines[i + 1] && TABLE_SEPARATOR_REGEX.matches(lines[i + 1])

private fun tableCells(line: String): List<String> = line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

private val HEADING_REGEX = Regex("^(#{1,3})\\s+(.*)$")
// "•" too: the server writes its clarify / ASK questions as "• …" lines (consult V2, 2026-09-29);
// without it they folded into one run-on paragraph on Android while web showed one per line.
private val BULLET_REGEX = Regex("^\\s*[-*•]\\s+(.*)$")
private val NUMBERED_REGEX = Regex("^\\s*\\d+\\.\\s+(.*)$")
private val RULE_REGEX = Regex("^\\s*([-*_])\\1{2,}\\s*$")
private val QUOTE_REGEX = Regex("^\\s*>\\s?(.*)$")
private val FENCE_REGEX = Regex("^\\s*```.*$")

private fun parseMarkdownBlocks(markdown: String): List<MdBlock> {
    val lines = markdown.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        when {
            line.isBlank() -> i++

            FENCE_REGEX.matches(line) -> {
                val code = StringBuilder()
                i++
                while (i < lines.size && !FENCE_REGEX.matches(lines[i])) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                if (i < lines.size) i++ // consume the closing fence
                blocks += MdBlock.CodeBlock(code.toString().trimEnd('\n'))
            }

            isTableStart(lines, i) -> {
                val header = tableCells(line)
                i += 2 // the header and its separator
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && TABLE_ROW_REGEX.matches(lines[i])) {
                    // a short row is padded, a long one cut: every row has the header's columns
                    rows += tableCells(lines[i]).let { c -> List(header.size) { k -> c.getOrElse(k) { "" } } }
                    i++
                }
                blocks += MdBlock.Table(header, rows)
            }

            // Rule is checked before bullet so "---" isn't mistaken for a "-" list item.
            RULE_REGEX.matches(line) -> {
                blocks += MdBlock.Rule
                i++
            }

            HEADING_REGEX.matches(line) -> {
                val match = HEADING_REGEX.find(line)!!
                blocks += MdBlock.Heading(match.groupValues[1].length, match.groupValues[2].trim())
                i++
            }

            QUOTE_REGEX.matches(line) -> {
                val quote = StringBuilder()
                while (i < lines.size && QUOTE_REGEX.matches(lines[i])) {
                    quote.append(QUOTE_REGEX.find(lines[i])!!.groupValues[1]).append('\n')
                    i++
                }
                blocks += MdBlock.Quote(quote.toString().trim())
            }

            BULLET_REGEX.matches(line) -> {
                val items = mutableListOf<String>()
                while (i < lines.size && BULLET_REGEX.matches(lines[i])) {
                    items += BULLET_REGEX.find(lines[i])!!.groupValues[1]
                    i++
                }
                blocks += MdBlock.BulletList(items)
            }

            NUMBERED_REGEX.matches(line) -> {
                val start = Regex("""^\s*(\d+)\.""").find(line)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..9999 } ?: 1
                val items = mutableListOf<String>()
                while (i < lines.size && NUMBERED_REGEX.matches(lines[i])) {
                    items += NUMBERED_REGEX.find(lines[i])!!.groupValues[1]
                    i++
                }
                blocks += MdBlock.NumberedList(items, start)
            }

            else -> {
                // Paragraph: fold consecutive plain lines into one, until a blank or a line that
                // starts a different block type.
                val paragraph = StringBuilder()
                while (i < lines.size && lines[i].isNotBlank() && !(paragraph.isNotEmpty() && isTableStart(lines, i)) &&
                    !FENCE_REGEX.matches(lines[i]) && !RULE_REGEX.matches(lines[i]) &&
                    !HEADING_REGEX.matches(lines[i]) && !QUOTE_REGEX.matches(lines[i]) &&
                    !BULLET_REGEX.matches(lines[i]) && !NUMBERED_REGEX.matches(lines[i])
                ) {
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(lines[i].trim())
                    i++
                }
                blocks += MdBlock.Paragraph(paragraph.toString())
            }
        }
    }
    return blocks
}

// ---------------------------------------------------------------------------------------------
// Inline formatting: **bold**, *italic*/_italic_, `code`, [text](url). A single left-to-right
// scan; any unterminated marker is emitted literally.
// ---------------------------------------------------------------------------------------------

/**
 * The ")" that closes a link's address starting at [from]: brackets inside the address count in pairs ("…/Foo_(bar)"), so the link is not cut
 * at the first ")". An address with a space or an unbalanced ")" keeps the old rule, the first ")".
 */
private fun closingParen(text: String, from: Int): Int {
    var depth = 1
    var k = from
    while (k < text.length) {
        when (text[k]) {
            '(' -> depth++
            ')' -> { depth--; if (depth == 0) return k }
            ' ', '\n', '\t' -> return text.indexOf(')', from)
        }
        k++
    }
    return text.indexOf(')', from)
}

/**
 * Where an emphasis opened at [i] with [c] ('*' or '_') ends, or -1 (the mark is then plain text). CommonMark's flanking, in short: the text
 * does not start or end with a space, and an underscore inside a word is not emphasis ("ABC_123 … XYZ_456", "tin_a_b" kept their marks).
 */
private fun emphasisEnd(text: String, i: Int, c: Char): Int {
    if (c == '_' && i > 0 && text[i - 1].isLetterOrDigit()) return -1
    if (i + 1 >= text.length || text[i + 1].isWhitespace()) return -1
    var from = i + 1
    while (true) {
        val end = text.indexOf(c, from)
        if (end < 0) return -1
        val closes = !text[end - 1].isWhitespace() && (c == '*' || end + 1 >= text.length || !text[end + 1].isLetterOrDigit())
        if (closes) return end
        from = end + 1
    }
}

private fun buildInlineAnnotated(
    text: String,
    codeBackground: Color,
    linkColor: Color,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = text.length
    // True right after a link was appended; any other character resets it (link branches `continue`).
    var lastWasLink = false
    while (i < n) {
        val c = text[i]
        when {
            // 02/11 (emulator, T22): a backslash escape is the character itself (CommonMark) - the model wrote "\*São faixas…\*" for a
            // footnote mark and it read "\São faixas…*" in italics
            c == '\\' && i + 1 < n && text[i + 1] in MARKDOWN_ESCAPABLE -> {
                append(text[i + 1]); i += 2
            }
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(c); i++
                }
            }
            c == '*' && i + 1 < n && text[i + 1] == '*' -> {
                val end = text.indexOf("**", i + 2)
                if (end > i) {
                    // The inner text is itself inline markdown: Luna (30/09) writes a link INSIDE
                    // bold — "**Mình chọn: [Tên](url)**" — which rendered as raw "[…](https://…)".
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(buildInlineAnnotated(text.substring(i + 2, end), codeBackground, linkColor))
                    }
                    i = end + 2
                } else {
                    append(c); i++
                }
            }
            c == '*' || c == '_' -> {
                val end = emphasisEnd(text, i, c)
                if (end > i) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(buildInlineAnnotated(text.substring(i + 1, end), codeBackground, linkColor))
                    }
                    i = end + 1
                } else {
                    append(c); i++
                }
            }
            c == '[' -> {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = closingParen(text, closeBracket + 2)
                    if (closeParen > closeBracket) {
                        val linkText = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen)
                        // review 01/11: only http(s) is a link. A model-written [x](intent:...) / (tel:...) / (javascript:...) reached the OS before;
                        // it reads as its label now.
                        if (!isOpenableLink(url)) {
                            append(buildInlineAnnotated(linkText, codeBackground, linkColor))
                            i = closeParen + 1
                            continue
                        }
                        // Real clickable link: withLink + LinkAnnotation.Url. With no explicit
                        // listener, the Text opens it through the ambient UriHandler, i.e. the
                        // system browser (Intent.ACTION_VIEW) — no in-app browser, no analytics.
                        // UAT 2026-09-28 (P1c): two links written back to back rendered as one
                        // word ("Official WebsiteGoogle Maps") — a separator keeps them apart.
                        if (lastWasLink) append(" · ")
                        // 02/11: a source link written right after a word or a full stop ("…thu hồi.[CNBC](…)") read "thu hồi.CNBC";
                        // the web draws it as a separate chip - here it gets a space before it.
                        else if (i > 0 && !text[i - 1].isWhitespace() && text[i - 1] !in "([\"'“‘") append(" ")
                        val shownLabel = if (linkText.startsWith("http", ignoreCase = true) || ADDRESS_LABEL.matches(linkText.trim())) linkLabelFor(url)
                            else buildInlineAnnotated(linkText, codeBackground, linkColor).text
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(style = linkSpanStyle(shownLabel, linkColor)),
                            ),
                        ) {
                            // A label that is itself a URL is never printed: the platform name instead. 02/11 (emulator, T31): also an
                            // address written without its scheme ("apps.apple.com/vn/app/…"). Any other label keeps its own emphasis
                            // (T22: "*The Global … 2025*" showed its asterisks). A label holds no "]", so no link can nest in it.
                            if (linkText.startsWith("http", ignoreCase = true) || ADDRESS_LABEL.matches(linkText.trim())) append(linkLabelFor(url))
                            else append(buildInlineAnnotated(linkText, codeBackground, linkColor))
                        }
                        i = closeParen + 1
                        lastWasLink = true
                        continue
                    } else {
                        append(c); i++
                    }
                } else {
                    append(c); i++
                }
            }
            // A BARE url — `https://vnexpress.net/...` written straight into the prose.
            //
            // 🚨 WEB LINKIFIES THESE AND ANDROID DID NOT, WHICH LOST THE SOURCE. `formatMessage`
            // has two link passes: markdown links first, then a second for any remaining
            // `https?://...`. Android only had the markdown pass, so a news or web-search answer
            // that cited its source as a plain URL — which the model does whenever it is not
            // handed a label — rendered as untappable grey text. The facts were on screen; the way
            // to check them was not, and there is no other route to that page from the reply.
            (c == 'h' || c == 'H') && text.startsWith("http", i, ignoreCase = true) -> {
                val url = bareUrlAt(text, i)
                if (url == null) {
                    append(c); i++
                } else {
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(style = linkSpanStyle(linkLabelFor(url), linkColor)),
                        ),
                    ) {
                        // UAT 2026-09-28 (P1c): a raw URL is never printed — the place it goes to is.
                        append(linkLabelFor(url))
                    }
                    i += url.length
                    lastWasLink = true
                    continue
                }
            }
            else -> {
                append(c); i++
            }
        }
        lastWasLink = false
    }
}

/** iOS 4a70506 (mockup v206 "source pill"): a link whose label is a source name - at most 26 characters and three words. */
fun isSourcePillLabel(label: String): Boolean {
    val t = label.trim()
    return t.isNotEmpty() && t.length <= 26 && t.split(' ').count { it.isNotEmpty() } <= 3
}

/** A short-label link is a tinted chip (sky blue at 16%) without the underline; a long label keeps the plain underlined link look. */
private fun linkSpanStyle(label: String, linkColor: Color): SpanStyle =
    if (isSourcePillLabel(label)) SpanStyle(color = linkColor, background = Color(0xFF38BDF8).copy(alpha = 0.16f))
    else SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)

private val LINK_LABELS: List<Pair<Regex, String>> = listOf(
    Regex("""(^|\.)(google\.[a-z]{2,3}(\.[a-z]{2})?|goo\.gl)$""") to "Google Maps",
    Regex("""(^|\.)(facebook\.com|fb\.com|fb\.me)$""") to "Facebook",
    Regex("""(^|\.)instagram\.com$""") to "Instagram",
    Regex("""(^|\.)tiktok\.com$""") to "TikTok",
    Regex("""(^|\.)(youtube\.com|youtu\.be)$""") to "YouTube",
    Regex("""(^|\.)shopeefood\.vn$""") to "ShopeeFood",
    Regex("""(^|\.)grab\.com$""") to "GrabFood",
    Regex("""(^|\.)shopee\.vn$""") to "Shopee",
    Regex("""(^|\.)lazada\.vn$""") to "Lazada",
    Regex("""(^|\.)booking\.com$""") to "Booking.com",
    Regex("""(^|\.)traveloka\.com$""") to "Traveloka",
    Regex("""(^|\.)trip\.com$""") to "Trip.com",
    Regex("""(^|\.)ticketbox\.vn$""") to "Ticketbox",
)

private val TABLE_COLUMN_WIDTH = 160.dp

/** The punctuation a backslash makes literal in Markdown (CommonMark's ASCII punctuation the renderer uses). */
private const val MARKDOWN_ESCAPABLE = "\\`*_{}[]()#+-.!|~>"

/** Only an http(s) address is a link the reader can open; any other scheme (intent:, tel:, sms:, javascript:, file:, content:, market:) is not. */
fun isOpenableLink(url: String): Boolean = com.tappyai.core.common.SafeUrl.safeWebUrl(url) != null // + public host, no credentials, ≤2000, not an AI product (security review 02/12)

/** A label that is an address without its scheme: `www.x.y…` or `host.tld/path…`, no spaces. */
private val ADDRESS_LABEL = Regex("""(?i)(?:www\.\S+|[a-z0-9-]+(?:\.[a-z0-9-]+)+/\S*)""")

/** A readable name for a link target — the platform, else the short host. Never the URL (web parity: linkLabelFor). */
internal fun linkLabelFor(url: String): String {
    // The host the PARSER sees, never a regex over the text: `https://google.com:x@evil.com` is evil.com, and its label must say so.
    val host = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotEmpty() }
        ?: return "Link"
    if (Regex("""^([a-z0-9-]+\.)*google\.[a-z]{2,3}(\.[a-z]{2})?$""").containsMatchIn(host) && !url.contains("/maps") && !host.startsWith("maps.")) return "Google"
    LINK_LABELS.firstOrNull { it.first.containsMatchIn(host) }?.let { return it.second }
    return if (host.length > 28) host.take(26) + "…" else host
}

/**
 * The bare URL starting at [start], or null when this is not one.
 *
 * Web's boundary is `[^\s<]+`, and this matches it — with one deliberate improvement: sentence
 * punctuation that ends the sentence rather than the address is left OUT of the link. Web keeps it,
 * so `…theo vnexpress.net/abc.` links to a URL with a trailing dot. Same link, one fewer 404, and
 * the character still renders as text either way.
 */
private fun bareUrlAt(text: String, start: Int): String? {
    val scheme = when {
        text.startsWith("https://", start, ignoreCase = true) -> 8
        text.startsWith("http://", start, ignoreCase = true) -> 7
        else -> return null
    }
    var end = start + scheme
    while (end < text.length && !text[end].isWhitespace() && text[end] != '<' && text[end] != ')') end++
    // Nothing after the scheme is not an address, it is the word "https://" on its own.
    if (end <= start + scheme) return null
    while (end > start + scheme && text[end - 1] in ".,;:!?") end--
    return text.substring(start, end)
}

// ---------------------------------------------------------------------------------------------
// Block renderers.
// ---------------------------------------------------------------------------------------------

@Composable
private fun MarkdownBlock(block: MdBlock) {
    when (block) {
        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall
                2 -> MaterialTheme.typography.titleLarge
                else -> MaterialTheme.typography.titleMedium
            }
            Text(text = inlineText(block.text), style = style)
        }
        is MdBlock.Paragraph -> Text(text = inlineText(block.text))
        is MdBlock.CodeBlock -> MarkdownCodeBlock(block.code)
        is MdBlock.BulletList -> Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
            MarkdownPresentation.bulletSegments(block.items).forEach { seg ->
                when (seg) {
                    is MarkdownPresentation.BulletSegment.Bullets -> seg.items.forEach { item -> MarkdownListItem(marker = "•", text = item) }
                    is MarkdownPresentation.BulletSegment.Timeline -> MarkdownTimeline(seg.entries)
                }
            }
        }
        is MdBlock.NumberedList -> Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
            block.items.forEachIndexed { index, item ->
                MarkdownListItem(marker = "${block.start + index}.", text = item)
            }
        }
        is MdBlock.Quote -> MarkdownQuote(block.text)
        MdBlock.Rule -> HorizontalDivider()
        is MdBlock.Table -> MarkdownTable(block)
    }
}

/** Three or more columns: one stacked card per body row (iOS 28/11); the first cell is the bold title, the rest "Column: value". */
@Composable
private fun MarkdownTableCards(table: MdBlock.Table) {
    val border = MaterialTheme.colorScheme.outlineVariant
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
        MarkdownTableLayout.cards(table.header, table.rows).forEach { card ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TappyShapes.input)
                    .border(1.dp, border, TappyShapes.input)
                    .padding(horizontal = TappySpacing.md, vertical = TappySpacing.sm),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!MarkdownTableLayout.isEmptyCell(card.title)) {
                    Text(text = inlineText(card.title), fontWeight = FontWeight.SemiBold)
                }
                card.fields.forEach { field ->
                    Text(
                        text = buildAnnotatedString {
                            if (field.label.isNotEmpty()) append(field.label + ": ")
                            append(inlineText(field.value))
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

/** Two columns: a grid that scrolls sideways when wider than the bubble (web: `overflow-x-auto`); the header row bold on a tinted row. */
@Composable
private fun MarkdownTable(table: MdBlock.Table) {
    if (MarkdownTableLayout.usesCards(table.header.size)) {
        MarkdownTableCards(table)
        return
    }
    val border = MaterialTheme.colorScheme.outlineVariant
    if (MarkdownTableLayout.fitsCard(table.header.size)) {
        // iOS 4a70506 (mockup v206): two or three columns are ONE card, the columns sharing the width, a muted header row and the first column in sky blue
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TappyShapes.input)
                .border(1.dp, border, TappyShapes.input)
                .padding(horizontal = TappySpacing.md),
        ) {
            val rows = listOf(table.header) + table.rows
            rows.forEachIndexed { r, row ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = TappySpacing.sm), horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                    for (c in 0 until table.header.size) {
                        Text(
                            text = inlineText(row.getOrNull(c).orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (r == 0 || c == 0) FontWeight.SemiBold else null,
                            color = when {
                                r == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                c == 0 -> androidx.compose.ui.graphics.Color(0xFF38BDF8)
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (r < rows.lastIndex) HorizontalDivider(color = border)
            }
        }
        return
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TappyShapes.input)
            .border(1.dp, border, TappyShapes.input)
            .horizontalScroll(rememberScrollState()),
    ) {
        Column {
            (listOf(table.header) + table.rows).forEachIndexed { r, row ->
                if (r > 0) HorizontalDivider(color = border)
                Row(
                    modifier = Modifier
                        .height(IntrinsicSize.Min)
                        .then(if (r == 0) Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) else Modifier),
                ) {
                    row.forEachIndexed { c, cell ->
                        if (c > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(border))
                        Text(
                            text = inlineText(cell),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (r == 0) FontWeight.SemiBold else null,
                            // one width per column, the same in every row, so the columns line up (emulator 02/11: each row sized
                            // its own cells and the header's dividers missed the rows')
                            modifier = Modifier.width(TABLE_COLUMN_WIDTH).padding(horizontal = TappySpacing.md, vertical = TappySpacing.sm),
                        )
                    }
                }
            }
        }
    }
}

/** iOS e88c065 "Dòng thời gian": year-opening bullets as a row of cards on a line, scrolling sideways. */
@Composable
private fun MarkdownTimeline(entries: List<MarkdownPresentation.TimelineEntry>) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm),
    ) {
        entries.forEach { entry ->
            Column(
                modifier = Modifier
                    .width(176.dp)
                    .clip(TappyShapes.input)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(TappySpacing.md),
                verticalArrangement = Arrangement.spacedBy(TappySpacing.xs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    Box(Modifier.weight(1f).height(2.dp).background(line))
                }
                Text(text = entry.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(text = inlineText(entry.text), style = MaterialTheme.typography.bodySmall, maxLines = 8)
            }
        }
    }
}

@Composable
private fun MarkdownListItem(marker: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
        Text(text = marker)
        Text(text = inlineText(text), modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MarkdownCodeBlock(code: String) {
    val clipboard = LocalClipboardManager.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TappyShapes.input)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        // Code scrolls horizontally; the end padding reserves room so short lines don't run
        // under the copy button pinned at the top-right (the button itself doesn't scroll).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(TappySpacing.md)
                .padding(end = TappySpacing.huge),
        ) {
            Text(
                text = code,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Copy only — no syntax highlighting, no language detection. Uses the same block
        // background so scrolled-under code doesn't show through the button.
        IconButton(
            onClick = { clipboard.setText(AnnotatedString(code)) },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                // Same class of defect as TappyAvatar's — a TalkBack label that ignored the app
                // language because it was a Kotlin literal. Found by the V2-UAT-010 sweep rather
                // than reported: it is the third and last one in the design system.
                contentDescription = stringResource(R.string.tappy_cd_copy_code),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun MarkdownQuote(text: String) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outline),
        )
        Spacer(modifier = Modifier.width(TappySpacing.md))
        Text(
            text = inlineText(text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun inlineText(text: String): AnnotatedString {
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant
    val linkColor = MaterialTheme.colorScheme.primary
    return remember(text, codeBackground, linkColor) {
        buildInlineAnnotated(text, codeBackground, linkColor)
    }
}

@TappyComponentPreviews
@Composable
private fun TappyMarkdownPreview() {
    TappyAITheme(dynamicColor = false) {
        TappyMarkdown(
            markdown = """
                # Heading 1
                A paragraph with **bold**, *italic*, `inline code` and a [link](https://x).

                - First bullet
                - Second bullet

                1. Step one
                2. Step two

                > A blockquote line.

                ```
                val x = 1
                ```

                ---
            """.trimIndent(),
            modifier = Modifier.padding(TappySpacing.xl),
        )
    }
}
