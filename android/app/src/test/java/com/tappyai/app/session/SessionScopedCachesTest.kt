package com.tappyai.app.session

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 01/12 (iOS c662e4a): another account, or a sign-out, drops what the app kept in memory about the previous person. The decision is pure
 * ([SessionIdentityGuard]); the holders register in [SessionScopedCaches].
 */
class SessionScopedCachesTest {
    private class Probe { var cleared = 0 }

    private fun guard(p: Probe) = SessionIdentityGuard { p.cleared++ }

    @Test fun theFirstIdAndTheSameIdAnnouncedAgainClearNothing() {
        val p = Probe(); val g = guard(p)
        g.onUserId("a"); g.onUserId("a"); g.onUserId("a")
        assertEquals(0, p.cleared)
    }

    @Test fun anotherAccountClearsOnce() {
        val p = Probe(); val g = guard(p)
        g.onUserId("a"); g.onUserId("b"); g.onUserId("b")
        assertEquals(1, p.cleared)
    }

    @Test fun aSignOutClearsAndTheAnonymousIdentityAfterItClearsNothingMore() {
        val p = Probe(); val g = guard(p)
        g.onUserId("a"); g.onUserId(null); g.onUserId("anon-1")
        assertEquals(1, p.cleared)
    }

    @Test fun signingBackInAsTheSameAccountAfterASignOutDoesNotClearAgain() {
        val p = Probe(); val g = guard(p)
        g.onUserId("a"); g.onUserId(null); g.onUserId("a")
        assertEquals(1, p.cleared)
    }

    @Test fun aColdStartWithNoSessionClearsNothing() {
        val p = Probe(); val g = guard(p)
        g.onUserId(null); g.onUserId("a")
        assertEquals(0, p.cleared)
    }

    @Test fun clearAllRunsEveryHolderEvenWhenOneThrowsAndReportsTheOnesCleared() {
        val caches = SessionScopedCaches()
        var a = 0; var c = 0
        caches.register("a") { a++ }
        caches.register("boom") { error("x") }
        caches.register("c") { c++ }
        assertEquals(listOf("a", "c"), caches.clearAll())
        assertEquals(1, a); assertEquals(1, c)
    }

    @Test fun registeringTheSameNameTwiceKeepsTheLatest() {
        val caches = SessionScopedCaches()
        var first = 0; var second = 0
        caches.register("x") { first++ }
        caches.register("x") { second++ }
        caches.clearAll()
        assertEquals(0, first); assertEquals(1, second)
        assertEquals(listOf("x"), caches.names)
    }

    @Test fun theResetterIsStartedByTheRootHostAndCoversTheAccountHolders() {
        val resetter = File("src/main/java/com/tappyai/app/session/SessionDataResetter.kt").readText()
        for (name in listOf("reviews", "ai-consent-server-state", "blocked-users", "images")) assertTrue(name, resetter.contains("register(\"$name\")"))
        assertTrue(File("src/main/java/com/tappyai/app/navigation/AppNavHostViewModel.kt").readText().contains("sessionDataResetter.start(viewModelScope)"))
    }

    @Test fun everySingletonThatKeepsPerAccountStateInMemoryHasAClearHook() {
        for (f in listOf(
            "src/main/java/com/tappyai/app/reviews/data/RealReviewsRepository.kt",
            "src/main/java/com/tappyai/app/consent/AiConsentRepository.kt",
            "src/main/java/com/tappyai/app/safety/SafetyRepository.kt",
        )) assertTrue(f, File(f).readText().contains("fun clearAccountData()"))
    }
}
