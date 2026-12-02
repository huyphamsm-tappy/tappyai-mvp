package com.tappyai.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.tappyai.core.common.SafeUrl

/**
 * Opens a link that came from OUTSIDE (a partner feed, a model's answer, another user's post, a place's website) in the system browser —
 * only when it passes the one address gate (http/https, public host, no credentials, ≤2000, not another AI product).
 * Never throws: a phone with no browser, or an address the gate refuses, simply does nothing. Returns whether a browser was started.
 *
 * Security review 02/12: a raw `Intent(ACTION_VIEW, Uri.parse(x))` on an outside string can open `intent:`, `file:`, `content:` or an
 * internal address, and with no try/catch it also crashes the app when nothing can handle it.
 */
fun openSafeWebUrl(context: Context, raw: String?): Boolean {
    val url = SafeUrl.safeWebUrl(raw) ?: return false
    return runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}
