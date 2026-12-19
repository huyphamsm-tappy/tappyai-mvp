package com.tappyai.app.reviews.video

import com.tappyai.app.reviews.data.VideoUploader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * The Explore-video routes (contract), as ONE seam the flows are written against — so the upload / download / overlay
 * logic is unit-tested against a fake and the real [ExploreVideoClient] stays a thin OkHttp adapter.
 *
 * Every function may throw [IOException] (no network); an HTTP answer of ANY status is returned as a [VideoHttp].
 * A `404` from [createUpload] is the capability signal: the server flag is off, so the app uses the legacy clip path.
 */
interface ExploreVideoRemote {
    suspend fun createUpload(idempotencyKey: String, contentType: String, size: Long): VideoHttp

    /** PUT the bytes to the Cloud Storage session; returns the HTTP status. No app auth header goes to that host. */
    suspend fun putBytes(uploadUrl: String, file: File, contentType: String, onProgress: (Int) -> Unit): Int
    suspend fun completeUpload(assetId: String): VideoHttp
    suspend fun uploadStatus(assetId: String): VideoHttp

    /** `POST /api/video/consent` `{accepted:true, version}` — the clip-conditions acceptance (its OWN route; never `/api/ai-consent`). */
    suspend fun acceptVideoConsent(version: Int): VideoHttp

    suspend fun playback(assetId: String): VideoHttp
    suspend fun getOverlay(assetId: String): VideoHttp
    suspend fun putOverlay(assetId: String, body: String): VideoHttp

    suspend fun startDownload(assetId: String): VideoHttp
    suspend fun downloadStatus(assetId: String): VideoHttp

    /** `GET .../download?file=1` streamed into [target]; the returned [VideoHttp] has the status (and, on a refusal, the JSON body). */
    suspend fun downloadFile(assetId: String, target: File, onProgress: (Int) -> Unit): VideoHttp
}

@Singleton
class ExploreVideoClient @Inject constructor(
    private val client: OkHttpClient,
    @Named("baseUrl") private val baseUrl: String,
) : ExploreVideoRemote {

    private val jsonType = "application/json".toMediaType()
    private fun url(path: String) = baseUrl.trimEnd('/') + path

    private suspend fun send(request: Request): VideoHttp = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { res -> VideoHttp(res.code, parseJsonObject(res.body?.string())) }
    }

    private fun post(path: String, body: String? = null): Request = Request.Builder().url(url(path))
        .post((body ?: "").toRequestBody(jsonType)).build()

    override suspend fun createUpload(idempotencyKey: String, contentType: String, size: Long) =
        send(post("/api/video/uploads", createUploadBody(idempotencyKey, contentType, size)))

    override suspend fun putBytes(uploadUrl: String, file: File, contentType: String, onProgress: (Int) -> Unit): Int = withContext(Dispatchers.IO) {
        val put = Request.Builder().url(uploadUrl).put(VideoUploader.ProgressBody(file, contentType.toMediaType(), onProgress)).build()
        client.newCall(put).execute().use { it.code }
    }

    override suspend fun completeUpload(assetId: String) = send(post("/api/video/uploads/$assetId/complete"))

    override suspend fun uploadStatus(assetId: String) = send(Request.Builder().url(url("/api/video/uploads/$assetId")).get().build())

    override suspend fun acceptVideoConsent(version: Int) =
        send(post("/api/video/consent", "{\"accepted\":true,\"version\":$version}"))

    override suspend fun playback(assetId: String) = send(post("/api/video/playback/$assetId", playbackRequestBody()))

    override suspend fun getOverlay(assetId: String) = send(Request.Builder().url(url("/api/video/uploads/$assetId/overlay")).get().build())

    override suspend fun putOverlay(assetId: String, body: String) =
        send(Request.Builder().url(url("/api/video/uploads/$assetId/overlay")).put(body.toRequestBody(jsonType)).build())

    override suspend fun startDownload(assetId: String) = send(post("/api/video/uploads/$assetId/download"))

    override suspend fun downloadStatus(assetId: String) = send(Request.Builder().url(url("/api/video/uploads/$assetId/download")).get().build())

    override suspend fun downloadFile(assetId: String, target: File, onProgress: (Int) -> Unit): VideoHttp = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url("/api/video/uploads/$assetId/download?file=1")).get().build()
        client.newCall(req).execute().use { res ->
            val isMp4 = res.isSuccessful && (res.header("Content-Type") ?: "").startsWith("video/")
            if (!isMp4) return@use VideoHttp(if (res.isSuccessful) 502 else res.code, parseJsonObject(res.body?.string()))
            val body = res.body ?: throw IOException("empty body")
            val total = body.contentLength().coerceAtLeast(1)
            var received = 0L
            var last = -1
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        received += n
                        val pct = (received * 100 / total).toInt().coerceIn(0, 100)
                        if (pct != last) { last = pct; onProgress(pct) }
                    }
                }
            }
            VideoHttp(200, null)
        }
    }
}
