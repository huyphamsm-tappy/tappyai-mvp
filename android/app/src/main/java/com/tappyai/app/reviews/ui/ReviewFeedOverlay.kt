package com.tappyai.app.reviews.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.app.explore.compactCount
import com.tappyai.app.reviews.data.Review
import com.tappyai.app.reviews.data.formatRelativeTime
import com.tappyai.app.reviews.data.isShareOnlyName
import com.tappyai.core.designsystem.component.TappyAvatar
import com.tappyai.core.designsystem.component.TappyAvatarSize
import com.tappyai.core.designsystem.theme.TappyMinTouchTarget

// iOS `TappyColor`: feedTextPrimary white, feedTextSecondary 0xEBEBF5 at 60 %, secondary 0xFF9500, like red.
private const val SHOW_ASK_TAPPY_IN_RAIL = false
private val FeedTextPrimary = Color.White
private val FeedTextSecondary = Color(0x99EBEBF5)
private val FeedSecondary = Color(0xFFFF9500)
private val FeedRed = Color(0xFFFF3B30)
/** The repost icon while the clip is reposted to the viewer's profile (web #4ADE80). */
private val FeedReposted = Color(0xFF4ADE80)

/**
 * The bottom-left column of an Explore post, in iOS order (`ReviewPostView.contentOverlay`), 8 dp apart: the creator row (36 dp avatar, name in
 * 17 sp semibold, a "Theo dõi" capsule when it is someone else's post, how long ago), the place chip, the stars, the caption (3 lines, 16 sp), and
 * the ⋯ button (own post: download / hide / delete; someone else's: report / block).
 */
@Composable
internal fun ReviewInfoColumn(
    review: Review,
    isMe: Boolean,
    onAuthorClick: () -> Unit,
    onFollow: (() -> Unit)?,
    onDownload: (() -> Unit)?,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onReport: (() -> Unit)?,
    onBlockAuthor: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val name = review.profiles?.fullName ?: stringResource(R.string.reviews_anonymous_name)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tap = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onAuthorClick)
            // iOS 67c3200 (owner UAT 02/12): follow is a small «+» on the avatar's corner, not a word beside the name — the word hid the
            // creator's name. Tapping the «+» follows (and a tick says you do, tapping again unfollows); the photo and the name open the profile.
            Box {
                TappyAvatar(name = name, imageUrl = review.profiles?.avatarUrl, size = TappyAvatarSize.HeaderUser, modifier = Modifier.size(36.dp).clip(CircleShape).then(tap))
                if (!isMe && onFollow != null) {
                    val following = review.isFollowingAuthor
                    val followLabel = stringResource(if (following) R.string.reviews_profile_following else R.string.reviews_profile_follow)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 8.dp, y = 8.dp)
                            .size(32.dp) // a finger-sized target around the small badge
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = followLabel, onClick = onFollow),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (following) Color(0xFF34C759) else MaterialTheme.colorScheme.primary)
                                .border(1.5.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (following) Icons.Filled.Check else Icons.Filled.Add,
                                contentDescription = followLabel,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                }
            }
            Text(
                text = name, color = FeedTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).then(tap),
            )
            val ago = formatRelativeTime(review.createdAt, System.currentTimeMillis())
            if (ago.isNotBlank()) Text(text = ago, color = FeedTextSecondary, fontSize = 12.sp, maxLines = 1)
        }

        if (review.placeName.isNotBlank() && !isShareOnlyName(review.placeName)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Filled.LocationOn, contentDescription = null, tint = FeedSecondary, modifier = Modifier.size(12.dp))
                androidx.compose.foundation.layout.Spacer(Modifier.size(4.dp))
                Text(text = review.placeName, color = FeedTextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (review.rating > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (i in 1..5) {
                    Icon(
                        imageVector = if (i <= review.rating) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = null,
                        tint = if (i <= review.rating) FeedSecondary else FeedTextSecondary,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }

        if (review.body.isNotBlank()) {
            Text(text = review.body.trim(), color = FeedTextPrimary, fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }

        if (isMe || onReport != null || onBlockAuthor != null) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = TappyMinTouchTarget, minHeight = TappyMinTouchTarget)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.reviews_action_more)) { expanded = true },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = null, tint = FeedTextSecondary, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    if (isMe && onDownload != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.explore_video_dl_action)) },
                            leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                            onClick = { expanded = false; onDownload() },
                        )
                    }
                    if (isMe) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reviews_overflow_hide_post)) },
                            leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                            onClick = { expanded = false; onHide() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reviews_overflow_delete_post), color = FeedRed) },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = FeedRed) },
                            onClick = { expanded = false; onDelete() },
                        )
                    }
                    if (!isMe && onReport != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.safety_report_action)) },
                            leadingIcon = { Icon(Icons.Filled.Flag, contentDescription = null) },
                            onClick = { expanded = false; onReport() },
                        )
                    }
                    if (!isMe && onBlockAuthor != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.safety_block_action), color = FeedRed) },
                            leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null, tint = FeedRed) },
                            onClick = { expanded = false; onBlockAuthor() },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The right rail, iOS `ReviewActionRail`: bare 26 dp icons (no circles) 24 dp apart, each with an 11 sp semibold label under it - the heart (its
 * count opens who likes), comments, "Lưu", share (no label) - plus ✦ Hỏi Tappy (the web's AskTappyButton, which iOS does not have on a clip).
 */
@Composable
internal fun ReviewActionRail(
    review: Review,
    onLike: () -> Unit,
    onOpenLikes: (() -> Unit)?,
    onComment: () -> Unit,
    onAskTappy: (() -> Unit)?,
    onShare: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    /** One-tap "Đăng lại lên trang của tôi"; null (the viewer's own clip, previews) hides it. */
    repost: RailRepost? = null,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        RailButton(
            icon = if (review.likedByMe) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            label = if (onOpenLikes != null && review.likeCount > 0) "" else compactCount(review.likeCount).takeIf { review.likeCount > 0 }.orEmpty(),
            tint = if (review.likedByMe) FeedRed else FeedTextPrimary,
            onClick = onLike,
            below = if (onOpenLikes != null && review.likeCount > 0) {
                {
                    Text(
                        text = compactCount(review.likeCount), color = FeedTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 20.dp)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpenLikes),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            } else null,
        )
        RailButton(Icons.Outlined.ChatBubbleOutline, compactCount(review.commentCount).takeIf { review.commentCount > 0 }.orEmpty(), FeedTextPrimary, onComment)
        RailButton(
            icon = if (review.savedByMe) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
            label = stringResource(R.string.reviews_action_save),
            tint = if (review.savedByMe) FeedSecondary else FeedTextPrimary,
            onClick = onSave,
        )
        if (repost != null) {
            val description = stringResource(if (repost.reposted) R.string.share_v6_reposted else R.string.share_v6_repost)
            RailButton(
                icon = Icons.Filled.Repeat,
                label = "",
                tint = if (repost.reposted) FeedReposted else FeedTextPrimary,
                onClick = repost.onClick,
                enabled = !repost.busy,
                contentDescription = description,
            )
        }
        RailButton(Icons.AutoMirrored.Filled.Reply, "", FeedTextPrimary, onShare, iconModifier = Modifier.graphicsLayer { scaleX = -1f })
        // Owner 07/12 (iOS Khám phá shows only like / comment / save / share): the «Hỏi Tappy» button is hidden. The
        // callback stays wired so the button can come back by flipping this flag.
        if (SHOW_ASK_TAPPY_IN_RAIL && onAskTappy != null) {
            RailButton(icon = null, label = stringResource(R.string.reviews_ask_tappy), tint = FeedTextPrimary, onClick = onAskTappy)
        }
    }
}

@Composable
private fun RailButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    iconModifier: Modifier = Modifier,
    below: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .defaultMinSize(minWidth = TappyMinTouchTarget, minHeight = TappyMinTouchTarget)
                .alpha(if (enabled) 1f else 0.5f)
                .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        ) {
            if (icon != null) Icon(icon, contentDescription = contentDescription, tint = tint, modifier = iconModifier.size(26.dp))
            else Text(text = "✦", color = FeedTextPrimary, fontSize = 24.sp, lineHeight = 26.sp)
            if (label.isNotEmpty()) Text(text = label, color = FeedTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        below?.invoke()
    }
}
