package com.tappyai.app.billing

import com.android.billingclient.api.BillingClient.BillingResponseCode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The server decides: the app never grants and never acknowledges before the server verified a purchase. */
class PurchaseProcessorTest {

    private class FakeVerifier(var result: VerifyResult) : PurchaseVerifier {
        val calls = mutableListOf<PlayPurchase>()
        override suspend fun verify(purchase: PlayPurchase): VerifyResult {
            calls += purchase
            return result
        }
    }

    private fun purchase(productId: String = "tappy_promax_1m", purchased: Boolean = true, acknowledged: Boolean = false) =
        PlayPurchase(productId, "token-1", "GPA.1", purchased, acknowledged)

    private fun run(verifier: FakeVerifier, p: PlayPurchase, flagOn: Boolean, ackCode: Int = BillingResponseCode.OK): Pair<ProcessResult, List<String>> {
        val acked = mutableListOf<String>()
        val result = runBlocking { PurchaseProcessor(verifier) { acked += it; ackCode }.process(p, flagOn) }
        return result to acked
    }

    @Test fun `flag off sends nothing and acknowledges nothing`() {
        val v = FakeVerifier(VerifyResult.Granted("tappy", false))
        val (result, acked) = run(v, purchase(), flagOn = false)
        assertEquals(ProcessResult.Skipped, result)
        assertTrue(v.calls.isEmpty())
        assertTrue(acked.isEmpty())
    }

    @Test fun `a pending payment and an unknown product are skipped`() {
        val v = FakeVerifier(VerifyResult.Granted("tappy", false))
        assertEquals(ProcessResult.Skipped, run(v, purchase(purchased = false), true).first)
        assertEquals(ProcessResult.Skipped, run(v, purchase(productId = "tappy_milo_6m"), true).first)
        assertTrue(v.calls.isEmpty())
    }

    @Test fun `a verified purchase is acknowledged by the app once`() {
        val v = FakeVerifier(VerifyResult.Granted("tappy", serverAcknowledged = false))
        val (result, acked) = run(v, purchase(), true)
        assertEquals(ProcessResult.Activated, result)
        assertEquals(listOf("token-1"), acked)
        assertEquals("tappy_promax_1m", v.calls.single().productId)
    }

    @Test fun `no second acknowledge when the server or Play already did`() {
        assertTrue(run(FakeVerifier(VerifyResult.Granted("tappy", serverAcknowledged = true)), purchase(), true).second.isEmpty())
        assertTrue(run(FakeVerifier(VerifyResult.Granted("tappy", serverAcknowledged = false)), purchase(acknowledged = true), true).second.isEmpty())
    }

    @Test fun `a refused or unanswered purchase is never acknowledged`() {
        for (r in listOf(VerifyResult.Rejected, VerifyResult.Retry)) {
            val (result, acked) = run(FakeVerifier(r), purchase(), true)
            assertEquals(ProcessResult.NotActivated, result)
            assertTrue(acked.isEmpty())
        }
    }

    @Test fun `a failed acknowledge still leaves the verified plan active`() {
        val (result, _) = run(FakeVerifier(VerifyResult.Granted("coco", false)), purchase(), true, ackCode = BillingResponseCode.ERROR)
        assertEquals(ProcessResult.Activated, result)
    }

    @Test fun `server answers are read fail-closed`() {
        assertEquals(VerifyResult.Retry, VerifyOutcome.forHttpStatus(401))
        assertEquals(VerifyResult.Retry, VerifyOutcome.forHttpStatus(404))
        assertEquals(VerifyResult.Retry, VerifyOutcome.forHttpStatus(503))
        assertEquals(VerifyResult.Retry, VerifyOutcome.forHttpStatus(429))
        assertEquals(VerifyResult.Rejected, VerifyOutcome.forHttpStatus(400))
        assertEquals(VerifyResult.Rejected, VerifyOutcome.forHttpStatus(409))
        assertEquals(VerifyResult.Granted("tappy", true), VerifyOutcome.forResponse(GoogleVerifyResponse(plan = "tappy", isPro = true, acknowledged = true)))
        assertEquals(VerifyResult.Granted(null, false), VerifyOutcome.forResponse(GoogleVerifyResponse(isPro = true)))
        assertEquals("an empty 200 is not a grant", VerifyResult.Retry, VerifyOutcome.forResponse(GoogleVerifyResponse()))
    }
}
