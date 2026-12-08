package com.tappyai.app.reviews.video

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Makes a smaller copy of a picked clip before it is uploaded (Media3 Transformer): H.264 + AAC MP4, 720p on the short side,
 * rotation kept upright, audio kept. Written into [cacheDir]/[DIR]; the caller deletes the copy once it is uploaded or abandoned.
 *
 * Best effort, never a blocker: [compress] returns null for a small clip, a failed export or an unreadable file, and the caller
 * then uploads the original ([ClipCompression.pickUpload] decides between the two files). Cancelling the calling coroutine stops
 * the export and deletes the partial file.
 */
@Singleton
class VideoCompressor @Inject constructor(@ApplicationContext private val context: Context) {

    private val dir: File get() = File(context.cacheDir, DIR)

    /** Removes copies left behind by a crash or a killed process (nothing else writes here). */
    fun sweepStale() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }

    /**
     * The compressed copy of [input] (a file Uri), or null when [sizeBytes] is not above the threshold or the export did not
     * produce a copy. [onProgress] gets 0..100.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun compress(input: Uri, sizeBytes: Long, mustConvert: Boolean = false, onProgress: (Int) -> Unit = {}): File? {
        if (!ClipCompression.shouldCompress(sizeBytes, mustConvert)) return null
        val (w, h, rot) = withContext(Dispatchers.IO) { readSize(input) }
        val startedMs = System.currentTimeMillis()
        Log.i(TAG, "start sizeBytes=$sizeBytes src=${w}x$h rot=$rot target=${ClipCompression.targetSize(w, h, rot)}")
        sweepStale()
        val out = withContext(Dispatchers.IO) { dir.mkdirs(); File(dir, "clip-${System.currentTimeMillis()}.mp4") }
        val effects = mutableListOf<Effect>()
        ClipCompression.targetSize(w, h, rot)?.let { (tw, th) ->
            effects += Presentation.createForWidthAndHeight(tw, th, Presentation.LAYOUT_SCALE_TO_FIT)
        }
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(input))
            .setEffects(Effects(emptyList(), effects))
            .build()

        // Transformer must be driven from one thread with a Looper: the main one.
        return withContext(Dispatchers.Main) {
            try {
                val ok = suspendCancellableCoroutine { cont ->
                    val listener = object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            Log.w(TAG, "export failed: ${exportException.errorCodeName}")
                            if (cont.isActive) cont.resume(false)
                        }
                    }
                    val t = Transformer.Builder(context)
                        .setVideoMimeType(MimeTypes.VIDEO_H264)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .addListener(listener)
                        .build()
                    cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { t.cancel() } }
                    t.start(edited, out.absolutePath)
                    // Progress: Transformer is polled, it does not push.
                    val holder = ProgressHolder()
                    val handler = Handler(Looper.getMainLooper())
                    val tick = object : Runnable {
                        override fun run() {
                            if (!cont.isActive) return
                            if (t.getProgress(holder) != Transformer.PROGRESS_STATE_NOT_STARTED) onProgress(holder.progress.coerceIn(0, 100))
                            handler.postDelayed(this, PROGRESS_POLL_MS)
                        }
                    }
                    handler.post(tick)
                }
                Log.i(TAG, "done ok=$ok fromBytes=$sizeBytes toBytes=${out.length()} seconds=${(System.currentTimeMillis() - startedMs) / 1000.0}")
                if (ok && out.length() > 0) out else { out.delete(); null }
            } catch (e: CancellationException) {
                out.delete()
                throw e
            } catch (e: Exception) {
                out.delete()
                null
            }
        }
    }

    /** The MIME of the clip's first picture track (e.g. "video/avc", "video/av01"), or null when it cannot be read. */
    fun videoMimeOf(file: File): String? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount)
                .map { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it != null && it.startsWith("video/") }
        } catch (e: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    /** Width, height and container rotation of the clip; zeros when unreadable (then no resize effect, only the re-encode). */
    private fun readSize(input: Uri): Triple<Int, Int, Int> {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(input.path)
            fun num(key: Int) = r.extractMetadata(key)?.toIntOrNull() ?: 0
            Triple(
                num(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                num(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                num(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION),
            )
        } catch (e: Exception) {
            Triple(0, 0, 0)
        } finally {
            r.release()
        }
    }

    companion object {
        const val DIR = "clip-compress"
        private const val PROGRESS_POLL_MS = 300L
        private const val TAG = "ClipCompress"
    }
}
