package com.tappyai.app.consent

import com.tappyai.core.network.NetworkError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

// ── AI data consent (web `src/lib/ai/consent/aiDataConsent.ts`, `POST /api/ai-consent`; iOS `AIDataConsent`) ──────────────
//
// The server refuses an account's AI request with 403 `{"error":"ai_consent_required"}` (chat, translate, Messenger photos,
// clip upload) when the account used the iOS app and has not agreed to the CURRENT disclosure (or refused / withdrew).
// An account with no such record is not gated. There is no GET: the server never tells a client its state, so the app keeps
// the person's last answer on the device. (Since web 30/11 there IS a `GET /api/ai-consent`: Settings reads the server's own
// state and falls back to the device answer when it cannot; the server's 403 stays the authority for what is allowed.)
//
// Rules this file keeps:
//  - the version is the web's `AI_DATA_CONSENT_VERSION` (and iOS `AIDataConsent.currentVersion`): a different number is a 400;
//  - the app never sends the "asked" heartbeat (`granted: null`): that is iOS use only and would gate a web-only account.

/** Same number as web `AI_DATA_CONSENT_VERSION` = iOS `AIDataConsent.currentVersion`. Bump only with them (it asks everyone again). */
const val AI_CONSENT_VERSION = 2

/** The server's `error` for the 403. */
const val AI_CONSENT_REQUIRED = "ai_consent_required"

/** 403 + `ai_consent_required`, by status AND code - never by status alone (a 403 can also be an age gate). */
fun isAiConsentRequired(status: Int, code: String?): Boolean = status == 403 && code == AI_CONSENT_REQUIRED

/**
 * A failed call whose 403 named `ai_consent_required`. [com.tappyai.app.messaging.data.reasonedApiCall] keeps the server's named
 * reason of a 403 in `Http.message`; the plain mapper keeps only the status line, which cannot tell this 403 from any other.
 */
fun NetworkError.isAiConsentRequired(): Boolean = (this as? NetworkError.Http)?.let { isAiConsentRequired(it.code, it.message) } == true

/** What the person answered on this device. [decision]: "agreed" | "refused" | "withdrawn" (the server's own words). */
data class AiConsentRecord(val version: Int, val granted: Boolean, val decision: String, val decidedAtMs: Long)

/** [Undecided]: nothing stored, or an answer to an older disclosure (it does not carry over - same as the server's `stale`). */
enum class AiConsentState {
    Undecided, Granted, Refused, Withdrawn,

    /** The server's `stale`: the person agreed to an OLDER disclosure; the app asks again when an AI feature is used. */
    Stale,
}

/** What `GET /api/ai-consent` said: the mapped [state] and the disclosure version the server enforces now. */
data class ServerAiConsent(val state: AiConsentState, val currentVersion: Int?)

/**
 * `GET /api/ai-consent` body -> [ServerAiConsent]; null when the body is unreadable or the state is a word this app does not know
 * (the caller then keeps the answer stored on the device). `web_only` (a native app never used) and `ios_unasked` both read as
 * "not asked yet" - the same word the web/iOS row shows. Pure.
 */
fun parseServerAiConsent(body: String?): ServerAiConsent? {
    if (body.isNullOrBlank()) return null
    val obj = try { consentJson.parseToJsonElement(body) as? JsonObject } catch (_: Exception) { null } ?: return null
    val state = when (obj["state"]?.jsonPrimitive?.contentOrNull) {
        "agreed" -> AiConsentState.Granted
        "refused" -> AiConsentState.Refused
        "withdrawn" -> AiConsentState.Withdrawn
        "stale" -> AiConsentState.Stale
        "web_only", "ios_unasked" -> AiConsentState.Undecided
        else -> return null
    }
    val version = obj["currentVersion"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()?.takeIf { it > 0 }
    return ServerAiConsent(state, version)
}

/** What the row shows: the server's word when it was read, otherwise the answer kept on the device. Pure. */
fun effectiveAiConsentState(server: AiConsentState?, local: AiConsentState): AiConsentState = server ?: local

/** The row's tap: a granted state offers "take it back"; every other one (incl. stale) opens the agreement sheet. */
fun aiConsentRowOffersWithdraw(state: AiConsentState): Boolean = state == AiConsentState.Granted

fun aiConsentStateOf(record: AiConsentRecord?, version: Int = AI_CONSENT_VERSION): AiConsentState = when {
    record == null || record.version != version -> AiConsentState.Undecided
    record.granted -> AiConsentState.Granted
    record.decision == DECISION_REFUSED -> AiConsentState.Refused
    else -> AiConsentState.Withdrawn
}

private val consentJson = Json { ignoreUnknownKeys = true; isLenient = true }

const val DECISION_AGREED = "agreed"
const val DECISION_REFUSED = "refused"
const val DECISION_WITHDRAWN = "withdrawn"

/**
 * The body of `POST /api/ai-consent`: `{granted, version}` plus, for a "no", `decision` ("refused" when the person said no to the
 * sheet, "withdrawn" when they took back an earlier yes - the server defaults to "withdrawn" without it). Pure, so the exact wire
 * shape is testable.
 */
fun aiConsentBody(granted: Boolean, withdrawing: Boolean, version: Int = AI_CONSENT_VERSION): String =
    if (granted) """{"granted":true,"version":$version}"""
    else """{"granted":false,"version":$version,"decision":"${if (withdrawing) DECISION_WITHDRAWN else DECISION_REFUSED}"}"""

/** The decision word to store for an answer. */
fun decisionFor(granted: Boolean, withdrawing: Boolean): String = when {
    granted -> DECISION_AGREED
    withdrawing -> DECISION_WITHDRAWN
    else -> DECISION_REFUSED
}

/** The `error` field of a failed body, or null (empty / not JSON / none). Pure. */
fun errorCodeOf(body: String?): String? {
    if (body.isNullOrBlank()) return null
    return try {
        (consentJson.parseToJsonElement(body) as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

/** Stored form of a record: `version|granted|decision|decidedAtMs`. Pure; an unreadable value is "nothing stored". */
fun AiConsentRecord.encode(): String = "$version|$granted|$decision|$decidedAtMs"

fun decodeAiConsentRecord(raw: String?): AiConsentRecord? {
    val parts = raw?.split('|') ?: return null
    if (parts.size != 4) return null
    val version = parts[0].toIntOrNull() ?: return null
    val granted = when (parts[1]) { "true" -> true; "false" -> false; else -> return null }
    val at = parts[3].toLongOrNull() ?: return null
    return AiConsentRecord(version, granted, parts[2], at)
}
