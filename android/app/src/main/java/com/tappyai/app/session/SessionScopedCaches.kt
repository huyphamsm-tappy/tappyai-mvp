package com.tappyai.app.session

import java.util.concurrent.CopyOnWriteArrayList

/**
 * iOS c662e4a ("signing out or switching account rebuilds every tab root and clears cached GET answers - the Chat tab kept the previous
 * account's conversation"): everything the app keeps IN MEMORY about the signed-in person is registered here, and cleared the moment the
 * identity behind the session changes.
 *
 * Screens are already rebuilt by the root host (the session redirect pops the whole back stack, so their ViewModels go); what outlives them are
 * the @Singleton holders (the reviews cache with its "liked by me" marks, the account's AI-consent state, the block list) and the image cache
 * of authenticated pictures. Each registers a [clear] here; [SessionIdentityGuard] decides WHEN.
 */
class SessionScopedCaches {
    private val clearers = CopyOnWriteArrayList<Pair<String, () -> Unit>>()

    /** A holder of per-account data: [clear] must drop it all (it is called on any thread, and must not throw - a throw is swallowed). */
    fun register(name: String, clear: () -> Unit) {
        clearers.removeAll { it.first == name }
        clearers += name to clear
    }

    val names: List<String> get() = clearers.map { it.first }

    /** Clears every registered holder; one that fails does not stop the others. Returns the names that were cleared. */
    fun clearAll(): List<String> {
        val cleared = ArrayList<String>()
        for ((name, clear) in clearers) {
            if (runCatching(clear).isSuccess) cleared += name
        }
        return cleared
    }
}

/**
 * Decides when the registered holders are cleared, from the stream of user ids behind the session (`null` = signed out):
 *  - the first id seen is only recorded (a cold start has empty caches; the SDK also re-announces the SAME session every time the app comes
 *    back to the foreground, which must not clear anything);
 *  - a DIFFERENT id (another account, or an anonymous identity after a sign-out) clears;
 *  - `null` (signed out) clears once, and the next id after it clears nothing more (it is already empty).
 */
class SessionIdentityGuard(private val clearAll: () -> Unit) {
    private var last: String? = null

    @Synchronized
    fun onUserId(id: String?) {
        if (id == null) {
            if (last != null) { last = null; clearAll() }
            return
        }
        val previous = last
        last = id
        if (previous != null && previous != id) clearAll()
    }
}
