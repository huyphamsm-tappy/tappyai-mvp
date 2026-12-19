package com.tappyai.app.chat.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 01/12 (iOS `EmergencyFrames` / `EmergencyCardView`, web `readSafetyAnnotation`): the `tappy.safety.v1` annotation is read from the `8:` frame and
 * drawn as a card; a number is 2-4 ASCII digits only, so nothing a model or a page wrote can become a dial string, and the app only OPENS the
 * dialer (ACTION_DIAL), never calls by itself.
 */
class EmergencyFramesTest {
    private fun line(cards: String, kind: String = "tappy.safety.v1") =
        """8:[{"kind":"$kind","v":1,"category":"CHILD_PROTECTION","cards":[$cards],"askedLocation":false,"lang":"vi"}]"""

    private val c111 = """{"hotlineId":"a","displayName":"Tong dai 111","phoneNumber":"111","operatingHours":"24/7","freeOfCharge":true,"sourceUrl":"https://x.vn"}"""
    private val c113 = """{"hotlineId":"b","displayName":"Cong an","phoneNumber":"113","sourceUrl":"https://x.vn"}"""

    @Test fun readsTheCardsOfAnAnnotation() {
        val ev = ChatStreamFrames.events(line("$c111,$c113"))
        assertEquals(1, ev.size)
        val cards = (ev.single() as ChatStreamEvent.Safety).cards
        assertEquals(listOf("111", "113"), cards.map { it.phoneNumber })
        assertEquals("24/7", cards[0].operatingHours)
        assertTrue(cards[0].freeOfCharge)
        assertNull(cards[1].operatingHours)
        assertFalse("an unstated cost is not guessed", cards[1].freeOfCharge)
    }

    @Test fun aNumberIsTwoToFourAsciiDigitsOnly() {
        for (bad in listOf("1", "12345", "11a", "+84", "0912 345", "tel:111", "111;", "١١١", "", " 111", "111\n")) {
            assertFalse("'$bad'", EmergencyFrames.isShortNumber(bad))
        }
        for (good in listOf("11", "111", "113", "1900")) assertTrue(good, EmergencyFrames.isShortNumber(good))
    }

    @Test fun aCardWithoutAUsableNumberOrNameIsDroppedAndNothingUsableGivesNoFrame() {
        val noNumber = """{"displayName":"X","phoneNumber":"+84123456789"}"""
        val noName = """{"displayName":"  ","phoneNumber":"113"}"""
        assertTrue(ChatStreamFrames.events(line("$noNumber,$noName")).isEmpty())
        val ev = ChatStreamFrames.events(line("$noNumber,$noName,$c113"))
        assertEquals(listOf("113"), (ev.single() as ChatStreamEvent.Safety).cards.map { it.phoneNumber })
    }

    @Test fun aDifferentKindIsNotASafetyCard() {
        assertTrue(ChatStreamFrames.events(line(c111, kind = "tappy.other.v1")).isEmpty())
    }

    @Test fun theDialUriCarriesOnlyDigitsAndAtMostSixCardsAreKept() {
        val many = (1..9).joinToString(",") { """{"displayName":"N$it","phoneNumber":"11$it"}""" }
        val cards = (ChatStreamFrames.events(line(many)).single() as ChatStreamEvent.Safety).cards
        assertEquals(EmergencyFrames.MAX_CARDS, cards.size)
        assertTrue(cards.all { it.telUri.removePrefix("tel:").all { ch -> ch in '0'..'9' } })
    }

    @Test fun theCardOnlyOpensTheDialerAndNeverCallsByItself() {
        val src = File("src/main/java/com/tappyai/app/chat/EmergencyCardView.kt").readText()
        assertTrue(src.contains("Intent.ACTION_DIAL"))
        assertFalse("no direct call", src.contains("Intent.ACTION_CALL") || src.contains("android.permission.CALL_PHONE"))
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("android.permission.CALL_PHONE"))
    }

    @Test fun theCardIsPlacedAfterThePresentationBlocksAndOnlyOnAFinishedReply() {
        val screen = File("src/main/java/com/tappyai/app/chat/ChatScreen.kt").readText()
        val at = screen.indexOf("EmergencyCardView(message.safetyCards")
        assertTrue(at > screen.indexOf("PresentationBlocksView(frame"))
        assertTrue(screen.substring(at - 120, at).contains("!isResponding"))
    }
}
