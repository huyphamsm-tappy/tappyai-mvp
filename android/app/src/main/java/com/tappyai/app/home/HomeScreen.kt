package com.tappyai.app.home

import com.tappyai.app.ProductFlags

import androidx.compose.ui.draw.drawBehind
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tappyai.app.R
import com.tappyai.app.history.Conversation
import com.tappyai.app.reviews.data.Review
import com.tappyai.app.history.emojiForCategory
import com.tappyai.app.history.formatRelativeTime
import com.tappyai.core.common.UiState
import com.tappyai.core.designsystem.component.TappyAvatar
import com.tappyai.core.designsystem.component.TappyAvatarSize
import com.tappyai.core.designsystem.component.TappyCard
import com.tappyai.core.designsystem.component.TappyEmptyState
import com.tappyai.core.designsystem.component.TappyImage
import com.tappyai.core.designsystem.component.TappyLoadingIndicator
import com.tappyai.core.designsystem.theme.TappyContainers
import com.tappyai.core.designsystem.theme.TappyShapes
import com.tappyai.core.designsystem.theme.TappySpacing
import kotlinx.coroutines.delay

/**
 * The Home tab's launchpad (Phase 1C.1 — full UI skeleton, no network, no cross-feature
 * business logic). Mirrors the web Home's structure at MVP fidelity, but every data-driven
 * section renders its **real** state off [HomeViewModel] (currently [UiState.Empty]) rather than
 * mock content — so later phases only connect data. Navigation targets are honest too: tiles
 * that map to an existing shell tab switch to it via [onNavigateToTab]; features with no screen
 * yet surface a "coming soon" message instead of a dead link.
 *
 * Lives in `:app` (not a `features:home` module) per the approved Phase 1C.1 decision — the
 * shell and its tab content are composition-root concerns until real feature modules exist.
 */
@Composable
fun HomeScreen(
    onNavigateToTab: (HomeTab) -> Unit,
    onOpenChatWithCategory: (String) -> Unit,
    onOpenChatWithPrefill: (String) -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenTranslate: () -> Unit,
    onOpenCurrency: () -> Unit,
    onOpenDeals: () -> Unit,
    onOpenGames: () -> Unit,
    onOpenScan: () -> Unit,
    onOpenScamShield: () -> Unit,
    onOpenVietWriter: () -> Unit,
    onOpenTappyTogether: () -> Unit,
    onOpenSplitBill: () -> Unit,
    /** The Smart Tools catalogue page (web `/tools`) — the section's "Xem tất cả". */
    onOpenSmartTools: () -> Unit = {},
    /** The ask box's "+ → Deep Research": Chat, the next question set to Deep Research. */
    onOpenChatDeep: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val recentActivity by viewModel.recentActivityState.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    // The hero heading is the EXISTING time-of-day engine ([HomeGreeting] through
    // [HomeViewModel.greeting]): 7 local-time slots × weekday/weekend × day-of-month rotation, the
    // same text the web computes for the same day. Read on each composition (no timer), in the
    // language the resolved resources chose — the pre-V3 contract, restored 2026-09-14 after the
    // regression audit (the V3 rebuild had replaced it with a static line). The V3 name line rides
    // above it — see [heroGreeting].
    val engineGreeting = viewModel.greeting(booleanResource(R.bool.resources_are_english))
    val resources = LocalContext.current.resources
    val hero = heroGreeting(
        engineGreeting,
        userName,
        named = { name -> resources.getString(R.string.home_v3_greeting_named, name) },
        generic = { resources.getString(R.string.home_v3_greeting_generic) },
    )

    // The whole Home surface renders in the V3 palette, in whichever appearance the system asks
    // for — see [V3HomeTheme] for why this is a scoped override rather than a theme change.
    V3HomeTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeV3.Background)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = TappyContainers.content)
                    .fillMaxWidth()
                    // iOS `HomeView`: 20 on the sides, 16 above and below, sections 28 apart.
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                // ── PRIMARY AI BLOCK ──────────────────────────────────────────────────────
                // Header (drawn by the shell) -> hero -> ask box, 20 apart (iOS).
                Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.xxl)) {
                    V3HeroSection(hero = hero)
                    V3AskBar(
                        onSend = onOpenChatWithPrefill,
                        onAttach = { onNavigateToTab(HomeTab.Chat) },
                        onDeepResearch = onOpenChatDeep,
                    )
                }
                // ── SMART TOOLS ───────────────────────────────────────────────────────────
                // Owner's pick on iOS 2026-11-28, followed here: ask box → Smart Tools → "Hỏi Tappy
                // thử" → "Tiếp tục" (the web puts "Hỏi Tappy thử" first; iOS HomeView, 29/11, is unchanged).
                SmartToolsSection(
                    onOpenScan = onOpenScan,
                    onOpenScamShield = onOpenScamShield,
                    onOpenVietWriter = onOpenVietWriter,
                    onOpenTranslate = onOpenTranslate,
                    onOpenSplitBill = onOpenSplitBill,
                    onOpenCurrency = onOpenCurrency,
                    onOpenTappyTogether = onOpenTappyTogether,
                    onOpenSmartTools = onOpenSmartTools,
                )
                // 29/11 (iOS, owner "Home = the web's Home"): the discovery banner, the Scam Shield
                // section (reachable from Smart Tools), the community videos and the category row are
                // no longer drawn on Home. Their composables stay below, as the iOS views do.
                // 03/12 (owner): the five "Gợi ý cho bạn / Hỏi Tappy thử" cards are gone from Home. HIDDEN, NOT DELETED (see ProductFlags.SHOW_HOME_SUGGESTIONS).
                if (ProductFlags.SHOW_HOME_SUGGESTIONS) SuggestionsSection(onOpenChatWithPrefill = onOpenChatWithPrefill)
                RecentActivitySection(state = recentActivity, onOpenConversation = onOpenConversation)
            }
        }
    }
}

// Web hero palette (tailwind primary-500/600, accent-500/300 — the exact hero gradient stops).
private val HeroPrimary500 = Color(0xFF007AFF)
private val HeroPrimary600 = Color(0xFF0062CC)
private val HeroAccent500 = Color(0xFFFF9500)
private val HeroAccent300 = Color(0xFFFFBD66)
private val Primary400 = Color(0xFF3391FF)

/**
 * The V3 welcome hero (front-page redesign 2026-09-14, from the owner's approved mockup).
 *
 *   Hi Huy! 👋                          ┌──────────┐   the welcome line is the anchor; under it the
 *   Cơm trưa chưa?                      │  mascot  │   time-of-day engine's two lines, verbatim —
 *   Hỏi Tappy trước khi Google nha 😄   │  + glow  │   Tappy greeting and keeping company, not a
 *                                       └──────────┘   dashboard header
 *
 * No card, no border: the mascot sits on the page ground over a soft radial glow with a few
 * sparkles, to the right of the copy and never over it. [hero] comes from [heroGreeting]: the V3
 * welcome ("Hi {name}! 👋" for a known name, the guest line otherwise), then the engine's first
 * line as the contextual title and its second as the supporting line — the dynamic heading
 * restored 2026-09-14 (regression audit), in the mockup's hierarchy (welcome 28sp › title 20sp ›
 * supporting 15sp) rather than as a 30sp headline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun V3HeroSection(hero: HeroGreeting) {
    // The copy column (welcome › title › supporting › status pills) sets the hero's height; the
    // mascot is drawn over it in an unbounded 0dp-high slot, so a short greeting never leaves a
    // dead band under the copy and a long one never collides with the mascot's feet.
    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 212.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .height(0.dp)
                .wrapContentHeight(unbounded = true, align = Alignment.Top),
        ) {
            // iOS `HomeGreetingSection`: a 200dp mascot over a 300dp glow, nudged (40, -10) off the corner.
            Box(modifier = Modifier.size(width = 200.dp, height = 212.dp).offset(x = 40.dp, y = (-10).dp)) {
                // Radial AI glow behind the mascot. A real radial gradient rather than a blurred
                // circle: Modifier.blur clips to its own layer bounds, which drew the glow as a
                // visible rectangle.
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .requiredSize(300.dp)
                        .background(Brush.radialGradient(listOf(HomeV3.HeroGlow, Color.Transparent), radius = with(LocalDensity.current) { 150.dp.toPx() })),
                )
                Image(
                    painter = painterResource(R.drawable.tappy_wave),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.align(Alignment.Center).requiredSize(200.dp),
                )
                // Sparkle accents around the mascot (iOS offsets from the centre of the slot).
                Sparkle(size = 11.dp, alpha = 0.9f, x = (-80).dp, y = (-100).dp)
                Sparkle(size = 8.dp, alpha = 0.7f, x = (-90).dp, y = 70.dp)
                Sparkle(size = 7.dp, alpha = 0.55f, x = 95.dp, y = 40.dp)
            }
        }
        // iOS order: eyebrow → welcome → the engine's two lines → the ask sub-line. No status pills.
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 8.dp, end = 110.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier.size(19.dp).clip(RoundedCornerShape(6.dp)).background(HomeV3.Purple),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(imageVector = Icons.Filled.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                }
                Text(
                    text = stringResource(R.string.home_v3_eyebrow).uppercase(),
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp,
                    color = HomeV3.Blue,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = hero.welcome,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = HomeV3.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hero.title,
                fontSize = 26.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.SemiBold,
                color = HomeV3.OnSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            hero.supporting?.let { supporting ->
                Text(
                    text = supporting,
                    fontSize = 26.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HomeV3.Blue,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(R.string.home_v3_ask_sub),
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Light,
                color = HomeV3.OnSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** One decorative sparkle in the hero's particle cluster, placed from the centre of the mascot slot. */
@Composable
private fun BoxScope.Sparkle(size: androidx.compose.ui.unit.Dp, alpha: Float, x: androidx.compose.ui.unit.Dp, y: androidx.compose.ui.unit.Dp) {
    Icon(
        imageVector = Icons.Filled.AutoAwesome,
        contentDescription = null,
        tint = HomeV3.Blue.copy(alpha = alpha),
        modifier = Modifier.align(Alignment.Center).offset(x = x, y = y).size(size),
    )
}

/**
 * The V3 ask box — iOS `HomeAskBar` (29/11): a real text field, as on the web's `ask(text)`. Typing and
 * sending hands the question to Chat (which sends it there) — Home never answers in place, so it still
 * renders no thread. The "+" menu is the web composer's: attaching a photo or file (opens Chat, where
 * the picker lives) and Deep Research for the next question. The microphone stays in Chat.
 */
@Composable
private fun V3AskBar(onSend: (String) -> Unit, onAttach: () -> Unit, onDeepResearch: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val trimmed = text.trim()
    val submit = { if (trimmed.isNotEmpty()) { text = ""; onSend(trimmed) } }
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            // iOS: a soft violet halo (radius 10, 25%) behind the pill.
            .shadow(elevation = 10.dp, shape = shape, ambientColor = HomeV3.Purple.copy(alpha = 0.25f), spotColor = HomeV3.Purple.copy(alpha = 0.25f))
            .clip(shape)
            .background(HomeV3.Surface)
            .border(1.dp, Brush.linearGradient(listOf(HomeV3.Purple.copy(alpha = 0.55f), HomeV3.Blue.copy(alpha = 0.45f))), shape)
            .padding(start = 20.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = stringResource(R.string.home_ask_more)) { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.home_ask_more), tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(22.dp))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_ask_attach)) },
                    leadingIcon = { Icon(Icons.Filled.AttachFile, contentDescription = null) },
                    onClick = { menuOpen = false; onAttach() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_ask_deep)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    onClick = { menuOpen = false; onDeepResearch() },
                )
            }
        }
        Icon(Icons.Filled.Search, contentDescription = null, tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(20.dp))
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = HomeV3.OnSurface),
            cursorBrush = SolidColor(HomeV3.Purple),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier.weight(1f).testTag("home-ask"),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.home_v3_ask_placeholder),
                            fontSize = 17.sp,
                            color = HomeV3.OnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .alpha(if (trimmed.isEmpty()) 0.45f else 1f)
                .clip(RoundedCornerShape(18.dp))
                .background(HomeV3.ActionGradient)
                .clickable(enabled = trimmed.isNotEmpty(), onClickLabel = stringResource(R.string.home_v3_ask_action)) { submit() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = Icons.Filled.ArrowUpward, contentDescription = stringResource(R.string.home_v3_ask_action), tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * The "Kham pha them cung TappyAI" discovery banner.
 *
 * The mockup fills it with a night-landscape illustration. No such artwork ships in the Android
 * resources, so the banner is built from the design system's own gradient rather than invented
 * or generated production art; the structure, copy and chevron affordance match. It opens the
 * existing Deals surface, which is what its subtitle promises.
 */
@Composable
private fun V3DiscoverBanner(onClick: () -> Unit) {
    val label = stringResource(R.string.home_v3_banner_title)
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 14.dp, shape = shape, ambientColor = HomeV3.Purple.copy(alpha = 0.45f), spotColor = HomeV3.Purple.copy(alpha = 0.45f))
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF5B3FE0), Color(0xFF3D4BE0), Color(0xFF2B62E8))))
            .drawBehind {
                // A soft light behind the arrow, the mockup's "glow in the corner".
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), center = Offset(size.width * 0.9f, size.height * 0.5f), radius = size.height * 1.1f),
                    radius = size.height * 1.1f, center = Offset(size.width * 0.9f, size.height * 0.5f),
                )
            }
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.WorkspacePremium,
                    contentDescription = null,
                    tint = Color(0xFFFFD166),
                    modifier = Modifier.size(34.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(TappySpacing.xs),
            ) {
                Text(
                    text = label,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.home_v3_banner_subtitle),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** "Xem tất cả ›" — the accent link with the mockup's trailing chevron. */
@Composable
private fun V3SeeAll(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = text, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HomeV3.Purple)
        Icon(imageVector = Icons.Filled.ChevronRight, contentDescription = null, tint = HomeV3.Purple, modifier = Modifier.size(18.dp))
    }
}

/**
 * Smart Tools — the single home for what used to be three separate Home sections, now in the
 * web's own card ([SmartToolCard], compact) and with the web's way to the full catalogue.
 *
 * "Cong cu & tien ich" (Currency / Split bill / Translate), "Viet content" and "Quet tai lieu"
 * each had their own header and their own card style, which made three unrelated-looking groups
 * out of one family. This is one section over the SAME eight destinations and the SAME callbacks
 * the shell already passes down: no tool is recreated, none is dropped, no navigation destination
 * is added for them. What changed (2026-09-13, web parity): the tiles are the registry's cards —
 * tinted gradient, glyph badge, mascot pose, title, description — and the header's "Xem tất cả"
 * opens the Smart Tools page ([HomeTabRoute.SmartTools]), where the one registry tool not
 * previewed here (Bói) lives with the rest, grouped as the web groups them.
 *
 * The eight previewed here are the eight this section always showed (the web's Home rail previews
 * five — `home: true` — a narrower cut this section deliberately does not adopt, so nothing the
 * Home surface offered is taken away). Their order is the registry's.
 *
 * Games is deliberately absent, as it already was. `GamesScreen` embeds SuperTux in a WebView and
 * that Emscripten/WASM build needs SharedArrayBuffer, which the Android WebView does not expose
 * even when the page is correctly cross-origin isolated — on-device the engine reports its own
 * unsupported message and the game never starts, after a ~246 MB asset download. `GamesRoute` and
 * `GamesScreen` stay wired in `HomeTabHost`, so re-enabling remains a one-line change.
 */
@Composable
private fun SmartToolsSection(
    onOpenScan: () -> Unit,
    onOpenScamShield: () -> Unit,
    onOpenVietWriter: () -> Unit,
    onOpenTranslate: () -> Unit,
    onOpenSplitBill: () -> Unit,
    onOpenCurrency: () -> Unit,
    onOpenTappyTogether: () -> Unit,
    onOpenSmartTools: () -> Unit,
) {
    // The section's previewed tools, as registry ids, resolved to the callbacks the shell already passes.
    // 30/11 (owner, as iOS): only the five DAILY tools; Together and the rest live on the Smart Tools page.
    val tools = homeSmartTools()

    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
        SectionHeader(
            title = stringResource(R.string.home_v3_smart_tools_title),
            showSparkle = true,
            action = { SectionLink(text = stringResource(R.string.smart_tools_see_all), onClick = onOpenSmartTools) },
        )
        SmartToolGrid(
            tools = tools,
            variant = SmartToolCardVariant.Compact,
            onOpen = { id ->
                when (id) {
                    SmartToolId.Scan -> onOpenScan()
                    SmartToolId.Translate -> onOpenTranslate()
                    SmartToolId.Currency -> onOpenCurrency()
                    SmartToolId.Split -> onOpenSplitBill()
                    SmartToolId.Safety -> onOpenScamShield()
                    SmartToolId.Together -> onOpenTappyTogether()
                    SmartToolId.Captions -> onOpenVietWriter()
                    // Not previewed on Home: reachable from the Smart Tools page.
                    SmartToolId.Fortune -> onOpenSmartTools()
                }
            },
        )
    }
}

/**
 * "Cảnh báo lừa đảo" — the Home section for Scam Shield (owner, 2026-09-17), on the same header
 * rhythm as "Ưu đãi hôm nay" right below it: the 52dp gradient tile, the 21sp title, the one-line
 * subtitle, the "see all" link — and one entry card (the web's identity row: the shield tile,
 * "Kiểm tra link / website", the tagline) that opens the existing Scam Shield route. Nothing here
 * checks anything; the section is a door, and the engine stays behind it.
 */
@Composable
private fun V3ScamShieldSection(onOpenScamShield: () -> Unit) {
    val label = stringResource(R.string.home_scam_shield_title)
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.lg)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TappySpacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFF43F5E), Color(0xFFBE123C)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 21.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = HomeV3.OnSurface,
                )
                Text(
                    text = stringResource(R.string.home_scam_shield_desc),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = HomeV3.OnSurfaceVariant,
                )
            }
            V3SeeAll(text = stringResource(R.string.scam_shield_v3_cta), onClick = onOpenScamShield)
        }

        val shape = RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(HomeV3.Surface)
                .border(1.dp, HomeV3.Outline, shape)
                .clickable(onClickLabel = label, onClick = onOpenScamShield)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(HomeV3.Purple.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = HomeV3.Purple, modifier = Modifier.size(26.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.scam_shield_v3_check_title), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = HomeV3.OnSurface)
                Text(text = stringResource(R.string.scam_shield_v3_tagline), fontSize = 12.5.sp, lineHeight = 16.sp, color = HomeV3.OnSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(22.dp))
        }
    }
}

private data class HomeCategory(val id: String, val emoji: String, val labelRes: Int)

// Mirrors the web home's CategoryPills (components/CategoryPills.tsx + CATEGORIES in lib/utils.ts):
// the same five content categories, in the same order, rendered as a horizontally-scrolling pill
// row directly under the ask box. Tapping one opens the Chat tab scoped to that category — the
// native equivalent of the web's `/chat?category=<id>` (HomeRoute.Chat already carries `category`).
private val HOME_CATEGORIES = listOf(
    HomeCategory("food", "🍜", R.string.home_category_food),
    HomeCategory("shopping", "🛍️", R.string.home_category_shopping),
    HomeCategory("entertainment", "🎭", R.string.home_category_entertainment),
    HomeCategory("travel", "✈️", R.string.home_category_travel),
    HomeCategory("spa", "💆", R.string.home_category_spa),
)

// Discoverability fix (2026-07-20): the pill strip used to be a single horizontalScroll Row, so on a
// phone the trailing categories (esp. "Spa & Beauty") scrolled off-screen with only a right-edge
// fade as a hint. Web shows all five at once — CategoryPills wraps on `sm+` (`sm:flex-wrap`). Mirror
// that with a FlowRow so every category is always visible, and add the web's "Explore by category"
// section header (HomeView's Sparkles + `home.exploreByCategory`).
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChipsSection(onOpenCategory: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.lg)) { // mb-3 = 12px
        SectionHeader(title = stringResource(R.string.home_section_explore_by_category), showSparkle = true)
        // Web CategoryPills scroll on mobile / wrap on sm+; kept as a wrap (owner discoverability
        // decision 2026-07-20 so all 5 are always visible) with the exact web pill styling.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(TappySpacing.md), // gap-2 = 8px
            verticalArrangement = Arrangement.spacedBy(TappySpacing.md),
        ) {
            HOME_CATEGORIES.forEach { category ->
                CategoryPill(
                    emoji = category.emoji,
                    label = stringResource(category.labelRes),
                    onClick = { onOpenCategory(category.id) },
                )
            }
        }
    }
}

/** Web CategoryPills pill: white rounded-full, 1px gray border, shadow-sm, px-4 py-2.5, 14sp/500. */
@Composable
private fun CategoryPill(emoji: String, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp), // px-4 py-2.5
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm), // gap-1.5 = 6px
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = emoji, fontSize = 16.sp) // text-base
        Text(
            text = label,
            fontSize = 14.sp, // text-sm
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SuggestionsSection(onOpenChatWithPrefill: (String) -> Unit) {
    // 29/11 (iOS `HomeSuggestionsSection`): five cards drawn the web's way — `getDynamicPrompts` for the hour and
    // weekday in Vietnam time, then `assignCardArt` — once per appearance of Home (not on every redraw), in the app language.
    val english = booleanResource(R.bool.resources_are_english)
    val suggestions = remember(english) {
        val (hour, day) = HomeSuggestedPrompts.vietnamHourAndDay(System.currentTimeMillis())
        val prompts = HomeSuggestedPrompts.get(hour = hour, dayOfWeek = day, count = SUGGESTION_COUNT).take(SUGGESTION_COUNT)
        val art = HomeCardArt.assign(prompts.map { HomeCardArt.Card(category = it.category, topic = it.topic) })
        prompts.mapIndexed { i, p -> HomeSuggestionCard(text = if (english) p.textEn else p.text, category = p.category, emoji = p.emoji, tone = p.tone, art = art[i]) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.lg)) {
        SectionHeader(title = stringResource(R.string.home_section_suggested), showSparkle = true)
        // 2-column grid, 12 apart (iOS LazyVGrid).
        suggestions.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(TappySpacing.lg),
            ) {
                pair.forEach { suggestion ->
                    SuggestionCard(
                        suggestion = suggestion,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = onOpenChatWithPrefill,
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Web `getDynamicPrompts(…, 5)` → five cards (iOS `HomeSuggestionsSection.cardCount`). */
private const val SUGGESTION_COUNT = 5

/** One drawn card: the prompt it sends (in the app language), its category, badge emoji and tone, and the picture the web rule assigned. */
private data class HomeSuggestionCard(val text: String, val category: String, val emoji: String, val tone: String, val art: String)

/**
 * One "Gợi ý cho bạn" card — the web Home's for-you tile (`HomeV3.tsx`): the photograph on top
 * (`object-cover`, 94px), the category as a small dark badge on the art, the prompt's emoji in a
 * tinted badge top-right, then the prompt text. The art is [assignInspireArt]'s pick for this
 * card — the web's own owner-approved photographs, never an emoji standing in for a picture.
 * Content and behaviour are unchanged: the same prompt, the same category, the same prefill tap.
 */
@Composable
private fun SuggestionCard(
    suggestion: HomeSuggestionCard,
    modifier: Modifier,
    onClick: (String) -> Unit,
) {
    val text = suggestion.text
    val cardShape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(cardShape)
            .background(HomeV3.Surface)
            .border(1.dp, HomeV3.Outline, cardShape)
            .clickable { onClick(text) },
    ) {
        run {
            val mascot = HomeCardArt.isMascot(suggestion.art)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(94.dp) // web h-[94px]
                    .clipToBounds()
                    // Web: a mascot card sits on a deep-blue gradient (HomeV3.tsx:727).
                    .then(
                        if (mascot) Modifier.background(Brush.linearGradient(0f to Color(0xFF1B2A5E), 0.55f to Color(0xFF2B2260), 1f to Color(0xFF162447)))
                        else Modifier.background(HomeV3.SurfaceVariant),
                    ),
            ) {
                homeCardArtRes(suggestion.art)?.let { res ->
                    Image(
                        painter = painterResource(res),
                        contentDescription = null,
                        // Photos fill the art box; a mascot pose is fitted with 8dp of padding, as on the web.
                        contentScale = if (mascot) ContentScale.Fit else ContentScale.Crop,
                        modifier = if (mascot) Modifier.fillMaxSize().padding(8.dp) else Modifier.fillMaxSize(),
                    )
                }
                // The category is a badge on the art (web); the value is the card's real category.
                suggestionCategoryLabel(suggestion.category)?.let { labelRes ->
                    Text(
                        text = stringResource(labelRes).uppercase(),
                        color = Color.White,
                        fontSize = 9.5.sp,
                        lineHeight = 12.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xA8080B12))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(32.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(suggestionGradient(suggestion.tone)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = suggestion.emoji, fontSize = 15.sp)
                }
            }
        }
        // Web does not clamp the prompt (HomeV3.tsx:761); 13 medium, 12 padding, at least 60 high (iOS).
        Text(
            text = text,
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(12.dp),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = HomeV3.OnSurface,
        )
    }
}

/** The web's `CATEGORY_LABEL` for the badge on the art; any-topic cards carry none. */
@StringRes
private fun suggestionCategoryLabel(category: String): Int? = when (category) {
    "food" -> R.string.home_suggest_cat_food
    "travel" -> R.string.home_suggest_cat_travel
    "shopping" -> R.string.home_suggest_cat_shopping
    "entertainment" -> R.string.home_suggest_cat_entertainment
    "spa" -> R.string.home_suggest_cat_spa
    else -> null
}

/** Badge gradient per tone (web `DEFAULT_GRADIENT` / `CAFE_GRADIENT`: `from-*-100 to-*-50`, bottom-right). */
private fun suggestionGradient(tone: String): Brush {
    val (from, to) = when (tone) {
        "food" -> 0xFFFFEDD5 to 0xFFFFF7ED
        "shopping" -> 0xFFFCE7F3 to 0xFFFDF2F8
        "entertainment" -> 0xFFF3E8FF to 0xFFFAF5FF
        "travel" -> 0xFFDBEAFE to 0xFFEFF6FF
        "spa" -> 0xFFDCFCE7 to 0xFFF0FDF4
        "cafe" -> 0xFFFEF3C7 to 0xFFFFFBEB
        else -> 0xFFEDE9FE to 0xFFF5F3FF // general: violet
    }
    return Brush.linearGradient(listOf(Color(from), Color(to)))
}

@Composable
private fun RecentActivitySection(
    state: UiState<List<Conversation>>,
    onOpenConversation: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
        SectionHeader(title = stringResource(R.string.home_v3_continue))
        when (state) {
            UiState.Loading -> LoadingBlock()
            is UiState.Success -> {
                // A single "now" per composition so every row's relative time is consistent.
                val nowMillis = remember { System.currentTimeMillis() }
                Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                    state.data.forEach { conv ->
                        RecentConversationRow(
                            conversation = conv,
                            nowMillis = nowMillis,
                            onClick = { onOpenConversation(conv.id) },
                        )
                    }
                }
            }
            // Empty / Error / Idle → the honest empty-chat state (web parity: user with no
            // conversations sees the empty prompt, not a fabricated list).
            // iOS: a 16-radius card (surface + outline), the clock glyph, a 15 semibold title and a
            // 13 centred message.
            else -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(HomeV3.Surface)
                    .border(1.dp, HomeV3.Outline, RoundedCornerShape(16.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.History, contentDescription = null, tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(26.dp))
                Text(stringResource(R.string.home_empty_recent_title), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = HomeV3.OnSurface)
                Text(stringResource(R.string.home_empty_recent_message), fontSize = 13.sp, color = HomeV3.OnSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun RecentConversationRow(conversation: Conversation, nowMillis: Long, onClick: () -> Unit) {
    // iOS row: 14 padding, 16 radius, surface + outline, 12 between the tile, the copy and the arrow.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(HomeV3.Surface)
            .border(1.dp, HomeV3.Outline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Web parity: a 40px rounded-xl gray tile with a MessageCircle icon in primary-400
            // (not the conversation's category emoji).
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(HomeV3.SurfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = null,
                    tint = Primary400,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = conversation.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HomeV3.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.home_recent_message_count, conversation.messageCount) +
                        " · " + formatRelativeTime(conversation.updatedAtMillis, nowMillis),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = HomeV3.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = HomeV3.OnSurfaceVariant,
            )
        }
    }
}

/**
 * "Video goi y cho ban" — a horizontal rail over the SAME community feed Explore reads.
 *
 * Data: [HomeViewModel.communityVideosState] → `ReviewsRepository.getFeed(...)`, filtered to
 * items that carry playable media. No new endpoint, DTO or table exists for this rail, and no
 * sample content is synthesised: an empty or failed load renders nothing rather than placeholder
 * cards. Tapping a card or the trailing link opens the existing Explore tab, which owns review
 * playback — this section adds no navigation destination of its own.
 */
@Composable
private fun CommunityVideosSection(
    state: UiState<List<Review>>,
    onOpenExplore: () -> Unit,
) {
    // Loading and empty both render nothing: Home is a launchpad, and a spinner or an empty box
    // for a secondary discovery rail is noisier than simply not being there yet.
    val videos = (state as? UiState.Success)?.data ?: return
    if (videos.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.lg)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TappySpacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(VideoRailAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_videos_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.home_videos_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SectionLink(text = stringResource(R.string.home_videos_see_more), onClick = onOpenExplore)
        }

        // The rail scrolls horizontally inside Home's single vertical scroll — no nested
        // vertical scrolling, so the outer gesture is never contended.
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(TappySpacing.lg),
        ) {
            items(items = videos, key = { it.id }) { review ->
                CommunityVideoCard(review = review, onClick = onOpenExplore)
            }
        }
    }
}

/** One clip in the rail: thumbnail + like count, then title and the creator who posted it. */
@Composable
private fun CommunityVideoCard(review: Review, onClick: () -> Unit) {
    val creator = review.profiles?.fullName?.takeIf { it.isNotBlank() }

    Column(
        modifier = Modifier
            .width(VideoCardWidth)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(bottom = TappySpacing.sm),
        verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(VideoThumbHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            TappyImage(
                url = review.thumbnail ?: review.mediaUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            // Engagement badge: the real like count the feed already returns, never a synthesised
            // "views" number — the model carries no view counter.
            // "12.4K" alone is meaningless to a screen reader, so the whole badge announces
            // itself once with the localized label instead of icon-then-number.
            val likesLabel = stringResource(R.string.home_videos_likes, compactCount(review.likeCount))
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(TappySpacing.sm)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = TappySpacing.sm, vertical = TappySpacing.xs)
                    .clearAndSetSemantics { contentDescription = likesLabel },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs),
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = compactCount(review.likeCount),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }

        Text(
            text = videoCardTitle(review),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (creator != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm),
            ) {
                TappyAvatar(
                    name = creator,
                    imageUrl = review.profiles?.avatarUrl,
                    size = TappyAvatarSize.ListRow,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = creator,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Title for one rail card.
 *
 * A video posted without an attached place comes back from the feed with [PLACELESS_VIDEO_LABEL]
 * as its place name, so that value is a placeholder, not a title — left as-is, every place-less
 * card in the rail reads identically. The review body carries what the clip is actually about, so
 * it stands in for those. Presentation only: nothing here changes the response, the model or the
 * stored record.
 */
private fun videoCardTitle(review: Review): String =
    review.placeName.takeIf { it.isNotBlank() && it.trim() != PLACELESS_VIDEO_LABEL } ?: review.body

/** The feed's own label for a place-less video. Compared against, never displayed. */
private const val PLACELESS_VIDEO_LABEL = "Chia sẻ"

/** 12400 -> "12.4K". Presentation only; the underlying count is untouched. */
private fun compactCount(n: Int): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000f).replace(".0M", "M")
    n >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1_000f).replace(".0K", "K")
    else -> n.toString()
}

private val VideoRailAccent = Color(0xFF7C5CFF)
private val VideoCardWidth = 150.dp
private val VideoThumbHeight = 190.dp

@Composable
private fun SectionHeader(
    title: String,
    showSparkle: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    // Web: `font-semibold text-gray-900 mb-3`, with an optional trailing primary "See all"/"Open"
    // link; the category header additionally leads with a Sparkles icon in accent-500.
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.md), // gap-2
    ) {
        if (showSparkle) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = HomeV3.BrandSpark, // accent-500 #FF9500
                modifier = Modifier.size(14.dp),
            )
        }
        // iOS `HomeSmallHeading`: 17pt semibold in the page's text colour.
        Text(
            text = title,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = HomeV3.OnSurface,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

/** iOS `HomeSeeAll`: the accent link, 14pt semibold, with its trailing chevron. */
@Composable
private fun SectionLink(text: String, onClick: () -> Unit) = V3SeeAll(text = text, onClick = onClick)

@Composable
private fun LoadingBlock() {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        TappyLoadingIndicator()
    }
}

private const val COLUMNS = 4

private const val PROMPT_ROTATION_MS = 3000L
