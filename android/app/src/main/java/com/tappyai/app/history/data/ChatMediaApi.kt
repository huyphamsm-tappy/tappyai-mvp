package com.tappyai.app.history.data

import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

/**
 * `POST /api/chat-media` (web 30/11): one picture of a chat with Tappy, multipart field `file` (JPEG / PNG / WebP, at most 5 MB, the server removes EXIF,
 * signed-in session, 20 a minute). Returns the raw [Response] so a refusal's `{ error }` body can be read (see [com.tappyai.app.history.SavedAttachments.failureOf]).
 */
interface ChatMediaApi {
    @Multipart
    @POST("api/chat-media")
    suspend fun upload(@Part file: MultipartBody.Part): Response<ChatMediaResponseDto>
}
