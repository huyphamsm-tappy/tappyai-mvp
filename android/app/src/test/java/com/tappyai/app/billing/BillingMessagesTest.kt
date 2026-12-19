package com.tappyai.app.billing

import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.tappyai.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Billing errors become plain sentences (vi + en), and no internal code or term leaks into them. */
class BillingMessagesTest {

    private fun root(): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null && !File(dir, "app/src/main").exists()) dir = dir.parentFile
        return File(dir!!, "app/src/main")
    }

    private fun strings(path: String): Map<String, String> =
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(File(root(), path).readText())
            .associate { it.groupValues[1] to it.groupValues[2] }

    private val vi get() = strings("res/values-vi/strings_billing.xml")
    private val en get() = strings("res/values/strings_billing.xml")

    @Test fun `a cancelled purchase is silent and success needs no error`() {
        assertNull(BillingMessages.forResponseCode(BillingResponseCode.USER_CANCELED))
        assertNull(BillingMessages.forResponseCode(BillingResponseCode.OK))
    }

    @Test fun `codes map to the right sentence`() {
        for (c in listOf(BillingResponseCode.SERVICE_UNAVAILABLE, BillingResponseCode.SERVICE_DISCONNECTED, BillingResponseCode.NETWORK_ERROR, BillingResponseCode.SERVICE_TIMEOUT)) {
            assertEquals(R.string.billing_error_unavailable, BillingMessages.forResponseCode(c))
        }
        assertEquals(R.string.billing_error_not_supported, BillingMessages.forResponseCode(BillingResponseCode.BILLING_UNAVAILABLE))
        assertEquals(R.string.billing_error_not_supported, BillingMessages.forResponseCode(BillingResponseCode.FEATURE_NOT_SUPPORTED))
        assertEquals(R.string.billing_error_item, BillingMessages.forResponseCode(BillingResponseCode.ITEM_UNAVAILABLE))
        assertEquals(R.string.billing_error_already_owned, BillingMessages.forResponseCode(BillingResponseCode.ITEM_ALREADY_OWNED))
        // developer error / unknown codes never show a code, just the generic sentence
        for (c in listOf(BillingResponseCode.DEVELOPER_ERROR, BillingResponseCode.ERROR, BillingResponseCode.ITEM_NOT_OWNED, 999, -42)) {
            assertEquals(R.string.billing_error_generic, BillingMessages.forResponseCode(c))
        }
        for (c in -3..15) if (c != 0 && c != 1) assertNotNull("code $c", BillingMessages.forResponseCode(c))
    }

    @Test fun `Vietnamese and English carry the same keys and none is empty`() {
        assertTrue(vi.isNotEmpty())
        assertEquals(en.keys, vi.keys)
        for ((k, v) in vi + en) assertTrue("$k is empty", v.isNotBlank())
        for (r in listOf("billing_error_unavailable", "billing_error_not_supported", "billing_error_item", "billing_error_already_owned", "billing_error_generic", "billing_verify_failed", "billing_pending", "billing_success", "billing_buy")) {
            assertTrue("missing $r", r in vi.keys)
        }
    }

    @Test fun `no internal code, no store-objectionable word, no per-day count, in either language`() {
        val banned = listOf(
            "billingresponse", "response code", "mã lỗi", "error code", "debug", "developer_error", "service_", "item_", "purchasetoken",
            "web", "trình duyệt", "browser", "stripe", "sepay", "vietqr", "bank", "ngân hàng", "chuyển khoản", "tappyai.com",
            "cheaper", "rẻ hơn", "unlimited", "không giới hạn", "apple", "app store",
        )
        for ((locale, table) in listOf("vi" to vi, "en" to en)) {
            for ((key, value) in table) {
                val text = value.lowercase()
                for (word in banned) assertFalse("$locale/$key contains \"$word\"", text.contains(word))
                assertFalse("$locale/$key shows a number", Regex("""\d""").containsMatchIn(text))
            }
        }
    }
}
