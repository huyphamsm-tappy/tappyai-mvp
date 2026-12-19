package com.tappyai.app.reviews.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.tappyai.app.notifications.InboxBadgeViewModel
import com.tappyai.app.notifications.UnreadBadge
import com.tappyai.app.R
import com.tappyai.app.safety.SafetyViewModel
import com.tappyai.app.safety.ui.BlockConfirmDialog
import com.tappyai.app.safety.ui.ReportDialog
import com.tappyai.app.safety.ui.UgcTermsDialog
import com.tappyai.app.explore.ExploreV3
import com.tappyai.app.reviews.data.Review
import com.tappyai.app.reviews.data.ReviewFeedType
import androidx.compose.runtime.saveable.listSaver
import com.tappyai.core.designsystem.component.TappyDialog
import com.tappyai.core.designsystem.component.TappyEmptyState
import com.tappyai.core.designsystem.component.TappyErrorState
import com.tappyai.core.designsystem.component.TappyLoadingIndicator
import com.tappyai.core.designsystem.theme.TappySpacing
import kotlinx.coroutines.launch

private val ScreenBackground = Color(0xFF000000)
private val ScreenTextPrimary = Color(0xFFFFFFFF)
private val ScreenIconColor = Color(0xFFFFFFFF)

@Composable
internal fun ReviewsFeedScreen(
    onAuthorClick: (String) -> Unit,
    onCompose: () -> Unit,
    onBack: (() -> Unit)? = null,
    /** The search capsule under the tabs (iOS d48c5ff). Null hides it. */
    onSearch: (() -> Unit)? = null,
    /** Set when another screen asks the feed to switch tab — web parity: the Inbox digest banner
     *  hands off to the Following feed. Applied once, then cleared by the nav host. */
    requestedFeedType: ReviewFeedType? = null,
    /**
     * ✦ Hỏi Tappy: opens Chat pre-filled with the question about the given clip — the native
     * `/chat?q=` bridge the Deals and Home surfaces already use. Null hides the rail action.
     */
    onAskTappy: ((Review) -> Unit)? = null,
    viewModel: ReviewsFeedViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reviews = uiState.reviews
    // The rail's follow badges are reconciled with the server's Following list whenever the feed comes back to the front,
    // because this ViewModel outlives the screen and a follow made elsewhere would otherwise leave "+" / ✓ contradicting it.
    // (The bell is not on this header any more - the shell's bar owns it on the other tabs.)
    LifecycleResumeEffect(Unit) {
        viewModel.syncFollowState()
        onPauseOrDispose { }
    }
    val pagerState = rememberPagerState(pageCount = { reviews.size })

    // The tab pager (iOS parity: a sideways swipe changes the tab, Following / For You / Latest).
    // It is the swipe surface and stays in step with the tab bar: a swipe that settles on a page
    // selects that tab; a tab tap, the empty state's "See For You" or the Inbox hand-off scrolls
    // the pager to the tab. Only the selected tab's page draws the clips (one list in the ViewModel).
    val tabPagerState = rememberPagerState(
        initialPage = FeedTabOrder.indexOf(uiState.feedType).coerceAtLeast(0),
        pageCount = { FeedTabOrder.size },
    )
    LaunchedEffect(tabPagerState) {
        snapshotFlow { tabPagerState.settledPage }.collect { page -> viewModel.onFeedTypeChange(FeedTabOrder[page]) }
    }
    LaunchedEffect(uiState.feedType) {
        val target = FeedTabOrder.indexOf(uiState.feedType)
        if (target >= 0 && tabPagerState.currentPage != target) tabPagerState.animateScrollToPage(target)
        // A new tab starts on its first clip (iOS: activeIndex = 0 on a tab switch).
        if (pagerState.currentPage != 0 && reviews.isEmpty()) pagerState.scrollToPage(0)
    }

    LaunchedEffect(requestedFeedType) {
        requestedFeedType?.let { viewModel.onFeedTypeChange(it) }
    }

    // Immersive Explore (reference "TappyAI — Immersive AI Discovery", 2026-09-13): the video is
    // the canvas, edge to edge under the status bar and under the floating dock; the brand
    // header and the discovery segment FLOAT over it at the top. The pager fills the whole box;
    // each card keeps ExploreV3.DockClearance free at the bottom for the dock.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ExploreV3.Background),
    ) {
        HorizontalPager(
            state = tabPagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 0,
        ) { tabPage ->
          Box(modifier = Modifier.fillMaxSize()) {
            // The neighbour pages are the black canvas while a swipe is in flight; the selected
            // tab's page holds its list, loading, error or empty state.
            if (FeedTabOrder[tabPage] == uiState.feedType) when {
                uiState.isInitialLoading && reviews.isEmpty() -> {
                    TappyLoadingIndicator(modifier = Modifier.align(Alignment.Center))
                }
                uiState.error != null && reviews.isEmpty() -> {
                    TappyErrorState(
                        title = stringResource(R.string.reviews_feed_error_title),
                        message = uiState.error,
                        retryText = stringResource(R.string.common_try_again),
                        onRetry = { viewModel.refresh() },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                reviews.isEmpty() -> {
                    FeedEmptyState(
                        feedType = uiState.feedType,
                        onSeeForYou = { viewModel.onFeedTypeChange(ReviewFeedType.ForYou) },
                        onCompose = onCompose,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                else -> {
                    // The pager, card, audio default, comment sheet and analytics — shared with the
                    // profile clip pager (ReviewClipPager.kt); moved there unchanged.
                    ReviewClipPager(
                        reviews = reviews,
                        pagerState = pagerState,
                        currentUserId = uiState.currentUserId,
                        viewModel = viewModel,
                        onAuthorClick = onAuthorClick,
                        onAskTappy = onAskTappy,
                        // iOS: the page sits above the system tab bar, so nothing extra is kept free; the clip's speaker goes under the tabs and search bar.
                        soundTopOffset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 100.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
          }
        }
        // The floating chrome, drawn last so it sits over the clip.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding(),
        ) {
            FeedTopBar(
                onBack = onBack,
                onCompose = onCompose,
                selected = uiState.feedType,
                onSelect = viewModel::onFeedTypeChange,
                onSearch = onSearch,
            )
        }
    }
}

/**
 * A profile's clips as a full-height vertical pager — web parity `ClipViewer({ posts, startIndex })`
 * (reviews/ProfileTab.tsx), reached from the Self Profile and Author Profile grids
 * (`ReviewsRoute.ProfileClips`). Before this a grid tile opened `ReviewsRoute.Detail`, a single
 * clip with no way to the next one but Back (UAT 2026-09-13).
 *
 * The rows are the profile's own — [ReviewsFeedViewModel] reads [ReviewsFeedSource.Profile] from
 * the route and calls the grid's endpoint (`getMine()` / `getFeed(userId=…)`), never the discovery
 * feed — and the pager is [ReviewClipPager], the feed's own block, so card, player, sound, rail,
 * comment sheet and analytics are exactly the feed's. The pager is composed only once the list
 * has loaded, with `initialPage` = the tapped clip's row (or 0 when that clip is gone), so the
 * tapped clip is the first thing on screen and no watch is recorded for a clip never shown.
 */
@Composable
internal fun ProfileClipsScreen(
    startReviewId: String,
    onAuthorClick: (String) -> Unit,
    onBack: () -> Unit,
    onAskTappy: ((Review) -> Unit)? = null,
    viewModel: ReviewsFeedViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reviews = uiState.reviews

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground),
    ) {
        ScreenHeader(
            title = stringResource(
                when (viewModel.source) {
                    ReviewsFeedSource.Liked -> R.string.profile_v3_tab_liked
                    ReviewsFeedSource.Shared -> R.string.profile_v3_tab_shared
                    else -> if (viewModel.source == ReviewsFeedSource.Saved) R.string.reviews_self_tab_saved else R.string.reviews_profile_stat_posts
                },
            ),
            onBack = onBack,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(ScreenBackground),
        ) {
            when {
                uiState.isInitialLoading && reviews.isEmpty() -> {
                    TappyLoadingIndicator(modifier = Modifier.align(Alignment.Center))
                }
                uiState.error != null && reviews.isEmpty() -> {
                    TappyErrorState(
                        title = stringResource(R.string.reviews_feed_error_title),
                        message = uiState.error,
                        retryText = stringResource(R.string.common_try_again),
                        onRetry = { viewModel.refresh() },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                reviews.isEmpty() -> {
                    TappyEmptyState(
                        icon = Icons.Filled.RateReview,
                        title = stringResource(R.string.reviews_detail_unavailable_title),
                        message = stringResource(R.string.reviews_detail_unavailable_message),
                    )
                }
                else -> {
                    // The list is here: start on the tapped clip. `rememberPagerState` is saveable,
                    // so a later change of `initialPage` (never expected) would not move it.
                    val pagerState = rememberPagerState(
                        initialPage = initialPageFor(reviews, startReviewId),
                        pageCount = { reviews.size },
                    )
                    ReviewClipPager(
                        reviews = reviews,
                        pagerState = pagerState,
                        currentUserId = uiState.currentUserId,
                        viewModel = viewModel,
                        onAuthorClick = onAuthorClick,
                        onAskTappy = onAskTappy,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * The discovery segment of the reference design: a centered floating pill — translucent
 * near-black, thin light border — holding exactly the three real feeds, the selected one drawn
 * as the indigo pill with white text. Same [ReviewFeedType]s, same `onSelect`, same backend
 * queries behind each as before; only the dress changed.
 *
 * Three segments, not five: `Food` / `Travel` / `Life` would need a category filter the feed
 * endpoint does not have, so they are not drawn rather than wired to a fake query.
 */
@Composable
private fun FeedTabs(
    selected: ReviewFeedType,
    onSelect: (ReviewFeedType) -> Unit,
    modifier: Modifier = Modifier,
) {
    // iOS parity: plain text tabs in the order Following / For You / Latest, the selected one
    // white with a 30x2 underline, the others muted; the pager below moves with a sideways swipe.
    Row(
        modifier = modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FeedTabOrder.forEach { type ->
            FeedTab(
                label = stringResource(
                    when (type) {
                        ReviewFeedType.Following -> R.string.reviews_tab_following
                        ReviewFeedType.ForYou -> R.string.reviews_tab_for_you
                        ReviewFeedType.Latest -> R.string.reviews_tab_latest
                    },
                ),
                selected = selected == type,
                onClick = { onSelect(type) },
            )
        }
    }
}

/** Left-to-right order of the Explore tabs — the iOS `FeedTab.allCases`; the tab pager's pages. */
internal val FeedTabOrder = listOf(ReviewFeedType.Following, ReviewFeedType.ForYou, ReviewFeedType.Latest)

@Composable
private fun FeedTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(if (selected) ExploreV3.OnSurface else ExploreV3.OnVideoMuted, label = "tab-color")
    Column(
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            style = LocalTextStyle.current.copy(shadow = Shadow(color = Color(0x99000000), offset = Offset(0f, 1f), blurRadius = 6f)),
        )
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .width(30.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (selected) ExploreV3.OnSurface else Color.Transparent),
        )
    }
}

/** Feed empty state, tab-specific to match the web: Following → "not following" + See For You;
 *  Latest → no posts + See For You; For You → no posts + Post now. */
@Composable
private fun FeedEmptyState(
    feedType: ReviewFeedType,
    onSeeForYou: () -> Unit,
    onCompose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (feedType) {
        ReviewFeedType.Following -> TappyEmptyState(
            icon = Icons.Filled.Group,
            title = stringResource(R.string.reviews_feed_empty_following),
            actionText = stringResource(R.string.reviews_feed_see_for_you),
            onAction = onSeeForYou,
            modifier = modifier,
        )
        ReviewFeedType.Latest -> TappyEmptyState(
            icon = Icons.Filled.RateReview,
            title = stringResource(R.string.reviews_feed_empty_title),
            actionText = stringResource(R.string.reviews_feed_see_for_you),
            onAction = onSeeForYou,
            modifier = modifier,
        )
        ReviewFeedType.ForYou -> TappyEmptyState(
            icon = Icons.Filled.RateReview,
            title = stringResource(R.string.reviews_feed_empty_title),
            actionText = stringResource(R.string.reviews_feed_post_now),
            onAction = onCompose,
            modifier = modifier,
        )
    }
}

/**
 * The floating brand header of the reference design: the TAPPYAI wordmark with the ✦ spark and
 * the "Discover something better" tagline on the left; three glass circles — search, bell,
 * profile — on the right. It floats over the clip (no opaque bar), below the status bar.
 *
 * The "+" is Create Post (owner ruling 2026-09-13: the header keeps its own "+", distinct from the
 * rail avatar's follow badge). No unread dot on the bell: there is no unread state anywhere in the
 * Android app, so none is drawn.
 *
 * The person button opens the user's OWN profile inside Explore (`SelfProfile`); a post's
 * avatar and handle keep opening the AUTHOR's profile.
 */
@Composable
private fun FeedTopBar(
    onBack: (() -> Unit)?,
    onCompose: () -> Unit,
    selected: ReviewFeedType,
    onSelect: (ReviewFeedType) -> Unit,
    onSearch: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // iOS `ReviewsFeedView` (feedTabs, 0778a7e): the search bar sits ABOVE the three text tabs (owner 2/12); the 38dp "+" is in the
    // top row beside it, and the search bar stops short of it. No logo, no bell, no profile button (owner 30/11).
    Column(modifier = modifier.fillMaxWidth()) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // The search bar on the screen itself - a 36 dp capsule, black 35 % with a white 25 % hairline; its end stops before the "+" (38 dp + 8 dp).
            if (onSearch != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 46.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
                        .clickable(onClickLabel = stringResource(R.string.reviews_search_label), onClick = onSearch)
                        .padding(horizontal = 14.dp),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.reviews_feed_search_hint), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1)
                }
            }
            Box(modifier = Modifier.fillMaxWidth().padding(top = if (onSearch != null) 4.dp else 0.dp)) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = ScreenIconColor)
                    }
                }
                FeedTabs(selected = selected, onSelect = onSelect, modifier = Modifier.align(Alignment.Center))
            }
        }
        // Create Post - opens the composer, as before.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(38.dp)
                .clip(CircleShape)
                .background(ExploreV3.Purple)
                .clickable(onClickLabel = stringResource(R.string.reviews_tab_compose), onClick = onCompose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
    }
}

/**
 * The dimensional TappyAI wordmark of the approved branding — "Tappy" white, "AI" brand blue.
 *
 * 🚨 There is no official standalone wordmark asset in the repository (the only wordmarks are
 * baked into the full lockups `public/branding/otter-logo.png` / `drawable/tappyai_logo.png`,
 * which must not be cropped — docs/branding/LOGO_MIGRATION_PLAN.md), so the depth is drawn here:
 * a short extrusion of darker layers stepping down behind the top face, a slightly lighter face,
 * and one soft contact shadow underneath. A layered build, not a drop shadow. Swap for the
 * official wordmark asset the moment Design supplies one.
 */
@Composable
private fun BrandWordmark3D() {
    val tappy = stringResource(R.string.home_v3_brand_tappy)
    val ai = stringResource(R.string.home_v3_brand_ai)
    val style = LocalTextStyle.current.copy(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold)
    val layers = 7
    Box {
        // The extrusion: the same glyphs stepped down-and-right seven times, darker the deeper —
        // the letters' sides, lit from the upper left. The deepest layer also throws the soft
        // contact shadow that lifts the whole mark off the video.
        for (i in layers downTo 1) {
            val t = i / layers.toFloat()
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = lerp(WordmarkTappySideNear, WordmarkTappySideFar, t))) { append(tappy) }
                    withStyle(SpanStyle(color = lerp(WordmarkAiSideNear, WordmarkAiSideFar, t))) { append(ai) }
                },
                style = if (i == layers) style.copy(shadow = Shadow(color = Color(0xCC000000), offset = Offset(2f, 8f), blurRadius = 12f)) else style,
                modifier = Modifier.offset(x = (i * 0.45f).dp, y = (i * 0.85f).dp),
            )
        }
        // A thin bright rim just above the face — the lit top edge of each letter.
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White)) { append(tappy) }
                withStyle(SpanStyle(color = WordmarkAiRim)) { append(ai) }
            },
            style = style,
            modifier = Modifier.offset(y = (-0.7f).dp),
        )
        // The face: a top-to-bottom sheen (bright at the top, a touch cooler at the base), which
        // is what makes the letters read as a solid, polished slab rather than flat type.
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(brush = Brush.verticalGradient(listOf(Color.White, WordmarkTappyFaceBase)))) { append(tappy) }
                withStyle(SpanStyle(brush = Brush.verticalGradient(listOf(WordmarkAiFaceTop, WordmarkAiFaceBase)))) { append(ai) }
            },
            style = style,
        )
    }
}

private val WordmarkTappyFaceBase = Color(0xFFD6DDF0)
private val WordmarkTappySideNear = Color(0xFFAEB8D6)
private val WordmarkTappySideFar = Color(0xFF3F4A68)
private val WordmarkAiRim = Color(0xFF9CCBFF)
private val WordmarkAiFaceTop = Color(0xFF5FAEFF)
private val WordmarkAiFaceBase = Color(0xFF1877E8)
private val WordmarkAiSideNear = Color(0xFF0F5CB8)
private val WordmarkAiSideFar = Color(0xFF052A58)

/** A 48dp glass circle over the video — translucent near-black, thin light border, white glyph. */
@Composable
private fun ExploreHeaderAction(
    onClick: () -> Unit,
    contentDescription: String,
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(ExploreV3.Glass)
            .border(1.dp, ExploreV3.GlassBorder, CircleShape)
            .clickable(onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
internal fun ReviewDetailScreen(
    reviewId: String,
    onAvatarClick: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: ReviewDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(reviewId) { viewModel.load(reviewId) }
    val context = LocalContext.current
    // Share opens the approved sheet (sample #6, variant post) — see ReviewShareSheetHost.
    var shareSheetFor by remember { mutableStateOf<Review?>(null) }
    shareSheetFor?.let { r -> ReviewShareSheetHost(r, onDismiss = { shareSheetFor = null }) }
    val nowMillis = System.currentTimeMillis()
    val review = uiState.review
    // Id of the comment whose emoji picker is open (only one at a time), or null.
    var reactionPickerFor by rememberSaveable { mutableStateOf<String?>(null) }
    // The like list (the count's tap), as on the pager.
    var likesFor by rememberSaveable { mutableStateOf<String?>(null) }
    likesFor?.let { id -> ReviewLikeListSheet(reviewId = id, onDismiss = { likesFor = null }) }
    // Report the post (production route) or one of its comments (Phase 8, only while the server has it).
    val safetyFlags by viewModel.safetyFlags.collectAsStateWithLifecycle()
    var reportPostFor by remember { mutableStateOf<String?>(null) }
    var reportCommentFor by remember { mutableStateOf<String?>(null) }
    // Block the author (only while the server says it supports blocking — `/api/config` → p8.userBlocks), as on the feed pager's menu.
    var blockFor by remember { mutableStateOf<Review?>(null) }
    val blockScope = rememberCoroutineScope()
    blockFor?.let { r ->
        BlockConfirmDialog(
            name = r.profiles?.fullName,
            onConfirm = {
                blockFor = null
                blockScope.launch {
                    val ok = viewModel.blockAuthor(r.userId)
                    Toast.makeText(context, context.getString(if (ok) R.string.safety_block_done else R.string.safety_block_failed), Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { blockFor = null },
        )
    }
    reportPostFor?.let { id ->
        ReportDialog(
            title = stringResource(R.string.safety_report_post_title),
            onSubmit = { reason -> viewModel.reportReview(id, reason) },
            onFiled = {},
            onDismiss = { reportPostFor = null },
        )
    }
    reportCommentFor?.let { id ->
        ReportDialog(
            title = stringResource(R.string.safety_report_comment_title),
            onSubmit = { reason -> viewModel.reportComment(id, reason) },
            onFiled = {},
            onDismiss = { reportCommentFor = null },
        )
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is DetailEvent.CommentFailed ->
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground)
            // 🚨 Without this the comment composer is unusable. MainActivity declares
            // `adjustResize` and calls `enableEdgeToEdge()`, which is a deliberate pair: the window
            // does NOT pan, and each screen consumes the IME inset itself so it is subtracted
            // exactly once (see ImeInsetContractTest). ChatScreen does that; this screen never did,
            // so opening the keyboard left the composer where it was — measured on SM-A127F at
            // y=1418..1465 with the IME top at y≈930, i.e. entirely behind the keyboard. The user
            // could not see what they were typing and could not reach Send.
            //
            // It belongs on the Column rather than on the input bar: the Column shrinks, so the
            // LazyColumn above gives up the height instead and the comments stay scrollable. The
            // shell already hides the bottom nav while the IME is up, so there is nothing to
            // overlap once the composer moves.
            .imePadding(),
    ) {
        ScreenHeader(title = stringResource(R.string.reviews_detail_title), onBack = onBack)
        if (review == null) {
            if (uiState.isLoadingReview) {
                TappyLoadingIndicator(modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = TappySpacing.xxl))
            } else {
                TappyEmptyState(
                    icon = Icons.Filled.RateReview,
                    title = stringResource(R.string.reviews_detail_unavailable_title),
                    message = stringResource(R.string.reviews_detail_unavailable_message),
                )
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                item(key = "review-card") {
                    // The card must have a BOUNDED height here: ReviewCard fills its parent, but a
                    // LazyColumn measures items with unbounded height, so `fillMaxSize` collapsed the
                    // media surface to 0px (black) while the overlays — which have intrinsic size —
                    // still drew. A 9:16 box (the clip's shape, as in the feed) gives the media real
                    // bounds so the video/photo actually renders, and comments scroll below it.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(9f / 16f),
                    ) {
                        ReviewCard(
                            review = review,
                            isMe = false,
                            // The detail shows a single clip that is always on-screen, so it must be
                            // the active one — without this the upload-video surface stays paused
                            // (plays only when `active`), i.e. the clip never plays here.
                            active = true,
                            audioUnlocked = true,
                            onLike = { viewModel.toggleLike() },
                            onOpenLikes = { likesFor = review.id },
                            onSave = { viewModel.toggleSave() },
                            onComment = {},
                            onShare = { shareSheetFor = review },
                            onAvatarClick = { onAvatarClick(review.userId) },
                            onDelete = {},
                            onHide = {},
                            onReport = if (review.userId == uiState.currentUserId) null else ({ reportPostFor = review.id }),
                            onBlockAuthor = if (review.userId != uiState.currentUserId && uiState.currentUserId != null && safetyFlags.userBlocks) ({ blockFor = review }) else null,
                        )
                    }
                }
                reviewCommentItems(
                    viewerOwnsPost = uiState.currentUserId != null && uiState.review?.userId == uiState.currentUserId,
                    onToggleCommentHidden = viewModel::setCommentHidden,
                    onReportComment = if (safetyFlags.reports) ({ id -> reportCommentFor = id }) else null,
                    comments = uiState.comments,
                    nowMillis = nowMillis,
                    currentUserId = uiState.currentUserId,
                    reactionPickerFor = reactionPickerFor,
                    onDeleteComment = viewModel::deleteComment,
                    onReply = { comment ->
                        reactionPickerFor = null
                        viewModel.startReply(comment)
                    },
                    onToggleReactionPicker = { id -> reactionPickerFor = if (reactionPickerFor == id) null else id },
                    onReact = { id, key ->
                        reactionPickerFor = null
                        viewModel.toggleReaction(id, key)
                    },
                )
            }
            ReviewCommentInputBar(
                isPosting = uiState.isPostingComment,
                onSend = viewModel::postComment,
                replyingToName = uiState.replyingTo?.profiles?.fullName
                    ?: uiState.replyingTo?.let { stringResource(R.string.reviews_comment_default_user) },
                onCancelReply = viewModel::cancelReply,
            )
        }
    }
}

/**
 * Runs [onResume] on every ON_RESUME *after* the first (each screen's initial load already covers
 * the first), so a profile's clip grid reflows after a clip is deleted or hidden elsewhere without
 * the user manually retrying. Shared by [ReviewProfileScreen] and SelfProfileScreen; mirrors the
 * MyReviews resume-reload pattern.
 */
@Composable
internal fun ReloadOnResume(onResume: () -> Unit) {
    val current = rememberUpdatedState(onResume)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var isFirstResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (isFirstResume) isFirstResume = false else current.value()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
internal fun ReviewSearchScreen(
    onResultClick: (Review) -> Unit,
    onBack: () -> Unit,
    onUserClick: (String) -> Unit = {},
    viewModel: ReviewSearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground),
    ) {
        ScreenHeader(title = stringResource(R.string.reviews_search_label), onBack = onBack)
        ReviewSearchBar(
            query = uiState.query,
            onQueryChange = viewModel::onQueryChange,
            modifier = Modifier.padding(horizontal = TappySpacing.xl, vertical = TappySpacing.md),
        )
        ReviewSearchModeTabs(selected = uiState.mode, onSelect = viewModel::onModeChange)
        when {
            uiState.isSearching -> {
                TappyLoadingIndicator()
            }
            uiState.error != null -> {
                TappyErrorState(
                    title = stringResource(R.string.reviews_search_error_title),
                    message = uiState.error,
                    retryText = null,
                    onRetry = null,
                )
            }
            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    when (uiState.mode) {
                        ReviewSearchMode.Reviews -> reviewSearchItems(results = uiState.results, onResultClick = onResultClick)
                        ReviewSearchMode.Users -> userSearchItems(
                            users = uiState.userResults,
                            onUserClick = onUserClick,
                            onFollowToggle = viewModel::toggleFollow,
                        )
                    }
                }
            }
        }
    }
}

/** Review photo cap — same value the composer screen and ViewModel enforce (backend caps at 6). */
private const val MAX_COMPOSER_PHOTOS = 6

/**
 * Keeps the safety-gate notice across rotation and process death.
 *
 * Worth the eight lines: the notice is delivered exactly once, as a one-shot event. If the
 * activity is recreated while the dialog is up, an unsaved value would leave the author with a
 * post they were never told was held — and no way to ever be told, because the event has already
 * been consumed.
 */
private val ComposerHeldNoticeSaver = listSaver<ComposerEvent.Held?, Any>(
    save = { it?.let { n -> listOf(n.title, n.detail, n.assertsViolation) } ?: emptyList() },
    restore = {
        if (it.size < 3) null
        else ComposerEvent.Held(it[0] as String, it[1] as String, it[2] as Boolean)
    },
)

@Composable
internal fun ReviewComposerHost(
    onBack: () -> Unit,
    viewModel: ReviewComposerViewModel = hiltViewModel(),
    safetyViewModel: SafetyViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // The community rules are agreed once, before the first post or clip (Play's UGC policy); the
    // choice is remembered on the device and asked again only if the rules' version changes.
    var showTerms by rememberSaveable { mutableStateOf(false) }
    // Text typed on the clip that never reached the server (editor closed without saving, or the save failed) blocks the post
    // (web `video.overlay.unsavedBlocksPost`). The editor dialog shares this composition's ViewModel store, so this is its state.
    val overlayVm: com.tappyai.app.reviews.video.overlay.OverlayEditorViewModel = hiltViewModel()
    val overlayState by overlayVm.state.collectAsStateWithLifecycle()
    var overlayBlocked by rememberSaveable { mutableStateOf(false) }
    // System photo picker (no runtime permission). Multi-select capped at the review photo limit;
    // the ViewModel additionally trims to the remaining slots and enforces per-file size/type.
    val pickPhotos = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_COMPOSER_PHOTOS),
    ) { uris -> viewModel.onPhotosPicked(uris) }
    val pickVideo = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let(viewModel::onVideoPicked) }
    // rememberSaveable so a multi-paragraph draft (body/rating/place + the disclosure toggles)
    // survives rotation and process-death — with plain remember the user silently lost the entire
    // review they were writing on any config change. ComposerMediaMode is a plain enum (Serializable),
    // which rememberSaveable's default saver persists via the Bundle without a custom Saver.
    var body by rememberSaveable { mutableStateOf("") }
    var rating by rememberSaveable { mutableStateOf(0) }
    // Seeded from the route when reached via a booking's Review button, so the user doesn't retype
    // the venue they just visited; still freely editable, and empty for a normal compose.
    var placeName by rememberSaveable { mutableStateOf(viewModel.prefilledPlaceName.orEmpty()) }
    var mediaMode by rememberSaveable { mutableStateOf(ComposerMediaMode.Photo) }
    // Expanded up-front for a booking review so the pre-filled venue is visible rather than hidden
    // behind a collapsed disclosure.
    var showPlaceInput by rememberSaveable { mutableStateOf(viewModel.prefilledPlaceName != null) }
    var showRating by rememberSaveable { mutableStateOf(false) }
    // The safety gate's outcome when it did not publish. A dialog rather than a Toast, and
    // deliberately: a Toast is dismissible by looking away, and this is the only moment the author
    // is told their post is not public. The web gives this its own screen for the same reason.
    var heldNotice by rememberSaveable(stateSaver = ComposerHeldNoticeSaver) {
        mutableStateOf<ComposerEvent.Held?>(null)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ComposerEvent.Posted -> {
                    // Not stringResource() — this runs inside LaunchedEffect's suspend lambda, not a
                    // @Composable context; context.getString() resolves the same localized resource.
                    Toast.makeText(context, context.getString(R.string.reviews_composer_posted_toast), Toast.LENGTH_SHORT).show()
                    onBack()
                }
                // 🚨 No success Toast and no immediate onBack(). The post was stored but is not
                // public, and both of those would tell the author it went live.
                is ComposerEvent.Held -> heldNotice = event
                is ComposerEvent.Failed -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // Explore video: polling the picked clip's status stops whenever the screen leaves the foreground and resumes on return.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.startPolling()
                Lifecycle.Event.ON_STOP -> viewModel.stopPolling()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); viewModel.stopPolling() }
    }
    var showOverlayEditor by rememberSaveable { mutableStateOf(false) }
    val explore = uiState.explore
    if (explore.needsConsent) {
        // Clip-conditions gate (403 video_consent_required). Declining records nothing and posts nothing.
        TappyDialog(
            title = stringResource(R.string.explore_video_consent_title),
            message = stringResource(R.string.explore_video_consent_body),
            confirmText = stringResource(R.string.explore_video_consent_accept),
            onConfirm = viewModel::onVideoConsentAccepted,
            onDismiss = viewModel::onVideoConsentDeclined,
            dismissText = stringResource(R.string.explore_video_consent_decline),
        )
    }
    if (showOverlayEditor && explore.assetId != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showOverlayEditor = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            OverlayEditorHost(
                assetId = explore.assetId,
                posterUri = uiState.videoPreview,
                durationMs = explore.durationMs ?: 0L,
                onClose = { showOverlayEditor = false },
            )
        }
    }

    heldNotice?.let { notice ->
        TappyDialog(
            // Server text, rendered verbatim and already in the app's language. Nothing here
            // re-words it, and nothing here decides what it means.
            title = notice.title,
            message = notice.detail,
            confirmText = stringResource(R.string.reviews_moderation_acknowledge),
            onConfirm = { heldNotice = null; onBack() },
            onDismiss = { heldNotice = null; onBack() },
            // No "Cancel": there is nothing to cancel. The post is already stored and already
            // held, so a two-button dialog would imply a choice the author does not have.
            dismissText = null,
        )
    }

    if (overlayBlocked) {
        TappyDialog(
            title = stringResource(R.string.explore_video_overlay_title),
            message = stringResource(R.string.explore_video_overlay_unsaved_blocks_post),
            confirmText = stringResource(R.string.reviews_moderation_acknowledge),
            onConfirm = { overlayBlocked = false },
            onDismiss = { overlayBlocked = false },
            dismissText = null,
        )
    }

    if (showTerms) {
        UgcTermsDialog(
            onAgree = {
                safetyViewModel.acceptTerms()
                showTerms = false
                viewModel.submit(body = body, rating = rating, placeName = placeName, mode = mediaMode)
            },
            onDismiss = { showTerms = false },
        )
    }

    ReviewComposerScreen(
        body = body,
        onBodyChange = { body = it },
        rating = rating,
        onRatingChange = { rating = it },
        placeName = placeName,
        onPlaceNameChange = { placeName = it },
        mediaMode = mediaMode,
        onMediaModeChange = { mediaMode = it },
        showPlaceInput = showPlaceInput,
        onTogglePlaceInput = { showPlaceInput = !showPlaceInput },
        showRating = showRating,
        onToggleRating = { showRating = !showRating },
        onBack = onBack,
        onPost = {
            if (com.tappyai.app.reviews.video.overlay.overlayBlocksPost(mediaMode == ComposerMediaMode.Video, explore.assetId, overlayState.dirty)) overlayBlocked = true
            else if (safetyViewModel.termsAccepted) viewModel.submit(body = body, rating = rating, placeName = placeName, mode = mediaMode)
            else showTerms = true
        },
        photoUrls = uiState.photoUrls,
        isUploadingPhoto = uiState.isUploadingPhoto,
        onPickPhotos = {
            pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onRemovePhoto = viewModel::onRemovePhoto,
        linkUrl = uiState.linkUrl,
        onLinkUrlChange = viewModel::onLinkUrlChanged,
        linkSourceType = uiState.linkSourceType,
        linkThumbnailUrl = uiState.linkThumbnailUrl,
        isFetchingLinkMeta = uiState.isFetchingLinkMeta,
        videoPreview = uiState.videoPreview ?: uiState.video?.thumbnail,
        hasVideo = uiState.video != null,
        isUploadingVideo = uiState.isUploadingVideo,
        videoProgress = uiState.videoProgress,
        isCompressingVideo = uiState.isCompressingVideo,
        compressProgress = uiState.compressProgress,
        onCancelCompress = viewModel::onCancelCompress,
        onPickVideo = { pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
        onRemoveVideo = viewModel::onRemoveVideo,
        explore = explore,
        onRetryExplore = viewModel::onRetryExploreUpload,
        onOpenOverlayEditor = { showOverlayEditor = true },
    )
}

/** The editor inside its full-screen dialog (the dialog has its own window, so it paints its own background). */
@Composable
private fun OverlayEditorHost(assetId: String, posterUri: String?, durationMs: Long, onClose: () -> Unit) {
    com.tappyai.app.reviews.video.overlay.OverlayEditorScreen(assetId = assetId, posterUri = posterUri, durationMs = durationMs, onClose = onClose)
}

@Composable
private fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = ScreenIconColor)
        }
        Text(
            text = title,
            color = ScreenTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
