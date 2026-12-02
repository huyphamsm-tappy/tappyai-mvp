package com.tappyai.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.HttpException

/** What the server wrote in a JSON error body (`{"error":"invalid_media","message":"…"}`); both null when there is none. */
data class ServerErrorBody(val code: String?, val message: String?) {
    companion object {
        private val NONE = ServerErrorBody(null, null)

        /** Reads the body of a failed call. Never throws; a body that is not a JSON object gives [NONE]. */
        fun of(e: HttpException): ServerErrorBody =
            runCatching { parse(e.response()?.errorBody()?.string()) }.getOrDefault(NONE)

        fun parse(text: String?): ServerErrorBody {
            if (text.isNullOrBlank()) return NONE
            val obj = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return NONE
            fun str(k: String) = (obj[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            // A server message is a sentence for the person; a very long one is a stack trace or an HTML page, not that.
            return ServerErrorBody(str("error"), str("message")?.takeIf { it.length <= 300 })
        }
    }
}
