package com.tappyai.app.share.card

import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The QR card's panel carries both stores, each with its own scannable code (iOS ab66f66). */
class StoreCardTest {
    /**
     * The card draws exactly [qrMatrix]: read it back with zxing's own decoder (error correction included), so the code is proven to carry the page.
     * (The image detector is not used: a 4-pixel-per-module bitmap of version 4 is a harsh input for it and says nothing about the code.)
     */
    private fun decode(url: String): String {
        val m = qrMatrix(url)
        val bits = BitMatrix(m.size, m.size)
        for (r in m.indices) for (c in m.indices) if (m[r][c]) bits.set(c, r)
        return Decoder().decode(bits).text
    }

    @Test
    fun `the two store pages are the owner's links`() {
        assertEquals("https://apps.apple.com/vn/app/tappyai/id6816654420", StoreLinks.APP_STORE)
        assertEquals("https://play.google.com/store/apps/details?id=com.tappyai.app", StoreLinks.GOOGLE_PLAY)
    }

    @Test
    fun `the App Store code reads back to its own page`() {
        assertEquals(StoreLinks.APP_STORE, decode(StoreLinks.APP_STORE))
    }

    @Test
    fun `the Google Play code reads back to its own page`() {
        assertEquals(StoreLinks.GOOGLE_PLAY, decode(StoreLinks.GOOGLE_PLAY))
    }

    @Test
    fun `a code never gets a module smaller than one pixel and the quiet zone is counted`() {
        assertEquals(4, StoreCardLogic.modulePx(box = 200, modules = 37, quiet = 4))
        assertEquals(1, StoreCardLogic.modulePx(box = 10, modules = 37, quiet = 4))
        assertTrue(StoreCardLogic.modulePx(200, 33) >= 4)
    }

    @Test
    fun `the card draws both stores from the sheet copy and no longer gates on the Play badge`() {
        fun src(rel: String): String {
            var dir: File? = File(".").absoluteFile
            while (dir != null) {
                val f = File(dir, rel)
                if (f.isFile) return f.readText()
                dir = dir.parentFile
            }
            error("$rel not found")
        }
        val file = src("app/src/main/java/com/tappyai/app/share/card/ShareCardFile.kt")
        assertTrue(file.contains("StoreLinks.GOOGLE_PLAY") && file.contains("StoreLinks.APP_STORE"))
        assertTrue(!file.contains("GooglePlayCopy"))
        val card = src("app/src/main/java/com/tappyai/app/share/card/BrandedQrCard.kt")
        assertTrue(card.contains("drawStoresColumn("))
        val store = src("app/src/main/java/com/tappyai/app/share/card/StoreCard.kt")
        assertTrue(store.contains("drawStoreCell(apple = false") && store.contains("drawStoreCell(apple = true"))
    }
}
