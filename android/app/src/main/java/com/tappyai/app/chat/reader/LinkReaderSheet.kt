package com.tappyai.app.chat.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tappyai.app.R
import com.tappyai.app.share.TappyShare
import java.net.URI

/**
 * An ordinary https link inside [content] (an answer's text, its sources list) opens the quick-read sheet; a map, a video, a booking or shopping
 * page, a partner link and a link of this site keep their usual behaviour ([ReaderLinks.target]). Not applied to booking buttons or place
 * cards: the web's own scope (web `READER_SCOPE`, iOS `readerLinks`).
 */
@Composable
fun ReaderLinkScope(content: @Composable () -> Unit) {
    val base = LocalUriHandler.current
    var target by remember { mutableStateOf<String?>(null) }
    val ownHost = remember { runCatching { URI(TappyShare.CANONICAL_ORIGIN).host }.getOrNull() }
    val handler = remember(base) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val page = ReaderLinks.target(uri, ownHost)
                if (page != null) target = page else base.openUri(uri)
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides handler) { content() }
    target?.let { url -> LinkReaderSheet(url = url, openOriginal = { base.openUri(it) }, onDismiss = { target = null }) }
}

/** What the page says of itself (title, site, date, description, its first passages) and always the button to the original page, which stays the source. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkReaderSheet(
    url: String,
    openOriginal: (String) -> Unit,
    onDismiss: () -> Unit,
    viewModel: LinkReaderViewModel = hiltViewModel(),
) {
    var preview by remember(url) { mutableStateOf<LinkPreview?>(null) }
    LaunchedEffect(url) {
        when (val r = viewModel.preview(url)) {
            is LinkPreviewResult.Page -> preview = r.preview
            // An older server has no reader: open the page itself, as a link always did.
            LinkPreviewResult.Unavailable -> { openOriginal(url); onDismiss() }
        }
    }
    val host = remember(url) { ReaderLinks.hostOf(url) }
    val page = preview?.takeIf { it.ok }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .testTag("link-reader"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.chat_link_kind), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(page?.title ?: host, style = MaterialTheme.typography.titleMedium)
            Text(page?.siteName ?: host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (preview == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("link-reader-loading")) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.chat_link_loading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (page != null) {
                page.publishedOn?.let {
                    Text(stringResource(R.string.chat_link_published, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                page.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                page.passages.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (page.description == null && page.passages.isEmpty()) Unreadable()
            } else {
                Unreadable()
            }
            Button(onClick = { openOriginal(url); onDismiss() }, modifier = Modifier.fillMaxWidth().testTag("link-reader-original")) {
                Text(stringResource(R.string.chat_link_open))
            }
            Text(stringResource(R.string.chat_link_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
        }
    }
}

@Composable
private fun Unreadable() {
    Text(
        stringResource(R.string.chat_link_unreadable),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("link-reader-unreadable"),
    )
}
