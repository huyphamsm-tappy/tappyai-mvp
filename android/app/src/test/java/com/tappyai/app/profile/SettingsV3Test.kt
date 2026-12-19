package com.tappyai.app.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Cài đặt" in the V3 dress (2026-09-14, from the approved design reference). Source-pinned:
 * the same eight rows in the same order with the same actions, the same sound toggle, the same
 * language picker, the same delete-account request flow, the same sign-in/sign-out branch —
 * over the same ViewModel — and the header's mascot is the official waving pose file.
 * `TappyMenuRow` grew three optional knobs whose defaults leave every other caller as it was.
 */
class SettingsV3Test {

    private fun root(): File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "app/src/main/java/com/tappyai/app").isDirectory }
    private fun src(rel: String): String = File(root(), rel).readText().replace(Regex("(?m)^\\s*//.*$"), "")

    private val screen get() = src("app/src/main/java/com/tappyai/app/profile/SettingsScreen.kt")

    @Test
    fun `the ten rows, in order, keep their actions - and the sound toggle, language and appearance pickers are the same calls`() {
        // UAT3 P0 (2026-09-27): the delete row's title and dialog branch on `flags.accountSelfDelete`
        // (in-app deletion via POST /api/account/delete, else the email request) — same row, same place.
        val body = screen.substring(screen.indexOf("SettingsV3Header(onBack = onBack)"), screen.indexOf("if (confirmDeleteAccount && viewModel.selfDeleteEnabled"))
        val rows = Regex("""(?<!sub)title = stringResource\((?:if \([^)]*\) R\.string\.settings_delete_account_self else )?R\.string\.(settings_\w+)\)""").findAll(body).map { it.groupValues[1] }.toList()
        assertEquals(
            // 2026-09-17: "Giao diện" (System / Light / Dark) joins the options card after Language.
            // 2026-09-21: "Chính sách bản quyền" joins the legal rows after Privacy (F-032 cleanup —
            // opens the web /copyright policy; the native music-copyright screen was removed).
            // 2026-11-28: "Xóa bộ nhớ đệm ảnh" (web settings.clearCache) closes the options card after Giao diện.
            listOf("settings_notifications", "settings_memory", "settings_tappy_notification_sound", "settings_language", "settings_appearance",
                "settings_clear_photo_cache", "settings_how_to_use", "settings_terms_of_service", "settings_community_guidelines", "settings_privacy_policy", "settings_copyright_policy", "settings_delete_account"),
            rows.filter { it != "settings_sign_out" && it != "settings_signing_out" },
        )
        for (cb in listOf("onOpenNotifications", "onOpenTappyKnows", "onOpenGuide", "onOpenTerms", "onOpenGuidelines", "onOpenPrivacy")) assertTrue(cb, body.contains("onClick = $cb,"))
        // The copyright row opens the ONE web policy (no native duplicate), keyed to the shared origin.
        assertTrue("copyright opens the web /copyright policy", body.contains("Intent(Intent.ACTION_VIEW") && body.contains("\"\${TappyShare.CANONICAL_ORIGIN}/copyright\""))
        assertTrue(body.contains("viewModel.setTappyNotificationSound(!viewModel.tappyNotificationSoundEnabled)"))
        assertTrue(body.contains("""valueText = "${'$'}{viewModel.language.flag} ${'$'}{viewModel.language.displayName}",""") && body.contains("onClick = { showLanguagePicker = true },"))
        assertTrue(body.contains("valueText = stringResource(appearanceLabel(appearanceMode)),") && body.contains("onClick = { showAppearancePicker = true },"))
        assertTrue("delete stays a confirmed request", body.contains("onClick = { confirmDeleteAccount = true },") && screen.contains("""Uri.parse("mailto:${'$'}SUPPORT_EMAIL")""") && screen.contains("Intent(Intent.ACTION_SENDTO)"))
        assertTrue("version line", body.contains("R.string.settings_version, BuildConfig.VERSION_NAME"))
        assertTrue("guest → sign-in card with the existing Settings copy; account → sign-out", body.contains("if (viewModel.isAnonymous) {") && body.contains("SignInCard(onClick = onSignIn, subtitle = stringResource(R.string.settings_sign_in_desc))") && body.contains("onClick = viewModel::signOut,") && body.contains("R.string.settings_sign_out"))
        // 11 + the conditional «Tài khoản đã chặn» row (drawn only while the server supports blocking; see SafetyWiringTest)
        // + «Xóa bộ nhớ đệm ảnh» (2026-11-28, web settings.clearCache)
        // + «Chia sẻ dữ liệu với AI» (2026-11-28, AI data consent; account only, titled ai_consent_settings_title so the order list above is unchanged).
        // + «Thông báo kiểm duyệt» (2026-11-30, p8.moderationNotices flag + signed-in member; titled safety_notices_title so the order list above is unchanged).
        // + «Quy tắc cộng đồng» (2/12, web /community-guidelines; Apple 1.2).
        assertEquals("every row is the design-system row", 16,Regex("""TappyMenuRow\(""").findAll(body).count())
        assertTrue("the AI data sharing row exists, for accounts only", body.contains("R.string.ai_consent_settings_title") && body.contains("if (!viewModel.isAnonymous) {\n                            TappyMenuRow("))
        assertFalse(screen.contains("Switch("))
    }

    @Test
    fun `the header is the reference's - back, Cài đặt, blurb, and the official waving mascot file`() {
        val header = screen.substring(screen.indexOf("private fun SettingsV3Header("), screen.indexOf("private fun SettingsDivider("))
        assertTrue(header.contains("Icons.AutoMirrored.Filled.ArrowBack") && header.contains("onClick = onBack"))
        assertTrue(header.contains("R.string.settings_title") && header.contains("R.string.settings_subtitle"))
        assertTrue(header.contains("painterResource(R.drawable.tappy_wave)"))
        val pose = File(root(), "app/src/main/res/drawable-nodpi/tappy_wave.png")
        val official = File(root().parentFile, "public/tappy/wave.png")
        assertTrue("the official file, byte for byte", pose.isFile && official.readBytes().contentEquals(pose.readBytes()))
        assertFalse("the reference screenshot is never embedded", Regex("""R\.drawable\.(settings|reference|mockup|screenshot)""").containsMatchIn(screen))
    }

    @Test
    fun `the dress is V3 - palette, grouped cards, accent tiles, the discreet delete row, the green On`() {
        assertTrue(screen.contains("V3HomeTheme {") && screen.contains(".background(HomeV3.Background)"))
        assertEquals("two groups + the sign-out group", 3, Regex("""ProfileGroupCard \{""").findAll(screen).count())
        // Huy 01/10 (TikTok style): the delete row is the SAME plain row as its siblings - muted slate tile, NO red - the last row of «Khác».
        val delBlock = screen.substringAfter("icon = Icons.Filled.DeleteOutline,").substringBefore("onClick = { confirmDeleteAccount = true },")
        assertFalse("no red on the delete row", delBlock.contains("AccentRed") || delBlock.contains("danger = true") || delBlock.contains("errorContainer"))
        assertTrue("same row style as its siblings: a muted accent tile, semibold title", delBlock.contains("accent = AccentSlate,") && delBlock.contains("titleFontWeight = FontWeight.SemiBold"))
        assertFalse(screen.contains("AccentRed"))
        assertTrue(screen.contains("private val AccentSlate = Color(0xFF64748B)"))
        // «Đăng xuất» is NOT next to it: the delete row comes first, the sign-out row sits later in its own group
        assertTrue(screen.indexOf("Icons.Filled.DeleteOutline") < screen.indexOf("viewModel::signOut"))
        assertTrue(screen.contains("valueColor = if (viewModel.tappyNotificationSoundEnabled) AccentGreen else null,"))
        assertTrue(screen.contains("HorizontalDivider(color = HomeV3.Outline, modifier = Modifier.padding(start = 72.dp))"))
        val en = src("app/src/main/res/values/strings_settings.xml"); val vi = src("app/src/main/res/values-vi/strings_settings.xml")
        for (k in listOf("settings_subtitle", "settings_notifications_desc", "settings_memory_desc", "settings_language_desc", "settings_how_to_use_desc", "settings_terms_of_service_desc", "settings_privacy_policy_desc", "settings_copyright_policy_desc", "settings_delete_account_desc")) {
            assertTrue("$k (en)", en.contains("name=\"$k\"")); assertTrue("$k (vi)", vi.contains("name=\"$k\""))
        }
        assertTrue(vi.contains(">Tùy chỉnh TappyAI theo cách bạn muốn<"))
        assertTrue("the sound row's blurb is the existing honest copy from strings_common", src("app/src/main/res/values-vi/strings_common.xml").contains("name=\"settings_tappy_notification_sound_desc\""))
    }

    @Test
    fun `TappyMenuRow's new knobs default to the old look, so no other caller changed`() {
        val row = src("core/designsystem/src/main/java/com/tappyai/core/designsystem/component/TappyMenuRow.kt")
        assertTrue(row.contains("accent: Color? = null,") && row.contains("valueColor: Color? = null,") && row.contains("titleFontWeight: FontWeight? = null,"))
        assertTrue(row.contains("val tileBackground = accent ?: if (danger) colors.errorContainer else colors.surfaceVariant"))
        assertTrue(row.contains("color = valueColor ?: colors.onSurfaceVariant,"))
    }
}
