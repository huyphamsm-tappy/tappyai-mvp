package com.tappyai.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Whether the DEVICE has an internet-capable network right now. Used only to word a failed call
 * honestly: an IOException on a phone that is online means "the TappyAI server could not be
 * reached" (server down, refused, unreachable test host), not "no internet".
 *
 * Installed once from the Application; before that (and in unit tests) it reports "online" so a
 * failure is never wrongly blamed on the phone's connection.
 */
object NetworkAvailability {
    @Volatile
    private var probe: () -> Boolean = { true }

    fun install(context: Context) {
        val manager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        probe = {
            val network = manager.activeNetwork
            val caps = network?.let { manager.getNetworkCapabilities(it) }
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
    }

    /** For tests. */
    fun setProbe(p: () -> Boolean) {
        probe = p
    }

    fun isOnline(): Boolean = try {
        probe()
    } catch (_: Exception) {
        true
    }
}

/**
 * Pure. A connection-level failure (IOException other than a timeout): the phone has no network
 * at all -> [NetworkError.NoConnectivity]; the phone is online but the call did not get through ->
 * [NetworkError.ServerUnreachable].
 */
fun ioFailure(deviceOnline: Boolean): NetworkError =
    if (deviceOnline) NetworkError.ServerUnreachable else NetworkError.NoConnectivity
