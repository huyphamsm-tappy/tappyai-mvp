package com.tappyai.app.chat.data

import com.tappyai.core.datastore.PreferencesDataSource
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/** The `responseStyle` object `/api/chat` reads (`route.ts`: `{tone, length}`; a string is ignored). */
@Serializable
data class ResponseStyleDto(val tone: String? = null, val length: String? = null)

/**
 * The tone and length the person chose in "Tappy biết" (web `tappy_response_style`, iOS `ResponseStyle`), kept on this
 * device and sent with every chat turn. Before this the chips were never stored or sent, so the choice changed nothing.
 */
@Singleton
class ResponseStyleStore @Inject constructor(private val preferences: PreferencesDataSource) {
    suspend fun tone(): String? = preferences.getString(TONE_KEY).first()
    suspend fun length(): String? = preferences.getString(LENGTH_KEY).first()

    suspend fun setTone(wire: String?) = put(TONE_KEY, wire)
    suspend fun setLength(wire: String?) = put(LENGTH_KEY, wire)

    private suspend fun put(key: String, wire: String?) {
        if (wire == null) preferences.remove(key) else preferences.setString(key, wire)
    }

    /** The style to send, or null when the person chose neither. */
    suspend fun current(): ResponseStyleDto? = wire(tone(), length())

    companion object {
        const val TONE_KEY = "tappy_response_tone"
        const val LENGTH_KEY = "tappy_response_length"
        val TONES = setOf("friendly", "neutral", "formal")
        val LENGTHS = setOf("short", "detailed")

        /** Same filter as iOS `ResponseStyle.wire`: only known values ride, nothing chosen = no field. */
        fun wire(tone: String?, length: String?): ResponseStyleDto? {
            val t = tone?.takeIf { it in TONES }
            val l = length?.takeIf { it in LENGTHS }
            return if (t == null && l == null) null else ResponseStyleDto(t, l)
        }
    }
}
