package com.tappyai.app.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tappyai.app.R
import com.tappyai.app.home.HomeV3
import com.tappyai.app.personal.V3AccentPill
import com.tappyai.app.personal.V3Chip
import com.tappyai.app.personal.V3EmptyPanel
import com.tappyai.app.personal.V3ErrorLine
import com.tappyai.app.personal.V3GlyphTile
import com.tappyai.app.personal.V3Loading
import com.tappyai.app.personal.V3OutlinePill
import com.tappyai.app.personal.V3Panel
import com.tappyai.app.personal.V3PersonalPage
import com.tappyai.app.personal.V3Tone
import com.tappyai.core.common.UiState
import com.tappyai.core.designsystem.component.TappyDialog

/**
 * Chat history, laid out like iOS `ChatHistoryView` and the web workspace sidebar: a search field (title, no accents), the pill tabs
 * All / Pinned / Archived, day groups (pinned first on All, then today, the last 7 days, older) that fold shut, rows with the category
 * tile, title, a "when" line and a menu (pin, archive / restore, delete), and "Load more history" at the end while the server still has
 * older pages. The AI Planner link stays under the list. Pictures and reports of a conversation are drawn by Chat when it is reopened.
 */
@Composable
fun ChatHistoryScreen(
    onBack: () -> Unit,
    onStartChat: () -> Unit,
    onResumeConversation: (String) -> Unit,
    onOpenPlanner: (() -> Unit)? = null,
    onOpenExplore: (() -> Unit)? = null,
    viewModel: ChatHistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val segment by viewModel.segment.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val collapsed by viewModel.collapsed.collectAsStateWithLifecycle()
    val nextCursor by viewModel.nextCursor.collectAsStateWithLifecycle()
    val loadingMore by viewModel.loadingMore.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<Conversation?>(null) }

    V3PersonalPage(title = stringResource(R.string.history_title), subtitle = null, onBack = onBack) {
        when (val current = state) {
            UiState.Loading, UiState.Idle -> V3Loading(height = 160.dp)
            is UiState.Error -> V3Panel {
                V3ErrorLine(message = current.message, retryText = stringResource(R.string.common_try_again), onRetry = viewModel::retry)
            }
            UiState.Empty -> HistoryEmpty(onStartChat, onOpenExplore)
            is UiState.Success -> {
                SearchField(query = query, onChange = viewModel::setQuery)
                Tabs(segment = segment, onSelect = viewModel::setSegment)

                val tabItems = remember(current.data, segment) { HistoryFilter.visible(current.data, segment, "") }
                val shown = remember(current.data, segment, query) { HistoryFilter.visible(current.data, segment, query) }
                when {
                    tabItems.isEmpty() -> TabEmpty(segment, onStartChat) { viewModel.setSegment(HistorySegment.ALL) }
                    shown.isEmpty() -> V3EmptyPanel(
                        icon = Icons.Filled.Search,
                        title = stringResource(R.string.history_empty_search_title),
                        text = stringResource(R.string.history_empty_search_desc, query.trim()),
                        action = { V3AccentPill(text = stringResource(R.string.history_search_clear), onClick = { viewModel.setQuery("") }, minHeight = 40.dp) },
                    )
                    else -> HistoryFilter.groups(shown, segment, viewModel.now).forEach { group ->
                        GroupSection(
                            group = group,
                            folded = group.key in collapsed,
                            now = viewModel.now,
                            onToggle = { viewModel.toggleGroup(group.key) },
                            onOpen = onResumeConversation,
                            onPin = { c -> viewModel.setFlags(c.id, pinned = !c.isPinned) },
                            onArchive = { c -> viewModel.setFlags(c.id, archived = !c.isArchived) },
                            onDelete = { pendingDelete = it },
                        )
                    }
                }

                if (nextCursor != null) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        V3OutlinePill(
                            text = stringResource(if (loadingMore) R.string.history_more_loading else R.string.history_more_load),
                            onClick = { if (!loadingMore) viewModel.loadMore() },
                        )
                    }
                }

                if (onOpenPlanner != null) {
                    V3Panel {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenPlanner),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            V3GlyphTile(Icons.Filled.CalendarMonth, V3Tone.Amber, size = 44.dp, radius = 16.dp, iconSize = 22.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = stringResource(R.string.history_v3_plans), color = HomeV3.OnSurface, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                Text(text = stringResource(R.string.history_v3_plans_desc), color = HomeV3.OnSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = HomeV3.Purple, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { conv ->
        TappyDialog(
            title = stringResource(R.string.history_delete_dialog_title),
            message = stringResource(R.string.history_delete_dialog_message, displayTitle(conv)),
            confirmText = stringResource(R.string.history_delete_confirm),
            onConfirm = {
                viewModel.delete(conv.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun displayTitle(conv: Conversation): String =
    conv.title.trim().takeIf { it.isNotEmpty() && it != "Untitled" } ?: stringResource(R.string.history_untitled)

/** Calm and compact; the action goes to a real destination — Explore when wired, else Chat. */
@Composable
private fun HistoryEmpty(onStartChat: () -> Unit, onOpenExplore: (() -> Unit)?) {
    V3EmptyPanel(
        icon = Icons.Filled.History,
        title = stringResource(R.string.history_v3_empty),
        text = stringResource(R.string.history_v3_empty_hint),
        action = {
            if (onOpenExplore != null) V3AccentPill(text = stringResource(R.string.history_v3_empty_action), onClick = onOpenExplore, minHeight = 40.dp)
            else V3AccentPill(text = stringResource(R.string.history_start_chat), onClick = onStartChat, minHeight = 40.dp)
        },
    )
}

@Composable
private fun TabEmpty(segment: HistorySegment, onStartChat: () -> Unit, onToAll: () -> Unit) {
    when (segment) {
        HistorySegment.PINNED -> V3EmptyPanel(
            icon = Icons.Outlined.PushPin,
            title = stringResource(R.string.history_empty_pinned_title),
            text = stringResource(R.string.history_empty_pinned_desc),
            action = { V3AccentPill(text = stringResource(R.string.history_empty_to_all), onClick = onToAll, minHeight = 40.dp) },
        )
        HistorySegment.ARCHIVED -> V3EmptyPanel(
            icon = Icons.Filled.Archive,
            title = stringResource(R.string.history_empty_archived_title),
            text = stringResource(R.string.history_empty_archived_desc),
            action = { V3AccentPill(text = stringResource(R.string.history_empty_to_all), onClick = onToAll, minHeight = 40.dp) },
        )
        HistorySegment.ALL -> V3EmptyPanel(
            icon = Icons.Filled.History,
            title = stringResource(R.string.history_empty_title),
            text = stringResource(R.string.history_empty_message),
            action = { V3AccentPill(text = stringResource(R.string.history_start_chat), onClick = onStartChat, minHeight = 40.dp) },
        )
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape).background(HomeV3.SurfaceVariant).border(1.dp, HomeV3.Outline, shape).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(18.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) Text(text = stringResource(R.string.history_search_hint), color = HomeV3.OnSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = HomeV3.OnSurface, fontSize = 14.sp),
                cursorBrush = SolidColor(HomeV3.Purple),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onChange("") }) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.history_search_clear), tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Tabs(segment: HistorySegment, onSelect: (HistorySegment) -> Unit) {
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        V3Chip(text = stringResource(R.string.history_segment_all), selected = segment == HistorySegment.ALL, onClick = { onSelect(HistorySegment.ALL) })
        V3Chip(text = stringResource(R.string.history_segment_pinned), selected = segment == HistorySegment.PINNED, onClick = { onSelect(HistorySegment.PINNED) })
        V3Chip(text = stringResource(R.string.history_segment_archived), selected = segment == HistorySegment.ARCHIVED, onClick = { onSelect(HistorySegment.ARCHIVED) })
    }
}

@Composable
private fun groupTitle(key: HistoryGroupKey): String = stringResource(
    when (key) {
        HistoryGroupKey.PINNED -> R.string.history_group_pinned
        HistoryGroupKey.TODAY -> R.string.history_group_today
        HistoryGroupKey.SEVEN_DAYS -> R.string.history_group_seven_days
        HistoryGroupKey.OLDER -> R.string.history_group_older
    },
)

/** A day group: its heading (only the pinned group shows its count, as the web sidebar) that folds the rows shut, then the rows. */
@Composable
private fun GroupSection(
    group: HistoryGroup,
    folded: Boolean,
    now: Long,
    onToggle: () -> Unit,
    onOpen: (String) -> Unit,
    onPin: (Conversation) -> Unit,
    onArchive: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit,
) {
    V3Panel(padding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = stringResource(if (folded) R.string.history_group_expand else R.string.history_group_collapse), onClick = onToggle).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val title = groupTitle(group.key)
            Text(
                text = if (group.key == HistoryGroupKey.PINNED) "$title (${group.items.size})" else title,
                color = HomeV3.OnSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                modifier = Modifier.weight(1f),
            )
            Icon(if (folded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, contentDescription = null, tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        if (!folded) {
            Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                group.items.forEach { conv ->
                    ConversationRow(
                        conversation = conv,
                        group = group.key,
                        now = now,
                        onOpen = { onOpen(conv.id) },
                        onPin = { onPin(conv) },
                        onArchive = { onArchive(conv) },
                        onDelete = { onDelete(conv) },
                    )
                }
            }
        }
    }
}

/** The "when" half of a row's second line: the clock time in the today group, "Updated {ago}" in the pinned group, "{ago}" elsewhere, the date from a week on. */
@Composable
private fun whenText(conv: Conversation, group: HistoryGroupKey, now: Long): String {
    if (conv.updatedAtMillis <= 0L) return ""
    val minutes = ((now - conv.updatedAtMillis).coerceAtLeast(0)) / 60_000L
    val ago = when {
        minutes < 1 -> stringResource(R.string.history_time_just_now)
        minutes < 60 -> stringResource(R.string.history_time_minutes_ago, minutes)
        minutes < 1_440 -> stringResource(R.string.history_time_hours_ago, minutes / 60)
        minutes < 7 * 1_440 -> {
            val days = minutes / 1_440
            stringResource(if (days == 1L) R.string.history_time_day_ago else R.string.history_time_days_ago, days)
        }
        else -> HistoryFilter.dateLabel(conv.updatedAtMillis)
    }
    return when (group) {
        HistoryGroupKey.TODAY -> HistoryFilter.timeOfDay(conv.updatedAtMillis)
        HistoryGroupKey.PINNED -> stringResource(R.string.history_row_updated, ago)
        else -> ago
    }
}

/** One conversation row: category tile, title (a pin mark when pinned), "N messages · when", and the ⋯ menu. */
@Composable
private fun ConversationRow(
    conversation: Conversation,
    group: HistoryGroupKey,
    now: Long,
    onOpen: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    var menu by remember { mutableStateOf(false) }
    val title = displayTitle(conversation)
    val whenLine = whenText(conversation, group, now)
    val subtitle = listOfNotNull(
        if (conversation.messageCount > 0) stringResource(R.string.history_v3_message_count, conversation.messageCount) else null,
        whenLine.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape).background(HomeV3.SurfaceVariant).padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(HomeV3.Surface), contentAlignment = Alignment.Center) {
                Text(text = emojiForCategory(conversation.category), fontSize = 17.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = HomeV3.OnSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) Text(text = subtitle, color = HomeV3.OnSurfaceVariant, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (conversation.isPinned) {
                Icon(Icons.Filled.PushPin, contentDescription = stringResource(R.string.history_pinned_badge), tint = V3Tone.Amber, modifier = Modifier.size(14.dp))
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.history_menu_cd, title), tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (!conversation.isArchived) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (conversation.isPinned) R.string.history_unpin else R.string.history_pin)) },
                        leadingIcon = { Icon(if (conversation.isPinned) Icons.Outlined.PushPin else Icons.Filled.PushPin, contentDescription = null) },
                        onClick = { menu = false; onPin() },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(if (conversation.isArchived) R.string.history_restore else R.string.history_archive)) },
                    leadingIcon = { Icon(if (conversation.isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive, contentDescription = null) },
                    onClick = { menu = false; onArchive() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_menu_delete)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}
