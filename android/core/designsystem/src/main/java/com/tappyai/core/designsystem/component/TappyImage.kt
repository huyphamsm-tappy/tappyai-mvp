package com.tappyai.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import com.tappyai.core.designsystem.theme.TappyAITheme
import com.tappyai.core.designsystem.theme.TappyShapes

/**
 * The single image-loading call site for the whole app — no other component should call
 * Coil's `AsyncImage`/`SubcomposeAsyncImage` directly (only one implementation should exist,
 * per the design-system convention). Coil is an internal detail; swapping loaders later means
 * changing this one function, not every call site.
 *
 * [placeholder] and [onError] are real today. Documented, not-yet-built extension points on
 * this same function for later: retry-on-error affordance, blur-up progressive loading, video
 * thumbnail frames, and crossfade/animated transitions — all belong here when needed, not as
 * a second image component.
 */
@Composable
fun TappyImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: (@Composable () -> Unit)? = null,
    onError: (@Composable () -> Unit)? = null,
) {
    SubcomposeAsyncImage(
        model = gatedImageModel(url),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
    ) {
        when (painter.state) {
            is AsyncImagePainter.State.Loading -> placeholder?.invoke()
            is AsyncImagePainter.State.Error -> onError?.invoke()
            else -> SubcomposeAsyncImageContent()
        }
    }
}

/**
 * Security review 02/12: every address that reaches an image comes from outside (a model's answer, another user's post, a partner feed).
 * The network is reached only for https + a public host + no credentials; files the app itself made (content:, file:, android.resource:,
 * an absolute path, a small data: image) render locally and reach no one. Anything else (http, intent:, javascript:, a LAN address…)
 * becomes `null`, which Coil reports as an error — so the caller's own error box shows instead of a fetch.
 */
internal fun gatedImageModel(url: String?): String? {
    val s = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val scheme = s.substringBefore(':', "").lowercase()
    return when {
        s.startsWith("/") -> s
        scheme == "content" || scheme == "file" || scheme == "android.resource" -> s
        scheme == "data" -> s.takeIf { it.startsWith("data:image/", ignoreCase = true) }
        scheme == "https" -> com.tappyai.core.common.SafeUrl.safeHttpsUrl(s)
        else -> null
    }
}

/**
 * Static Preview rendering never resolves a real network fetch, and Coil treats a `null`
 * `url` as an immediate failure (not a loading state) — so both [placeholder] and [onError]
 * are wired to the same neutral box here, since which one actually renders depends on Coil's
 * internal handling rather than anything this preview controls.
 */
@TappyComponentPreviews
@Composable
private fun TappyImagePreview() {
    TappyAITheme(dynamicColor = false) {
        val neutralBox: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, TappyShapes.card),
            )
        }
        TappyImage(
            url = null,
            contentDescription = null,
            modifier = Modifier.size(96.dp),
            placeholder = neutralBox,
            onError = neutralBox,
        )
    }
}
