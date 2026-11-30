package com.tappyai.app.explore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The V3 Explore (Khám phá) contract — the approved video-feed mockup (`V3-Mockup.png/…05_11_01`),
 * implemented 2026-09-12 on the existing reviews feed (same ViewModel, routes and data).
 *
 * What the mockup fixes: an opaque brand header (lockup + circular actions) and a tab row ABOVE
 * the clip; the active tab underlined in purple; the author's avatar beside the handle in the
 * caption block, the caption on two lines, the place under an orange pin; a rail of translucent
 * tiles with compact counts. What it does NOT get, and why, is pinned here too: no Food/Travel/Life
 * tabs (no category filter on the feed endpoint), no Follow pill (no follow state on the feed
 * row), no share count (none on the wire), no unread dot (no unread state in the app).
 *
 * Source-guard style, like `HomeAiFirstTest`: the screen is wired to a Hilt ViewModel, a nested
 * NavController and ExoPlayer, and a Robolectric pass would exercise the mocks; the inventory and
 * the order of what the screen composes is what a source read establishes honestly.
 */
class ExploreV3Test {

    private fun src(rel: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText().replace(Regex("(?m)^\\s*//.*$"), "")
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    private fun res(rel: String): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/res").isDirectory) dir = dir.parentFile
        return File(dir ?: error("android root not found"), "app/src/main/res/$rel")
    }

    private val screens by lazy { src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewsScreens.kt") }
    private val card by lazy { src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewCard.kt") }
    private val shell by lazy { src("app/src/main/java/com/tappyai/app/home/HomeShellScreen.kt") }

    // ── counts beside the rail icons ──────────────────────────────────────

    @Test
    fun `rail counts print like the mockup - 12,4K, 266, 1,2M`() {
        assertEquals("0", compactCount(0))
        assertEquals("266", compactCount(266))
        assertEquals("999", compactCount(999))
        assertEquals("1K", compactCount(1_000))
        assertEquals("1.2K", compactCount(1_234))
        assertEquals("12.4K", compactCount(12_400))
        assertEquals("12.4K", compactCount(12_449))
        assertEquals("100K", compactCount(100_000))
        assertEquals("1M", compactCount(1_000_000))
        assertEquals("1.2M", compactCount(1_240_000))
    }

    // ── chrome: the floating header and segment OVER the clip (reference 2026-09-13) ──

    @Test
    fun `the feed is one box - the pager fills it, the brand header and the segment float over it`() {
        val feed = screens.substring(screens.indexOf("internal fun ReviewsFeedScreen("), screens.indexOf("internal fun ProfileClipsScreen("))
        val pager = feed.indexOf("ReviewClipPager(")
        val header = feed.indexOf("FeedTopBar(")
        val tabs = feed.indexOf("FeedTabs(")
        // 2026-11-30: the tabs are drawn INSIDE the header row now (FeedTopBar composes FeedTabs), so the screen calls FeedTopBar only.
        assertTrue("the pager first, the chrome drawn after it (over it)", pager in 1 until header && tabs < 0)
        assertTrue("the chrome floats at the top, below the status bar", feed.contains(".align(Alignment.TopCenter)") && feed.contains(".statusBarsPadding()"))
        assertTrue("the feed keeps the dock's height free under each card", feed.contains("bottomClearance = ExploreV3.DockClearance,"))
        assertFalse("no opaque header band above the clip", feed.contains(".weight(1f)"))
        assertTrue("the pager block itself lives in ReviewClipPager.kt, shared with the profile clip pager",
            src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewClipPager.kt").contains("VerticalPager("))
        assertTrue("the ground is the V3 night surface", feed.contains(".background(ExploreV3.Background)"))
    }

    @Test
    // 2026-11-30 (owner, iOS ReviewsFeedView): the Explore header is ONLY the three text tabs and the "+" at the end of the same row.
    // The brand lockup, tagline, search, bell and profile circles are GONE from it (search moved to Tôi > Tìm người dùng, the bell and
    // the person to the shared bar of the other tabs). The old assertions about those parts were replaced by their absence, not dropped.
    fun `the header is the three tabs and a plus - no logo, no tagline, no search, no bell, no profile`() {
        val bar = screens.substring(screens.indexOf("private fun FeedTopBar("), screens.indexOf("private fun BrandWordmark3D("))
        assertTrue("tabs centred, + at the end of the same row", bar.contains("FeedTabs(selected = selected, onSelect = onSelect, modifier = Modifier.align(Alignment.Center))") && bar.contains(".align(Alignment.CenterEnd)"))
        assertTrue("38dp round + opening the composer", bar.contains(".size(38.dp)") && bar.contains("onClick = onCompose") && bar.contains("Icons.Filled.Add") && bar.contains("stringResource(R.string.reviews_tab_compose)"))
        for (gone in listOf("BrandWordmark3D()", "tappy_searching", "reviews_feed_tagline", "onSearch", "Icons.Filled.Search", "onNotifications", "NotificationsNone", "UnreadBadge", "onProfile", "PersonOutline", "painterResource")) {
            assertFalse("the Explore header has no $gone", bar.contains(gone))
        }
        val feed = screens.substring(screens.indexOf("internal fun ReviewsFeedScreen("), screens.indexOf("internal fun ProfileClipsScreen("))
        assertFalse("the feed screen takes no search / bell / profile callbacks", feed.contains("onSearch") || feed.contains("onNotifications") || feed.contains("onProfile"))
        // The old wordmark composable is kept only for a later clean-up and is composed nowhere (its declaration is the single match).
        assertEquals(1, Regex("""BrandWordmark3D\(\)""").findAll(screens).count())
        assertFalse("no sparkle glyph, no all-caps text wordmark any more", bar.contains("""\u2726""") || bar.contains("reviews_feed_brand"))
        // The "+" keeps the one Create Post flow (the composer).
        assertTrue("the existing composer flow", src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewsNavHost.kt").contains("onCompose = { navController.navigate(ReviewsRoute.Composer) },"))
    }

    @Test
    // 2026-11-30 (owner UAT on the Samsung): Explore follows iOS — plain text tabs with a 30x2
    // underline in the order Following / For You / Latest, and a sideways swipe (a HorizontalPager
    // kept in step with the tab bar) changes the tab. The old glass-pill assertions were replaced,
    // not weakened: the three real feeds, no fake categories and the same ViewModel switch remain.
    fun `the tabs are the three real feeds in iOS order, underlined text, and a swipe pager changes the tab`() {
        val tabs = screens.substring(screens.indexOf("private fun FeedTabs("), screens.indexOf("fun FeedEmptyState("))
        assertTrue("order Following, For You, Latest like the iOS FeedTab.allCases",
            tabs.contains("internal val FeedTabOrder = listOf(ReviewFeedType.Following, ReviewFeedType.ForYou, ReviewFeedType.Latest)"))
        assertTrue(tabs.contains("R.string.reviews_tab_following") && tabs.contains("R.string.reviews_tab_for_you") && tabs.contains("R.string.reviews_tab_latest"))
        assertFalse("no Food/Travel/Life without a backend filter", tabs.contains("reviews_tab_food") || tabs.contains("reviews_tab_travel") || tabs.contains("reviews_tab_life"))
        assertTrue("selected tab: white text and a 30x2 underline, no pill", tabs.contains(".width(30.dp)") && tabs.contains(".height(2.dp)") && !tabs.contains("ExploreV3.Glass"))
        assertTrue("the same ViewModel switch as before", screens.contains("onSelect = viewModel::onFeedTypeChange,"))
        val feed = screens.substring(screens.indexOf("internal fun ReviewsFeedScreen("), screens.indexOf("internal fun ProfileClipsScreen("))
        assertTrue("a HorizontalPager over the three tabs", feed.contains("HorizontalPager(") && feed.contains("pageCount = { FeedTabOrder.size }"))
        assertTrue("a settled swipe selects the tab, a tab change scrolls the pager",
            feed.contains("snapshotFlow { tabPagerState.settledPage }") && feed.contains("viewModel.onFeedTypeChange(FeedTabOrder[page])") && feed.contains("tabPagerState.animateScrollToPage(target)"))
        assertTrue("clips still page vertically inside the selected tab", feed.contains("ReviewClipPager("))
    }

    // ── the card ──────────────────────────────────────────────────────────

    @Test
    fun `the lower-left block is place pill, creator, a two-line caption - no headline over the clip`() {
        val pill = card.substring(card.indexOf("private fun ReviewPlacePill("), card.indexOf("private fun ReviewCreatorBlock("))
        assertTrue("pill = address, else the place name, never for a share-only post", pill.contains("if (isShareOnlyName(review.placeName)) return") && pill.contains("if (!review.placeAddress.isNullOrBlank()) review.placeAddress else review.placeName"))
        assertFalse("no city/district field is invented", pill.contains("review.city") || pill.contains("district"))
        val creator = card.substring(card.indexOf("private fun ReviewCreatorBlock("), card.indexOf("private fun ReviewCardSinglePhotoPreview("))
        val place = creator.indexOf("ReviewPlacePill(review = review)")
        val identity = creator.indexOf("TappyAvatar(")
        val caption = creator.indexOf("text = review.body.trim(),")
        assertTrue("place → avatar+handle → caption", place in 1 until identity && identity < caption)
        assertTrue("both open the author's profile", creator.contains("onClick = onAuthorClick"))
        assertTrue("the caption is compact, two lines, not a headline", creator.contains("fontSize = 15.sp") && creator.contains("maxLines = 2") && !creator.contains("fontSize = 30.sp"))
        // Music reuse retired: the sound pill and its SoundSheet tap are gone from the creator block.
        assertFalse("no sound-reuse pill remains", creator.contains("reviews_sound_original") || creator.contains("onSoundClick"))
        assertFalse("no verified badge without verification data", creator.contains("Verified"))
        val body = card.substring(card.indexOf("fun ReviewCard("), card.indexOf("private fun ReviewMediaBackground("))
        assertFalse("the mid-screen content block is gone: the clip's centre stays clear", body.contains("ReviewContentBlock(") || body.contains("fillMaxHeight("))
        assertTrue("the block sits bottom-left", body.contains(".align(Alignment.BottomStart)"))
        assertEquals("the caption is drawn once (the isNotBlank guard and the Text)", 2, Regex("""review\.body""").findAll(creator).count() + Regex("""review\.body""").findAll(body).count())
    }

    @Test
    fun `the rail is avatar, like, comment, Hoi Tappy, share, more - glass circles, only Hoi Tappy accented`() {
        val rail = card.substring(card.indexOf("private fun ReviewActionRail("), card.indexOf("private fun RailAvatar("))
        val avatar = rail.indexOf("RailAvatar(")
        val like = rail.indexOf("compactCount(review.likeCount)")
        val comment = rail.indexOf("compactCount(review.commentCount)")
        val ask = rail.indexOf("R.string.reviews_ask_tappy")
        val share = rail.indexOf("R.string.reviews_action_share")
        val more = rail.indexOf("RailMore(")
        assertTrue("order avatar → like → comment → Hỏi Tappy → share → more", avatar in 1 until like && like < comment && comment < ask && ask < share && share < more)
        assertTrue("Hỏi Tappy is the accented one, drawn only when the bridge exists", rail.contains("if (onAskTappy != null) {") && rail.contains("accent = true,"))
        assertFalse("no share count is invented", rail.contains("shareCount"))
        val action = card.substring(card.indexOf("private fun RailAction("), card.indexOf("private fun RailMore("))
        assertTrue("48dp glass circle", action.contains(".size(48.dp)") && action.contains(".clip(CircleShape)") && action.contains(".background(ExploreV3.Glass)"))
        assertTrue("the accent ring + halo only for accent", action.contains("if (accent) Modifier.drawBehind") && action.contains("if (accent) ExploreV3.Purple else ExploreV3.GlassBorder"))
        assertTrue("48dp tap floor kept", action.contains("defaultMinSize(minWidth = TappyMinTouchTarget, minHeight = TappyMinTouchTarget)"))
        val more2 = card.substring(card.indexOf("private fun RailMore("), card.indexOf("private fun ReviewPlacePill("))
        assertTrue("More holds Save/Unsave, and Hide/Delete on an own post", more2.contains("R.string.reviews_action_unsave") && more2.contains("R.string.reviews_action_save") && more2.contains("if (isMe) {") && more2.contains("R.string.reviews_overflow_delete_post"))
    }

    // ── shell integration ─────────────────────────────────────────────────

    @Test
    fun `the shell makes the Explore landing immersive and floats the glass dock on the Explore tab`() {
        assertTrue(shell.contains("containerColor = if (currentTab == HomeTab.Explore) ExploreV3.Background else MaterialTheme.colorScheme.background"))
        assertTrue("the landing, not nested Explore screens", shell.contains("val isExploreImmersive = currentTab == HomeTab.Explore && pastLandingByTab[HomeTab.Explore] != true"))
        assertTrue("no top inset on the landing", shell.contains("if (chatImmersive || isExploreImmersive) WindowInsets(0, 0, 0, 0)"))
        assertTrue("the feed takes the whole surface", shell.contains("modifier = if (isExploreImmersive) Modifier else Modifier.padding(innerPadding),"))
        assertTrue("the dock on the Explore tab, the same items and onSelect", shell.contains("currentTab == HomeTab.Explore -> ExploreFloatingDock(") && shell.contains("onSelect = { index -> navController.selectTab(HomeTab.entries[index]) },"))
        assertTrue("Hỏi Tappy rides the existing Chat-with-prefill bridge", shell.contains("onAskTappy = { prefill -> navController.navigateToChatWithPrefill(prefill) },"))
        val tabs = src("app/src/main/java/com/tappyai/app/home/HomeTab.kt")
        assertTrue("the five-tab shell is untouched", tabs.contains("Explore(HomeRoute.Explore, R.string.home_tab_explore, Icons.Filled.Explore),"))
        assertTrue(tabs.contains("Deals(HomeRoute.Deals, R.string.home_tab_deals, Icons.Filled.LocalOffer),"))
        val dock = src("app/src/main/java/com/tappyai/app/explore/ExploreFloatingDock.kt")
        assertTrue("glass, rounded, bordered, lifted", dock.contains(".background(ExploreV3.Glass)") && dock.contains("RoundedCornerShape(28.dp)") && dock.contains("ExploreV3.DockLift") && dock.contains(".navigationBarsPadding()"))
        assertTrue("active item in the accent with a halo", dock.contains("if (selected) ExploreV3.Glow else Color.Transparent"))
        assertTrue("tab role for accessibility", dock.contains("role = Role.Tab"))
    }

    @Test
    fun `Explore is the night palette regardless of the system appearance`() {
        val palette = src("app/src/main/java/com/tappyai/app/explore/ExploreV3.kt")
        assertTrue(palette.contains("val Background = Color(0xFF050814)"))
        assertTrue(palette.contains("val Purple = Color(0xFF7C5CFF)"))
        assertFalse("not read through Home's theme local", palette.contains("LocalV3Palette"))
    }
}
