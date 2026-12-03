package com.tappyai.core.network

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "This needs an account" - raised once by [AccountRequiredInterceptor] when the server answers a closed route
 * with 401 `login_required` (no session) or 403 `account_required` (an anonymous session), so the app can open
 * the sign-in screen over whatever the person is looking at (web: `redirectIfAccountRequired`; iOS: the same).
 *
 * Throttled: a screen that fires several requests at once, or a retry loop, must not stack sign-in screens.
 * Nothing is raised again within [THROTTLE_MS] of the last raise.
 */
@Singleton
class AccountRequiredSignal(
    private val nowMs: () -> Long,
) {
    @Inject constructor() : this({ System.currentTimeMillis() })

    private val mutableEvents = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Replays the last raise to a collector that starts late (a 401 can arrive before the host is listening); [acknowledge] clears it once handled. */
    val events: SharedFlow<Unit> = mutableEvents

    /** The host has opened sign-in for the raise it received: a later collector must not open it a second time. */
    fun acknowledge() = mutableEvents.resetReplayCache()

    private var lastRaisedAt: Long? = null

    /** @return true when an event was emitted, false when it was swallowed by the throttle. */
    @Synchronized
    fun raise(): Boolean {
        val now = nowMs()
        val last = lastRaisedAt
        if (last != null && now - last in 0 until THROTTLE_MS) return false
        lastRaisedAt = now
        return mutableEvents.tryEmit(Unit)
    }

    companion object {
        const val THROTTLE_MS = 20_000L
    }
}
