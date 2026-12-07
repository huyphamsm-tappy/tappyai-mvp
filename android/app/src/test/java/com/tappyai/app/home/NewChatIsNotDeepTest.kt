package com.tappyai.app.home

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UAT 07/12: the toolbar's "new chat" and the history's "start a chat" opened every chat as Deep Research (they reused the `deep = true` route). */
class NewChatIsNotDeepTest {
    private val src = File("src/main/java/com/tappyai/app/home/HomeShellScreen.kt").readText()

    @Test fun `new chat and start chat use the fresh route, not the deep one`() {
        assertTrue(src.contains("onNewChat = { navController.navigateToNewChat() }"))
        assertTrue(src.contains("onStartChat = { showHistory = false; navController.navigateToNewChat() }"))
        assertFalse("no new chat may open as Deep Research", src.contains("onNewChat = { navController.navigateToChatDeep() }"))
    }

    @Test fun `the fresh route carries no mode`() {
        val body = src.substringAfter("private fun NavHostController.navigateToNewChat()").substringBefore("private fun NavHostController.navigateToChatDeep()")
        assertTrue(body.contains("HomeRoute.Chat(fresh = System.currentTimeMillis())"))
        assertFalse(body.contains("deep = true"))
    }
}
