package com.tappyai.core.network

/**
 * The sentence the server wrote when its moderation refused a write (web 02–03/12): `content_blocked` (the text or picture broke a rule),
 * `moderation_unavailable` (the check could not run, try again) and `moderation_locked` (this account is locked from posting).
 * It is already worded for the person in the language of the request, so a screen shows it as it is — on EVERY write that moderation
 * guards (comment, review, group name, profile text, picture upload), not only on one screen. It must be looked at BEFORE the status code:
 * the same 403 means "creator only" on a group and "locked" here.
 *
 * Null when the error is not a moderation refusal or the server sent no sentence.
 */
fun NetworkError.moderationMessage(): String? {
    val http = this as? NetworkError.Http ?: return null
    if (http.serverCode !in MODERATION_CODES) return null
    return http.serverMessage?.trim()?.takeIf { it.isNotEmpty() }
}

private val MODERATION_CODES = setOf("content_blocked", "moderation_unavailable", "moderation_locked")
