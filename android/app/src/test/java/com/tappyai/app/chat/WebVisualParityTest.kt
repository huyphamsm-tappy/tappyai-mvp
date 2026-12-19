package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Visual / copy parity pins against Web final `a43948d`, found by the screenshot-by-screenshot audit of 05/10 (Web at 412x915 vs the Android emulator):
 *  - the user's chat bubble: Web `ChatInterface.tsx` draws it `bg-interactive text-white rounded-2xl rounded-br-md px-4 py-2.5`, with
 *    `--interactive: 0 98 204` = #0062CC in `src/app/globals.css` — in light AND dark. Android used Material `primary`, a pale periwinkle in the dark scheme;
 *  - the Explore feed's "following" tab: the live Web feed reads `reviews.tabFollowing` (`src/lib/i18n/w2/reviews.ts`): vi «Đang follow», en «Following».
 */
class WebVisualParityTest {

    private fun file(rel: String): String {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null && !File(dir, "app/src/main").exists()) dir = dir.parentFile
        return File(dir!!, rel).readText()
    }

    @Test
    fun `the user bubble is the Web interactive blue with white text and the Web corners`() {
        val bubble = file("core/designsystem/src/main/java/com/tappyai/core/designsystem/component/TappyChatBubble.kt")
        assertTrue("#0062CC", bubble.contains("Color(0xFF0062CC)"))
        // 01/12: the layout follows iOS (owner: one design, not two) - iOS `ChatTheme.userBubbleRadius` 18 / `userBubbleSquareCorner` 4 (web
        // `rounded-br-[4px]`), 16/12 dp padding, 24 dp free on the left, the bubble hugs its text. Was 16/6 dp, 16/10 dp padding, 85% wide.
        assertTrue("iOS corners 18 / 4", bubble.contains("RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 4.dp, bottomStart = 18.dp)"))
        assertTrue("iOS padding 16 / 12", bubble.contains(".padding(horizontal = 16.dp, vertical = 12.dp)"))
        assertTrue("iOS Spacer(minLength: 24)", bubble.contains(".padding(start = 24.dp)"))
        assertTrue("white text", bubble.contains("StyledMessageContent(color = Color.White, content = content)"))
        assertTrue("no Material primary on the user bubble", !bubble.substringAfter("TappyChatRole.User ->").substringBefore("TappyChatRole.Assistant ->").contains("colorScheme.primary"))
    }

    @Test
    fun `the Explore tabs say what the iOS app says`() {
        // Owner 07/12 (iOS screenshot of Khám phá): «Theo dõi · Cho bạn · Mới nhất». This replaces the earlier web-wording pin
        // («Đang follow» / «Đề xuất»); the owner asked Android to match the iOS app.
        assertTrue(file("app/src/main/res/values-vi/strings_reviews.xml").contains("<string name=\"reviews_tab_following\">Theo dõi</string>"))
        assertTrue(file("app/src/main/res/values/strings_reviews.xml").contains("<string name=\"reviews_tab_following\">Following</string>"))
        assertEquals(1, Regex("""<string name="reviews_tab_for_you">Cho bạn</string>""").findAll(file("app/src/main/res/values-vi/strings_reviews.xml")).count())
    }
}
