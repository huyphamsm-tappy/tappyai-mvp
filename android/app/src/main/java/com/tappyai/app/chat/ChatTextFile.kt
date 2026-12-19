package com.tappyai.app.chat

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Plain text files in the chat (web `src/lib/chat/textFile.ts`, owner 20/11/2026: «Tappy cannot read a Markdown or a Notepad file»; iOS
 * `ChatTextFile`, 29/11). A .txt / .md / .csv / .tsv / .json / .log file chosen in the Files picker is READ ON THE PHONE and its text is put
 * into the message as a fenced block after the person's own words. Nothing is uploaded: it travels as ordinary message text, under the same
 * 24 000-character message limit the server has.
 */
object ChatTextFile {
    /** Under the server's 24 000-character message limit, leaving room for what the person types. */
    const val MAX_CHARS = 20_000
    const val MAX_READ_BYTES = 400_000
    /** The server's message limit, and the room kept for the person's own words. */
    const val MESSAGE_LIMIT = 24_000
    const val RESERVED_FOR_TYPING = 300
    const val BLOCK_OVERHEAD = 200

    private val extensions = setOf("txt", "text", "md", "markdown", "csv", "tsv", "json", "log")

    /** Whether a file is a plain text file, by its extension (the type a phone reports for these varies). */
    fun isTextFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in extensions

    private fun strictUtf8(bytes: ByteArray, offset: Int, length: Int): String? = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, offset, length)).toString()
    } catch (_: CharacterCodingException) {
        null
    }

    /** What Notepad and other editors write: UTF-8 (with or without a mark), UTF-16 with a mark, or an old ANSI file (Windows-1258 for Vietnamese). */
    fun decode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val b = data
        if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) return String(b, 3, b.size - 3, Charsets.UTF_8)
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        strictUtf8(b, 0, b.size)?.let { return it }
        // A file cut at a byte count can end inside a multi-byte character: if dropping up to 3 trailing bytes makes it valid UTF-8, it IS UTF-8.
        for (cut in 1..3) {
            if (b.size > cut) strictUtf8(b, 0, b.size - cut)?.let { return it }
        }
        return runCatching { String(b, Charset.forName("windows-1258")) }.getOrElse { String(b, Charsets.UTF_8) }
    }

    private fun oneLine(s: String): String =
        s.replace(Regex("[\\r\\n\\t]+"), " ").replace(Regex("\\s+"), " ").trim().take(120)

    /** The block that goes into the message: a line with the name, then the text inside a fence longer than any run of backticks in it (so the text cannot close the fence early). */
    fun block(name: String, content: String, truncated: Boolean): String {
        var longest = 0
        var run = 0
        for (ch in content) { if (ch == '`') { run++; longest = maxOf(longest, run) } else run = 0 }
        val fence = "`".repeat(maxOf(3, longest + 1))
        val label = oneLine(name).ifEmpty { "file" }
        return "\n\n📎 $label${if (truncated) " (truncated)" else ""}\n$fence\n$content\n$fence\n"
    }

    sealed interface Result {
        data class Ok(val block: String, val truncated: Boolean) : Result
        /** Unreadable, empty or binary. */
        data object Unreadable : Result
        /** The message has no room left for this file. */
        data object NoRoom : Result
    }

    /** Reads a chosen text file. Never throws. [room] = how many characters the message can still take: the text is cut to fit, and no room is a refusal. */
    fun read(data: ByteArray, name: String, room: Int): Result {
        val maxCharsHere = minOf(MAX_CHARS, room - BLOCK_OVERHEAD)
        if (maxCharsHere < 200) return Result.NoRoom
        val raw = if (data.size > MAX_READ_BYTES) data.copyOf(MAX_READ_BYTES) else data
        if (raw.isEmpty()) return Result.Unreadable
        val utf16 = raw.size >= 2 && ((raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte()) || (raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()))
        if (raw.any { it == 0.toByte() } && !utf16) return Result.Unreadable
        var text = decode(raw).replace("\r\n", "\n").replace("\r", "\n")
        if (text.isBlank()) return Result.Unreadable
        val truncated = text.length > maxCharsHere || data.size > MAX_READ_BYTES
        if (text.length > maxCharsHere) text = text.take(maxCharsHere)
        return Result.Ok(block(name, text, truncated), truncated)
    }
}
