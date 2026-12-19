package com.tappyai.app.reviews.ui

import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyImage
import com.tappyai.core.designsystem.theme.TappySpacing

private val ComposerBackground = Color(0xFF000000)
private val ComposerSurface = Color(0xFF1A1A1A)
private val ComposerTextPrimary = Color(0xFFFFFFFF)
private val ComposerTextSecondary = Color(0xB3FFFFFF)
private val ComposerTextPlaceholder = Color(0x66FFFFFF)
private val ComposerDivider = Color(0x33FFFFFF)
private val ComposerAccent = Color(0xFF007AFF) // brand blue, as the web composer (was TikTok pink FE2C55)
private val ComposerAccentDisabled = Color(0x66007AFF)
private val MediaTabActive = Color(0xFF2A2A2A)
private val MediaTabInactive = Color.Transparent
private val MediaTabText = Color(0xFFFFFFFF)
private val MediaTabTextInactive = Color(0x80FFFFFF)
private val MediaPlaceholderBorder = Color(0x4DFFFFFF)
private val MediaPlaceholderIcon = Color(0x66FFFFFF)
private val ActionRowIcon = Color(0xFF007AFF)
private val CharCountColor = Color(0x66FFFFFF)
private val PhotoRemoveScrim = Color(0x99000000)

/** Max photos per review — mirrors the backend cap (photos.slice(0,6)) and MAX_PHOTOS_PER_REVIEW. */
private const val MAX_PHOTOS_COMPOSER = 6

enum class ComposerMediaMode { Photo, Video, Link }

@Composable
fun ReviewComposerScreen(
    body: String,
    onBodyChange: (String) -> Unit,
    rating: Int,
    onRatingChange: (Int) -> Unit,
    placeName: String,
    onPlaceNameChange: (String) -> Unit,
    mediaMode: ComposerMediaMode,
    onMediaModeChange: (ComposerMediaMode) -> Unit,
    showPlaceInput: Boolean,
    onTogglePlaceInput: () -> Unit,
    showRating: Boolean,
    onToggleRating: () -> Unit,
    onBack: () -> Unit,
    onPost: () -> Unit,
    modifier: Modifier = Modifier,
    photoUrls: List<String> = emptyList(),
    isUploadingPhoto: Boolean = false,
    onPickPhotos: () -> Unit = {},
    onRemovePhoto: (String) -> Unit = {},
    linkUrl: String = "",
    onLinkUrlChange: (String) -> Unit = {},
    linkSourceType: String? = null,
    linkThumbnailUrl: String? = null,
    isFetchingLinkMeta: Boolean = false,
    videoPreview: String? = null,
    hasVideo: Boolean = false,
    isUploadingVideo: Boolean = false,
    videoProgress: Int = 0,
    /** A heavy clip is being shrunk on the phone before upload ("Đang nén clip…"). */
    isCompressingVideo: Boolean = false,
    compressProgress: Int = 0,
    onCancelCompress: () -> Unit = {},
    onPickVideo: () -> Unit = {},
    onRemoveVideo: () -> Unit = {},
    /** Explore-video pipeline state of the picked clip (processing / waiting for review / ready / refused). */
    explore: ExploreVideoUi = ExploreVideoUi(),
    onRetryExplore: () -> Unit = {},
    onOpenOverlayEditor: () -> Unit = {},
) {
    // A valid pasted link, an uploaded clip or photos are postable on their own (no body needed),
    // matching the web + backend rule that a review needs body OR media.
    val hasValidLink = linkSourceType != null && linkUrl.isNotBlank()
    val hasMedia = when (mediaMode) {
        ComposerMediaMode.Photo -> photoUrls.isNotEmpty()
        ComposerMediaMode.Video -> hasVideo || explore.canPost
        ComposerMediaMode.Link -> hasValidLink
    }
    // A clip that is still being processed (or waiting for review) cannot be posted yet: the Post button stays off.
    val exploreBlocksPost = mediaMode == ComposerMediaMode.Video && explore.active && !explore.canPost
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ComposerBackground),
    ) {
        ComposerHeader(onBack = onBack, onPost = onPost, canPost = (body.isNotBlank() || hasMedia) && !isUploadingVideo && !isUploadingPhoto && !exploreBlocksPost)
        HorizontalDivider(color = ComposerDivider, thickness = 0.5.dp)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TappySpacing.xl),
            verticalArrangement = Arrangement.spacedBy(TappySpacing.xl),
        ) {
            Spacer(modifier = Modifier.height(TappySpacing.md))

            MediaModeTabs(selected = mediaMode, onSelect = onMediaModeChange)

            when (mediaMode) {
                // All three lanes are wired (Video since 2026-09-28: web /reviews/new clip upload).
                ComposerMediaMode.Video -> ComposerVideoSection(
                    preview = videoPreview,
                    uploaded = hasVideo,
                    isUploading = isUploadingVideo,
                    progress = videoProgress,
                    isCompressing = isCompressingVideo,
                    compressProgress = compressProgress,
                    onCancelCompress = onCancelCompress,
                    onPick = onPickVideo,
                    onRemove = onRemoveVideo,
                    explore = explore,
                    onRetryExplore = onRetryExplore,
                    onOpenOverlayEditor = onOpenOverlayEditor,
                )
                ComposerMediaMode.Photo -> ComposerPhotoSection(
                    photoUrls = photoUrls,
                    isUploading = isUploadingPhoto,
                    onPickPhotos = onPickPhotos,
                    onRemovePhoto = onRemovePhoto,
                )
                ComposerMediaMode.Link -> ComposerLinkSection(
                    url = linkUrl,
                    onUrlChange = onLinkUrlChange,
                    sourceType = linkSourceType,
                    thumbnailUrl = linkThumbnailUrl,
                    isFetching = isFetchingLinkMeta,
                )
                else -> MediaPlaceholder(mediaMode = mediaMode)
            }

            ComposerBody(body = body, onBodyChange = onBodyChange)

            HorizontalDivider(color = ComposerDivider, thickness = 0.5.dp)

            ComposerActionRow(
                icon = Icons.Filled.LocationOn,
                label = stringResource(R.string.reviews_composer_add_location),
                isExpanded = showPlaceInput,
                onToggle = onTogglePlaceInput,
            ) {
                TextField(
                    value = placeName,
                    onValueChange = onPlaceNameChange,
                    placeholder = {
                        Text(
                            stringResource(R.string.reviews_composer_place_name_placeholder),
                            color = ComposerTextPlaceholder,
                            fontSize = 14.sp,
                        )
                    },
                    singleLine = true,
                    colors = composerTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ComposerActionRow(
                icon = Icons.Filled.Star,
                label = stringResource(R.string.reviews_composer_add_rating),
                isExpanded = showRating,
                onToggle = onToggleRating,
            ) {
                ReviewStarRating(rating = rating, onRatingChange = onRatingChange)
            }

            Spacer(modifier = Modifier.height(TappySpacing.xl))
        }
    }
}

@Composable
private fun ComposerHeader(onBack: () -> Unit, onPost: () -> Unit, canPost: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TappySpacing.xs, vertical = TappySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = ComposerTextPrimary,
            )
        }
        Text(
            text = stringResource(R.string.reviews_new_post_label),
            color = ComposerTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(if (canPost) ComposerAccent else ComposerAccentDisabled)
                .clickable(enabled = canPost, onClick = onPost)
                .padding(horizontal = TappySpacing.xl, vertical = TappySpacing.md),
        ) {
            Text(
                text = stringResource(R.string.reviews_composer_post_button),
                color = ComposerTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MediaModeTabs(
    selected: ComposerMediaMode,
    onSelect: (ComposerMediaMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ComposerSurface)
            .padding(TappySpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs),
    ) {
        MediaTab(
            icon = Icons.Filled.CameraAlt,
            label = stringResource(R.string.reviews_composer_tab_photo),
            isSelected = selected == ComposerMediaMode.Photo,
            onClick = { onSelect(ComposerMediaMode.Photo) },
            modifier = Modifier.weight(1f),
        )
        MediaTab(
            icon = Icons.Filled.Videocam,
            label = stringResource(R.string.reviews_composer_tab_video),
            isSelected = selected == ComposerMediaMode.Video,
            onClick = { onSelect(ComposerMediaMode.Video) },
            modifier = Modifier.weight(1f),
        )
        MediaTab(
            icon = Icons.Filled.Link,
            label = stringResource(R.string.reviews_composer_tab_link),
            isSelected = selected == ComposerMediaMode.Link,
            onClick = { onSelect(ComposerMediaMode.Link) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MediaTab(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) MediaTabActive else MediaTabInactive)
            .clickable(onClick = onClick)
            .padding(vertical = TappySpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isSelected) MediaTabText else MediaTabTextInactive,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            color = if (isSelected) MediaTabText else MediaTabTextInactive,
            fontSize = 13.sp,
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
        )
        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MediaPlaceholder(mediaMode: ComposerMediaMode) {
    val (icon, label) = when (mediaMode) {
        ComposerMediaMode.Photo -> Icons.Filled.CameraAlt to stringResource(R.string.reviews_composer_placeholder_photo)
        ComposerMediaMode.Video -> Icons.Filled.Videocam to stringResource(R.string.reviews_composer_placeholder_video)
        ComposerMediaMode.Link -> Icons.Filled.Link to stringResource(R.string.reviews_composer_placeholder_link)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = 1.5.dp,
                color = MediaPlaceholderBorder,
                shape = RoundedCornerShape(12.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TappySpacing.md),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MediaPlaceholderIcon,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = label,
                color = ComposerTextSecondary,
                fontSize = 14.sp,
            )
        }
    }
}

/**
 * Photo lane of the composer: a horizontally-scrolling strip of already-uploaded thumbnails (each
 * with a remove affordance) followed by an "add photo" tile that opens the system photo picker via
 * [onPickPhotos]. The tile shows a spinner while [isUploading] and disappears once [MAX_PHOTOS_COMPOSER]
 * photos are attached. Uploading happens in the ViewModel; this composable only renders state.
 */
@Composable
private fun ComposerPhotoSection(
    photoUrls: List<String>,
    isUploading: Boolean,
    onPickPhotos: () -> Unit,
    onRemovePhoto: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.md),
    ) {
        photoUrls.forEach { url ->
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ComposerSurface),
            ) {
                TappyImage(
                    url = url,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(TappySpacing.xs)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(PhotoRemoveScrim)
                        .clickable { onRemovePhoto(url) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.reviews_composer_remove_photo),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        if (photoUrls.size < MAX_PHOTOS_COMPOSER) {
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.5.dp, MediaPlaceholderBorder, RoundedCornerShape(12.dp))
                    .clickable(enabled = !isUploading, onClick = onPickPhotos),
                contentAlignment = Alignment.Center,
            ) {
                if (isUploading) {
                    CircularProgressIndicator(
                        color = ComposerAccent,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(TappySpacing.xs),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = MediaPlaceholderIcon,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = stringResource(R.string.reviews_composer_placeholder_photo),
                            color = ComposerTextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Link lane of the composer: a URL field plus a live preview. As the user types, the ViewModel
 * detects the provider and resolves a poster frame — this composable renders one of three states:
 * a spinner while a TikTok/Facebook thumbnail loads, the thumbnail once available, or a plain
 * "attached" confirmation when the provider is recognized but exposes no poster frame.
 */
@Composable
private fun ComposerLinkSection(
    url: String,
    onUrlChange: (String) -> Unit,
    sourceType: String?,
    thumbnailUrl: String?,
    isFetching: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
        TextField(
            value = url,
            onValueChange = onUrlChange,
            placeholder = {
                Text(
                    stringResource(R.string.reviews_composer_placeholder_link),
                    color = ComposerTextPlaceholder,
                    fontSize = 14.sp,
                )
            },
            singleLine = true,
            colors = composerTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        when {
            isFetching -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm),
            ) {
                CircularProgressIndicator(color = ComposerAccent, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.reviews_composer_link_loading),
                    color = ComposerTextSecondary,
                    fontSize = 13.sp,
                )
            }
            thumbnailUrl != null -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ComposerSurface),
            ) {
                TappyImage(
                    url = thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            sourceType != null -> Text(
                // Recognized provider but no poster frame (e.g. a login-gated Facebook page).
                text = stringResource(R.string.reviews_composer_link_attached, sourceType),
                color = ComposerTextSecondary,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun ComposerBody(body: String, onBodyChange: (String) -> Unit) {
    Column {
        TextField(
            value = body,
            onValueChange = { if (it.length <= 1000) onBodyChange(it) },
            placeholder = {
                Text(
                    stringResource(R.string.reviews_composer_body_placeholder),
                    color = ComposerTextPlaceholder,
                    fontSize = 15.sp,
                )
            },
            minLines = 4,
            colors = composerTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "${body.length}/1000",
            color = CharCountColor,
            fontSize = 11.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ComposerActionRow(
    icon: ImageVector,
    label: String,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    expandedContent: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.lg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.spacedBy(TappySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ActionRowIcon,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                color = ActionRowIcon,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (isExpanded) {
            expandedContent()
        }
    }
}

@Composable
private fun composerTextFieldColors() = TextFieldDefaults.colors(
    focusedTextColor = ComposerTextPrimary,
    unfocusedTextColor = ComposerTextPrimary,
    cursorColor = ComposerAccent,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ComposerEmptyPreview() {
    ReviewComposerScreen(
        body = "",
        onBodyChange = {},
        rating = 0,
        onRatingChange = {},
        placeName = "",
        onPlaceNameChange = {},
        mediaMode = ComposerMediaMode.Photo,
        onMediaModeChange = {},
        showPlaceInput = false,
        onTogglePlaceInput = {},
        showRating = false,
        onToggleRating = {},
        onBack = {},
        onPost = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ComposerFilledPreview() {
    ReviewComposerScreen(
        body = "Quán cà phê này view đẹp lắm, đồ uống cũng ngon. Recommend mọi người ghé thử!",
        onBodyChange = {},
        rating = 4,
        onRatingChange = {},
        placeName = "The Coffee House",
        onPlaceNameChange = {},
        mediaMode = ComposerMediaMode.Photo,
        onMediaModeChange = {},
        showPlaceInput = true,
        onTogglePlaceInput = {},
        showRating = true,
        onToggleRating = {},
        onBack = {},
        onPost = {},
    )
}

/**
 * The Video lane — web /reviews/new: a picker (MP4/MOV, "mp4 · mov · tối đa 5 phút · 150MB"), the
 * poster while it uploads with a progress line, "Video đã tải lên" when the server confirmed it.
 */
@Composable
private fun ComposerVideoSection(
    preview: String?,
    uploaded: Boolean,
    isUploading: Boolean,
    progress: Int,
    isCompressing: Boolean = false,
    compressProgress: Int = 0,
    onCancelCompress: () -> Unit = {},
    onPick: () -> Unit,
    onRemove: () -> Unit,
    explore: ExploreVideoUi = ExploreVideoUi(),
    onRetryExplore: () -> Unit = {},
    onOpenOverlayEditor: () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, ComposerDivider, RoundedCornerShape(16.dp))
                .clickable(enabled = !isUploading, onClick = onPick)
                .testTag("composer-video-pick"),
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) {
                com.tappyai.core.designsystem.component.TappyImage(url = preview, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Videocam, contentDescription = null, tint = androidx.compose.ui.graphics.Color(0xFF9CA3AF), modifier = Modifier.size(32.dp))
                    Text(stringResource(R.string.reviews_composer_video_pick), color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        Text(stringResource(R.string.reviews_composer_video_hint), color = androidx.compose.ui.graphics.Color(0xFF9CA3AF), fontSize = 12.sp)
        when {
            isCompressing -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reviews_composer_video_compressing, compressProgress), color = androidx.compose.ui.graphics.Color(0xFF93C5FD), fontSize = 13.sp, modifier = Modifier.weight(1f).testTag("composer-video-compressing"))
                Text(stringResource(R.string.reviews_composer_video_compress_cancel), color = androidx.compose.ui.graphics.Color(0xFFFCA5A5), fontSize = 13.sp, modifier = Modifier.clickable(onClick = onCancelCompress).testTag("composer-video-compress-cancel"))
            }
            explore.failure != null -> ExploreFailureRow(explore.failure, onRetryExplore, onPick)
            explore.active -> ExploreStatusRow(explore, onRemove, onOpenOverlayEditor, onRetryExplore)
            isUploading && explore.durationMs != null -> Text(stringResource(R.string.explore_video_sending, progress), color = androidx.compose.ui.graphics.Color(0xFF93C5FD), fontSize = 13.sp)
            isUploading -> Text(stringResource(R.string.reviews_composer_video_uploading) + " " + progress + "%", color = androidx.compose.ui.graphics.Color(0xFF93C5FD), fontSize = 13.sp)
            uploaded -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reviews_composer_video_uploaded), color = androidx.compose.ui.graphics.Color(0xFF6EE7B7), fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.reviews_composer_video_remove), color = androidx.compose.ui.graphics.Color(0xFFFCA5A5), fontSize = 13.sp, modifier = Modifier.clickable(onClick = onRemove))
            }
        }
    }
}
