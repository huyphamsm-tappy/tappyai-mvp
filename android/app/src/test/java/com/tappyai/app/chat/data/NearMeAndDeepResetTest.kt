package com.tappyai.app.chat.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/12 (iOS `NearMeRequest` / `DeepResetHeader`): a "near me" question asks for a NEW fix; the server's Deep Research reset day is shown as one fixed sentence. */
class NearMeAndDeepResetTest {
    @Test fun nearMeQuestionsAreRecognisedWithOrWithoutAccents() {
        for (q in listOf("Quán phở gần tôi", "quan pho gan toi", "tìm quanh đây", "Tìm quanh đây giúp mình", "cafe near me", "Nearby hotels", "Quán nào quanh tôi?", "xung quanh mình có gì ăn"))
            assertTrue(q, NearMeRequest.matches(q))
    }

    @Test fun otherQuestionsKeepTheLastKnownFix() {
        for (q in listOf("", "Hà Nội có gì chơi", "kế hoạch đi Đà Lạt 3 ngày", "gần gũi là gì", "quanh quanh", "nearbyx"))
            assertFalse(q, NearMeRequest.matches(q))
    }

    @Test fun theResetDayIsOnlyAValidIsoDate() {
        assertEquals("2026-12-01", DeepResetHeader.date(" 2026-12-01 "))
        for (bad in listOf(null, "", "2026-13-01", "2026-12-32", "2026-1-01", "20261201", "abcd-ef-gh", "2026-12-01x", "<b>2026-12</b>")) assertNull("$bad", DeepResetHeader.date(bad))
        assertEquals("01/12/2026", DeepResetHeader.displayDate("2026-12-01"))
    }

    @Test fun theChatReadsTheHeaderAndTheScreenShowsOneFixedSentenceWithoutACount() {
        val repo = File("src/main/java/com/tappyai/app/chat/data/RealChatRepository.kt").readText()
        assertTrue(repo.contains("DeepResetHeader.date(response.header(DeepResetHeader.NAME))"))
        assertTrue(repo.contains("NearMeRequest.matches(asked)) location.fresh() else location.lastKnown()"))
        val vi = File("src/main/res/values-vi/strings_chat.xml").readText()
        val en = File("src/main/res/values/strings_chat.xml").readText()
        for (s in listOf(vi, en)) {
            val line = s.lines().first { it.contains("chat_deep_exhausted") }
            assertEquals("only the date is a placeholder", 1, Regex("%\\d\\$").findAll(line).count())
        }
    }

    @Test fun theFreshFixAsksNothingWithoutThePermissionAndFallsBackToTheLastKnown() {
        val src = File("src/main/java/com/tappyai/app/chat/data/ChatLocationSource.kt").readText()
        val fresh = src.substringAfter("suspend fun fresh(").substringBefore("private companion")
        assertTrue(fresh.contains("if (!granted()) return null"))
        assertTrue(fresh.contains("?: lastKnown()"))
        assertTrue(fresh.contains("withTimeoutOrNull(timeoutMs)"))
    }
}
