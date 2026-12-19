package com.tappyai.app.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner direction 30/11 (iOS `PlaceholderShellView` + `ReviewsFeedView`): ONE top bar on Home / Chat / Deals / Tôi (person at the start,
 * bell at the end for a signed-in person), Explore with its own row of three tabs and a "+", search moved to Tôi, theme switch to Settings.
 */
class ShellHeaderTest {

    private fun root(): File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "app/src/main/java/com/tappyai/app").isDirectory }

    private fun src(rel: String): String = File(root(), rel).readText().replace(Regex("(?m)^\\s*//.*$"), "")

    @Test
    fun `the bell shows for a signed-in person on every tab but Explore, never for a visitor`() {
        for (tab in HomeTab.entries) {
            assertEquals("visitor, $tab", false, shellTopBarShowsBell(tab, signedIn = false))
            assertEquals("signed in, $tab", tab != HomeTab.Explore, shellTopBarShowsBell(tab, signedIn = true))
        }
        assertEquals(listOf(HomeTab.Home, HomeTab.Chat, HomeTab.Deals, HomeTab.Profile), HomeTab.entries.filter { shellTopBarApplies(it) })
    }

    @Test
    fun `the shared bar is the person and the bell - no logo, no theme switch, no search - and the shell uses it for the four tabs`() {
        val bar = src("app/src/main/java/com/tappyai/app/home/ShellTabTopBar.kt")
        assertTrue(bar.contains("navigationIcon = {") && bar.contains("Icons.Filled.AccountCircle") && bar.contains("Icons.Outlined.AccountCircle"))
        assertTrue("the badge is the real unread count", bar.contains("UnreadBadge(count = unreadCount)") && bar.contains("if (shellTopBarShowsBell(tab, signedIn))"))
        for (gone in listOf("tappyai_logo", "DarkMode", "LightMode", "Icons.Filled.Search", "home_v3_search")) assertFalse("no $gone in the shared bar", bar.contains(gone))
        val shell = src("app/src/main/java/com/tappyai/app/home/HomeShellScreen.kt")
        assertTrue(shell.contains("ShellTabTopBar(") && shell.contains("shellTopBarApplies(currentTab)"))
        assertFalse("the old Home header is not composed any more", shell.contains("HomeV3TopBar("))
        assertTrue("a visitor's person asks to sign in, a signed-in person's opens Tôi", shell.contains("onAccount = { if (inboxBadge.signedIn) navController.selectTab(HomeTab.Profile) else onSignIn() }"))
    }

    @Test
    fun `Explore keeps its own header and the search lives in Tôi as the Tìm người dùng row`() {
        val profile = src("app/src/main/java/com/tappyai/app/profile/ProfileScreen.kt")
        assertTrue(profile.contains("title = stringResource(R.string.profile_menu_user_search)") && profile.contains("onClick = onOpenUserSearch"))
        val tab = src("app/src/main/java/com/tappyai/app/profile/ProfileTab.kt")
        assertTrue(tab.contains("onOpenUserSearch = { navController.navigate(ProfileRoute.Search) }") && tab.contains("composable<ProfileRoute.Search> {") && tab.contains("ReviewSearchScreen("))
        assertTrue("search results open this tab's own detail and author screens", tab.contains("navController.navigate(ProfileRoute.ReviewDetail(review.id))") && tab.contains("onUserClick = { userId -> navController.navigate(ProfileRoute.AuthorProfile(userId)) }"))
        // the shell does not wrap Explore in the shared bar
        assertFalse(shellTopBarApplies(HomeTab.Explore))
    }

    @Test
    fun `the new row has Vietnamese and English strings and Settings offers all three appearances`() {
        val vi = File(root(), "app/src/main/res/values-vi/strings_settings.xml").readText()
        val en = File(root(), "app/src/main/res/values/strings_settings.xml").readText()
        assertTrue(vi.contains("""<string name="profile_menu_user_search">Tìm người dùng</string>""") && vi.contains("""<string name="profile_menu_user_search_desc">Tìm và theo dõi người khác</string>"""))
        assertTrue(en.contains("""<string name="profile_menu_user_search">Find people</string>""") && en.contains("""<string name="profile_menu_user_search_desc">Find and follow other people</string>"""))
        // the theme switch left Home's header, so Settings must carry the full System / Light / Dark choice
        val settings = src("app/src/main/java/com/tappyai/app/profile/SettingsScreen.kt")
        assertTrue(settings.contains("AppearanceMode.entries.forEach") && settings.contains("R.string.settings_appearance_system") && settings.contains("R.string.settings_appearance_light") && settings.contains("R.string.settings_appearance_dark"))
        assertEquals(listOf("System", "Light", "Dark"), com.tappyai.app.AppearanceMode.entries.map { it.name })
    }
}
