package com.tappyai.app.reviews.video

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import java.io.File

/**
 * Puts a downloaded MP4 into the device gallery: `Movies/TappyAI` through `MediaStore` — no storage permission from API 29,
 * the same approach as the QR card's "Download". Below API 29 the action is not offered (it would need the legacy storage
 * permission for one file), exactly like the QR sheet.
 */
object VideoGallerySaver {
    const val FOLDER = "Movies/TappyAI"

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** `TappyAI-<yyyyMMdd-HHmmss>.mp4` from the caller's clock — pure, so the name is testable. */
    fun displayName(timestamp: String): String = "TappyAI-$timestamp.mp4"

    /** Copies [file] into the gallery; true when the entry was completed. A half-written entry is deleted. */
    fun save(context: Context, file: File, displayName: String): Boolean {
        if (!isSupported()) return false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, FOLDER)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: error("no stream")
            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }
}
