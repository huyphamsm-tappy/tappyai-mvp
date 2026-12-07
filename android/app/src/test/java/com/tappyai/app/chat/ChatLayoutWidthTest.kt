package com.tappyai.app.chat

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 01/12 - the Android counterpart of iOS `ChatLayoutUITests` (owner UAT 30/11 on iOS: "one row asked for more room than the phone has and
 * widened the whole list; every answer was cut off on both sides, most of all a reopened history").
 *
 * Compose measures every child against its parent's bounded width, so a row cannot widen the list the way a non-lazy SwiftUI stack did; what CAN
 * still push a block past the screen is a fixed or minimum width bigger than the screen, a forced `requiredWidth`, an unbounded wrap, or a
 * sideways scroller wrapped around a whole answer. There is no Robolectric / UI test runner in this module's JUnit setup, so the rule is checked
 * on the source of every file that draws a chat message: no such construct in them, the list itself is bounded to the screen, and a sideways
 * scroll lives only in the few blocks meant to scroll (code block, table, chip rows, carousels, day tabs, the comparison sheet).
 * The 720 px test phone is 360-412 dp wide: nothing may ask for 360 dp or more of fixed width.
 */
class ChatLayoutWidthTest {
    private fun root(): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null && !File(dir, "app/src/main").exists()) dir = dir.parentFile
        return dir!!
    }

    private fun chatFiles(): List<File> {
        val r = root()
        val chat = File(r, "app/src/main/java/com/tappyai/app/chat").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val ds = listOf("TappyMarkdown.kt", "MarkdownTableLayout.kt", "TappyChatBubble.kt", "TappyImage.kt")
            .map { File(r, "core/designsystem/src/main/java/com/tappyai/core/designsystem/component/$it") }
        return chat + ds
    }

    private fun code(f: File) = f.readLines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") || it.trimStart().startsWith("/*") }

    private val bigDp = Regex("""\.(width|size|widthIn\(min\s*=|requiredWidth|requiredSize|defaultMinSize\(minWidth\s*=)\s*\(?\s*(\d+(?:\.\d+)?)\.dp""")

    @Test fun noChatBlockAsksForAFixedOrMinimumWidthOfAScreenOrMore() {
        val offenders = ArrayList<String>()
        for (f in chatFiles()) for ((i, line) in code(f).withIndex()) {
            for (m in bigDp.findAll(line)) if (m.groupValues[2].toDouble() >= 360.0) offenders += "${f.name}: ${line.trim()} (#$i)"
        }
        assertEquals("a fixed width of 360 dp or more in a chat block: $offenders", emptyList<String>(), offenders)
    }

    @Test fun noChatBlockForcesItsWidthOrWrapsUnbounded() {
        val offenders = ArrayList<String>()
        for (f in chatFiles()) for (line in code(f)) {
            if (line.contains("requiredWidth") || line.contains("requiredSize") || line.contains("unbounded = true")) offenders += "${f.name}: ${line.trim()}"
        }
        assertEquals("$offenders", emptyList<String>(), offenders)
    }

    @Test fun theMessageListIsBoundedToTheScreenAndTheColumn() {
        val screen = File(root(), "app/src/main/java/com/tappyai/app/chat/ChatScreen.kt").readText()
        val list = screen.substringAfter("LazyColumn(").substringBefore("contentPadding")
        assertTrue("the list fills the width it is given, no more", list.contains("Modifier.fillMaxSize()"))
        assertTrue("the column is held to the content width", screen.contains(".widthIn(max = TappyContainers.content)"))
        assertTrue("no sideways scroll on the list itself", !list.contains("horizontalScroll"))
    }

    @Test fun aSidewaysScrollerLivesOnlyInTheBlocksMeantToScroll() {
        val allowed = setOf(
            "ChatScreen.kt", // staged attachments strip above the composer, the mode chips row
            "PlaceCard.kt", // the place carousel and its chips
            "PresentationBlocksView.kt", // wide comparison table
            "SubjectViews.kt", // the swipeable gallery row, 168 dp tiles with the next one peeking in (iOS 3ce8bf7 / 4a70506)
            "MediaBlocksView.kt", // the strip of news pictures (200 dp cards, as iOS)
            "ShoppingComparisonSheet.kt", // the comparison sheet
            "TripPlanCard.kt", // the day tabs
            "TappyMarkdown.kt", // a code block and a table wider than the column
        )
        val users = chatFiles().filter { f -> code(f).any { it.contains(".horizontalScroll(") } }.map { it.name }.toSet()
        assertTrue("a new sideways scroller outside the known blocks: ${users - allowed}", allowed.containsAll(users))
    }

    @Test fun theUserBubbleHugsItsTextAndKeepsTheLeftGutter() {
        val bubble = File(root(), "core/designsystem/src/main/java/com/tappyai/core/designsystem/component/TappyChatBubble.kt").readText()
        val user = bubble.substringAfter("TappyChatRole.User ->").substringBefore("TappyChatRole.Assistant ->")
        assertTrue(user.contains(".widthIn(max = TappyContainers.content)"))
        assertTrue(user.contains(".padding(start = 24.dp)"))
        assertTrue("the bubble is not forced to a width", !user.contains("fillMaxWidth("))
    }
}
