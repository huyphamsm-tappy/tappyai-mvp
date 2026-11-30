package com.tappyai.app.history.data

import com.tappyai.app.history.MediaUploadFailure
import com.tappyai.app.history.MediaUploadOutcome
import com.tappyai.app.history.SavedAttachment
import com.tappyai.app.history.SavedAttachments
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

/** Uploads the pictures of a question so the saved conversation keeps them. Never throws: a failure is a [MediaUploadOutcome.Failed]. */
interface ChatMediaRepository {
    /** [bytes] are the picture as it went to the model (a JPEG, PNG or WebP); [name] is what the person knows it as. */
    suspend fun upload(bytes: ByteArray, name: String): MediaUploadOutcome
}

@Singleton
class RealChatMediaRepository @Inject constructor(private val api: ChatMediaApi) : ChatMediaRepository {
    override suspend fun upload(bytes: ByteArray, name: String): MediaUploadOutcome {
        val type = SavedAttachments.sniffType(bytes) ?: return MediaUploadOutcome.Failed(MediaUploadFailure.BadImageType)
        val part = MultipartBody.Part.createFormData("file", name.ifBlank { "photo" }, bytes.toRequestBody(type.toMediaType()))
        return when (val result = safeApiCall { api.upload(part) }) {
            is NetworkResult.Error -> MediaUploadOutcome.Failed(MediaUploadFailure.Network)
            is NetworkResult.Success -> {
                val response = result.data
                val media = response.body()?.media
                if (response.isSuccessful && media != null && media.path.isNotBlank()) {
                    MediaUploadOutcome.Uploaded(
                        SavedAttachment(
                            path = media.path,
                            contentType = media.contentType.ifBlank { type },
                            name = name.takeIf { it.isNotBlank() },
                            width = media.width,
                            height = media.height,
                        ),
                    )
                } else {
                    val key = SavedAttachments.errorKeyOf(runCatching { response.errorBody()?.string() }.getOrNull())
                    MediaUploadOutcome.Failed(SavedAttachments.failureOf(response.code(), key))
                }
            }
        }
    }
}
