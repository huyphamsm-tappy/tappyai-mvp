package com.tappyai.app.reviews.video

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File
import java.io.IOException

/** What the download screen shows (contract §4: POST starts the render, GET polls it, `?file=1` streams the MP4). */
sealed interface DownloadUi {
    data object Idle : DownloadUi
    data object Rendering : DownloadUi
    data class Receiving(val percent: Int) : DownloadUi
    data class Finished(val file: File) : DownloadUi
    data class Failed(val failure: DownloadFailure) : DownloadUi
}

/**
 * Orchestrates one download: ask for the render (cached per video + overlay version + username + branding, so a second
 * download is immediate), poll until `ready`, then stream the file into [target]. Saving it into the gallery is the
 * caller's step ([VideoGallerySaver]) so this stays free of Android classes.
 */
class ExploreVideoDownloader(
    private val remote: ExploreVideoRemote,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    suspend fun download(assetId: String, target: File, onUi: (DownloadUi) -> Unit): DownloadUi {
        val result = try {
            run(assetId, target, onUi)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            DownloadUi.Failed(DownloadFailure.Network)
        }
        onUi(result)
        return result
    }

    private suspend fun run(assetId: String, target: File, onUi: (DownloadUi) -> Unit): DownloadUi {
        onUi(DownloadUi.Rendering)
        val started = remote.startDownload(assetId)
        if (!started.ok) return DownloadUi.Failed(downloadFailureFor(started.status, started.code))
        var info = parseDownloadInfo(started) ?: return DownloadUi.Failed(DownloadFailure.RenderFailed)

        var polls = 0
        while (info.status == DownloadStatus.Rendering || info.status == DownloadStatus.None) {
            if (polls >= MAX_RENDER_POLLS) return DownloadUi.Failed(DownloadFailure.RenderFailed)
            sleep(RENDER_POLL_MS)
            polls++
            val r = remote.downloadStatus(assetId)
            if (!r.ok) return DownloadUi.Failed(downloadFailureFor(r.status, r.code))
            info = parseDownloadInfo(r) ?: return DownloadUi.Failed(DownloadFailure.RenderFailed)
        }
        if (info.status == DownloadStatus.Failed) return DownloadUi.Failed(downloadFailureForRender(info.code))

        onUi(DownloadUi.Receiving(0))
        val file = remote.downloadFile(assetId, target) { onUi(DownloadUi.Receiving(it)) }
        return if (file.ok) DownloadUi.Finished(target) else {
            target.delete()
            DownloadUi.Failed(downloadFailureFor(file.status, file.code))
        }
    }

    companion object {
        const val RENDER_POLL_MS = 2_000L
        const val MAX_RENDER_POLLS = 150
    }
}
