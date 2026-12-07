package com.tappyai.app.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import com.tappyai.app.R
import com.tappyai.app.chat.data.PresentationBlock
import com.tappyai.app.chat.data.PresentationFrame
import com.tappyai.core.designsystem.component.TappyButton
import com.tappyai.core.designsystem.component.TappyButtonSize
import com.tappyai.core.designsystem.component.TappyButtonVariant

/**
 * The blocks the model declared for its answer (frame `tappy.presentation.v1`, web `PresentationBlocks.tsx`): a comparison table, subject
 * cards, narrowing choices and booking cards, in the order the model gave them. View only: a booking opens the link the server attached,
 * nothing is built here. A subject card shows Wikipedia's picture, else the server's (`tappy.subject_images.v1`, [subject]); a gallery only the
 * pictures the server found. Not drawn: the profile button.
 */
@Composable
internal fun PresentationBlocksView(
    frame: PresentationFrame,
    enabled: Boolean,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    subject: com.tappyai.app.chat.subject.SubjectImagesFrame? = null,
    /** The server's Wikipedia entities, joined into the subject cards that name them (iOS `AnswerBlockAssembly.entities`). */
    entities: List<MediaBlock.Entity> = emptyList(),
    /** The hotel cards carry their own booking button: a hotel booking block at the bottom would be a duplicate pointing at no hotel in particular. */
    hideHotelBooking: Boolean = false,
) {
    var sent by rememberSaveable(frame) { mutableStateOf<String?>(null) }
    Column(modifier = modifier.fillMaxWidth().testTag("presentation-blocks"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        frame.blocks.forEach { block ->
            when (block) {
                is PresentationBlock.Compare -> CompareBlock(block)
                is PresentationBlock.Profiles -> com.tappyai.app.chat.subject.ProfilesBlock(block, subject?.images.orEmpty(), entities)
                is PresentationBlock.Gallery -> com.tappyai.app.chat.subject.GalleryBlock(block, subject?.gallery.orEmpty())
                is PresentationBlock.Ask -> AskBlock(block, locked = !enabled || sent != null, chosen = sent) { option -> sent = option; onSend(option) }
                is PresentationBlock.Booking -> if (!(hideHotelBooking && block.kind == "hotel")) BookingBlock(block)
            }
        }
    }
}

private val COMPARE_LABEL_WIDTH = 96.dp
private val COMPARE_COLUMN_WIDTH = 132.dp
private val COMPARE_FITTED_LABEL_WIDTH = 78.dp

/** A section's title as the mockup's eyebrow: small, spaced, upper case, quiet (iOS `SectionEyebrow`). */
@Composable
internal fun SectionEyebrow(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        letterSpacing = androidx.compose.ui.unit.TextUnit(0.4f, androidx.compose.ui.unit.TextUnitType.Sp),
        color = BlockColors.sky,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun CompareBlock(b: PresentationBlock.Compare) {
    val border = MaterialTheme.colorScheme.outlineVariant
    val pickBg = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        b.title?.takeIf { it.isNotBlank() }?.let { SectionEyebrow(it) }
        // iOS 6e58eeb: up to three options the table fits the column (nothing cut off, nothing scrolled sideways); more scroll as before.
        if (b.columns.size <= 3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .border(1.dp, border, MaterialTheme.shapes.medium)
                    .testTag("presentation-compare"),
            ) {
                Row {
                    Box(Modifier.width(COMPARE_FITTED_LABEL_WIDTH))
                    b.columns.forEachIndexed { i, c ->
                        Column(Modifier.weight(1f).then(if (b.pick == i) Modifier.background(pickBg) else Modifier).padding(8.dp)) {
                            Text(c, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                            if (b.pick == i) Text(stringResource(R.string.pres_pick), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
                b.rows.forEach { row ->
                    HorizontalDivider(color = border)
                    Row {
                        Text(
                            row.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(COMPARE_FITTED_LABEL_WIDTH).padding(8.dp),
                        )
                        row.cells.forEachIndexed { i, cell ->
                            Text(
                                cell,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).then(if (b.pick == i) Modifier.background(pickBg) else Modifier).padding(8.dp),
                            )
                        }
                    }
                }
            }
            return@Column
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .border(1.dp, border, MaterialTheme.shapes.medium)
                .horizontalScroll(rememberScrollState())
                .testTag("presentation-compare"),
        ) {
            Row {
                Box(Modifier.width(COMPARE_LABEL_WIDTH))
                b.columns.forEachIndexed { i, c ->
                    Column(Modifier.width(COMPARE_COLUMN_WIDTH).then(if (b.pick == i) Modifier.background(pickBg) else Modifier).padding(8.dp)) {
                        Text(c, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        if (b.pick == i) Text(stringResource(R.string.pres_pick), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
            b.rows.forEach { row ->
                HorizontalDivider(color = border)
                Row {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(COMPARE_LABEL_WIDTH).padding(8.dp),
                    )
                    row.cells.forEachIndexed { i, cell ->
                        Text(
                            cell,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.width(COMPARE_COLUMN_WIDTH).then(if (b.pick == i) Modifier.background(pickBg) else Modifier).padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskBlock(b: PresentationBlock.Ask, locked: Boolean, chosen: String?, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("presentation-ask")) {
        b.questions.forEach { q ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(q.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    q.options.forEach { option ->
                        FilterChip(selected = chosen == option, enabled = !locked, onClick = { onPick(option) }, label = { Text(option) })
                    }
                }
            }
        }
    }
}

private fun bookingIcon(kind: String): ImageVector = when (kind) {
    "flight" -> Icons.Filled.Flight
    "hotel" -> Icons.Filled.Hotel
    "transport" -> Icons.Filled.DirectionsBus
    "ticket" -> Icons.Filled.ConfirmationNumber
    "product" -> Icons.Filled.ShoppingBag
    else -> Icons.Filled.AutoAwesome
}

@Composable
private fun BookingBlock(b: PresentationBlock.Booking) {
    val uri = LocalUriHandler.current
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag("presentation-booking"), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(bookingIcon(b.kind), contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(b.title, fontWeight = FontWeight.SemiBold)
                    b.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    when (b.link.handoff) {
                        "merchant_login" -> Text(stringResource(R.string.pres_booking_login), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        "app" -> Text(stringResource(R.string.pres_booking_app), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
            TappyButton(
                text = stringResource(R.string.pres_booking_book, b.link.label),
                onClick = { runCatching { uri.openUri(b.link.url) } },
                variant = TappyButtonVariant.Secondary,
                size = TappyButtonSize.Small,
            )
        }
    }
}
