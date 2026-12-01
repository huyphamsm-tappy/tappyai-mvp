package com.tappyai.app.session

import android.content.Context
import com.tappyai.app.consent.AiConsentRepository
import com.tappyai.app.reviews.data.RealReviewsRepository
import com.tappyai.app.safety.SafetyRepository
import com.tappyai.core.designsystem.component.clearTappyImageCache
import com.tappyai.features.auth.data.AuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Registers the app's in-memory per-account holders in one [SessionScopedCaches] and clears them when the identity behind the session changes
 * (signing out, signing in as another account, an anonymous identity after a sign-out) - iOS c662e4a. Started once, by the root host.
 *
 * Authenticated pictures are one of them: the image cache holds pictures fetched with the previous person's signed links.
 */
@Singleton
class SessionDataResetter @Inject constructor(
    private val auth: AuthRepository,
    reviews: RealReviewsRepository,
    consent: AiConsentRepository,
    safety: SafetyRepository,
    @ApplicationContext appContext: Context,
) {
    val caches = SessionScopedCaches().also {
        it.register("reviews") { reviews.clearAccountData() }
        it.register("ai-consent-server-state") { consent.clearAccountData() }
        it.register("blocked-users") { safety.clearAccountData() }
        it.register("images") { clearTappyImageCache(appContext) }
    }
    private val guard = SessionIdentityGuard { caches.clearAll() }
    private val started = AtomicBoolean(false)

    fun start(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return
        scope.launch { auth.sessionUserId.distinctUntilChanged().collect { guard.onUserId(it) } }
    }
}
