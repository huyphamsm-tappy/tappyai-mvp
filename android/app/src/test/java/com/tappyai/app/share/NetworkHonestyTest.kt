package com.tappyai.app.share

import com.tappyai.core.network.NetworkAvailability
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.ioFailure
import com.tappyai.core.network.safeApiCall
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * 2026-11-30: the app said "Khong co ket noi mang" while the phone had wifi (the test server was
 * simply unreachable). A connection failure on an ONLINE phone now says the server can't be
 * reached; only a phone with no internet-capable network says "no connection".
 */
class NetworkHonestyTest {

    @Test
    fun `the decision depends on the phone being online, not on the exception`() {
        assertEquals(NetworkError.ServerUnreachable, ioFailure(deviceOnline = true))
        assertEquals(NetworkError.NoConnectivity, ioFailure(deviceOnline = false))
    }

    @Test
    fun `safeApiCall maps an IOException by the simulated network state`() = runBlocking {
        try {
            NetworkAvailability.setProbe { true }
            val online = safeApiCall<String> { throw IOException("refused") } as NetworkResult.Error
            assertEquals(NetworkError.ServerUnreachable, online.error)
            NetworkAvailability.setProbe { false }
            val offline = safeApiCall<String> { throw IOException("none") } as NetworkResult.Error
            assertEquals(NetworkError.NoConnectivity, offline.error)
            // a failing probe never blames the phone
            NetworkAvailability.setProbe { error("boom") }
            assertEquals(NetworkError.ServerUnreachable, (safeApiCall<String> { throw IOException() } as NetworkResult.Error).error)
        } finally {
            NetworkAvailability.setProbe { true }
        }
    }

    @Test
    fun `plan share does not call an unreachable server offline`() {
        assertEquals(PlanShareOutcome.Failed, RealPlanShareRepository.outcomeOf(NetworkError.ServerUnreachable))
        assertEquals(PlanShareOutcome.Offline, RealPlanShareRepository.outcomeOf(NetworkError.NoConnectivity))
    }

    private fun keys(path: String): Map<String, String> =
        Regex("""<string name="([^"]+)"[^>]*>([^<]*)</string>""").findAll(File(path).readText())
            .associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun `the two sentences exist in vi and en with the agreed wording`() {
        val en = keys("src/main/res/values/strings_common.xml")
        val vi = keys("src/main/res/values-vi/strings_common.xml")
        assertEquals("Can\\'t reach the TappyAI server. Please try again later.", en["network_error_server_unreachable"])
        assertEquals("Không kết nối được tới máy chủ TappyAI. Vui lòng thử lại sau.", vi["network_error_server_unreachable"])
        val authEn = keys("../features/auth/src/main/res/values/strings.xml")
        val authVi = keys("../features/auth/src/main/res/values-vi/strings.xml")
        assertEquals(en["network_error_server_unreachable"], authEn["auth_error_server_unreachable"])
        assertEquals(vi["network_error_server_unreachable"], authVi["auth_error_server_unreachable"])
        assertEquals("Không có kết nối mạng. Vui lòng kiểm tra và thử lại.", keys("src/main/res/values-vi/strings_chat.xml")["chat_error_connection"])
    }

    @Test
    fun `every no-connectivity key and the connection keys are in both languages`() {
        val res = File("src/main/res")
        val enAll = res.resolve("values").listFiles()!!.filter { it.name.endsWith(".xml") }.flatMap { keys(it.path).entries }.associate { it.key to it.value }
        val viAll = res.resolve("values-vi").listFiles()!!.filter { it.name.endsWith(".xml") }.flatMap { keys(it.path).entries }.associate { it.key to it.value }
        val wanted = enAll.keys.filter { it.endsWith("_error_no_connectivity") || it == "chat_error_connection" || it == "network_error_server_unreachable" }
        assertTrue(wanted.size >= 15)
        for (k in wanted) assertTrue("missing in values-vi: $k", k in viAll)
        // No wording says "no internet" for a failure on an online phone
        assertFalse(enAll.getValue("chat_error_connection").contains("Connection error"))
    }

    @Test
    fun `every error mapper handles the unreachable case`() {
        val dir = File("src/main/java/com/tappyai/app")
        val mappers = dir.walkTopDown().filter { it.name.endsWith("ErrorMessages.kt") && it.readText().contains("NetworkError.NoConnectivity") }.toList()
        assertTrue(mappers.size >= 13)
        for (m in mappers) assertTrue("${m.name} lacks ServerUnreachable", m.readText().contains("NetworkError.ServerUnreachable"))
    }
}
