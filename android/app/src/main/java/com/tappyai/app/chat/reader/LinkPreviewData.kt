package com.tappyai.app.chat.reader

import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query
import javax.inject.Inject
import javax.inject.Singleton

/** `GET /api/link-preview?u=<https address>`: a public route (no sign-in needed); the body is read by [LinkPreview.read]. */
interface LinkPreviewApi {
    @GET("api/link-preview")
    suspend fun preview(@Query("u") url: String): ResponseBody
}

@Module
@InstallIn(SingletonComponent::class)
object LinkPreviewModule {
    @Provides
    @Singleton
    fun provideLinkPreviewApi(retrofit: Retrofit): LinkPreviewApi = retrofit.create(LinkPreviewApi::class.java)
}

/** Any failure other than a missing route is an unreadable page (never throws); a missing route (404) is [LinkPreviewResult.Unavailable]. */
internal fun previewResult(result: NetworkResult<String>): LinkPreviewResult = when (result) {
    is NetworkResult.Success -> LinkPreviewResult.Page(LinkPreview.read(result.data))
    is NetworkResult.Error ->
        if ((result.error as? NetworkError.Http)?.code == 404) LinkPreviewResult.Unavailable
        else LinkPreviewResult.Page(LinkPreview())
}

@HiltViewModel
class LinkReaderViewModel @Inject constructor(private val api: LinkPreviewApi) : androidx.lifecycle.ViewModel() {
    suspend fun preview(url: String): LinkPreviewResult =
        previewResult(safeApiCall { api.preview(url).use { it.string() } })
}
