package com.tappyai.app.reviews.video

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tappyai.app.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** Drives one download: render (cached by the server) -> stream the MP4 to the cache -> copy into Movies/TappyAI. */
@HiltViewModel
class ExploreVideoDownloadViewModel @Inject constructor(
    private val downloader: ExploreVideoDownloader,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow<DownloadUi>(DownloadUi.Idle)
    val state: StateFlow<DownloadUi> = _state.asStateFlow()
    private var job: Job? = null

    fun start(assetId: String) {
        if (job?.isActive == true || _state.value is DownloadUi.Finished) return
        job = viewModelScope.launch {
            val tmp = File(context.cacheDir, "explore-download-${System.currentTimeMillis()}.mp4")
            try {
                val result = downloader.download(assetId, tmp) { _state.value = it }
                if (result is DownloadUi.Finished) {
                    val name = VideoGallerySaver.displayName(SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()))
                    val saved = withContext(Dispatchers.IO) { VideoGallerySaver.save(context, tmp, name) }
                    _state.value = if (saved) DownloadUi.Finished(tmp) else DownloadUi.Failed(DownloadFailure.SaveFailed)
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) { tmp.delete() }
            }
        }
    }

    fun retry(assetId: String) { _state.value = DownloadUi.Idle; start(assetId) }

    override fun onCleared() { job?.cancel(); super.onCleared() }
}

/** "Tải video về": progress while rendering and receiving, then "Đã lưu vào thư viện" or a clear Vietnamese error with retry. */
@Composable
fun ExploreVideoDownloadDialog(assetId: String, onDismiss: () -> Unit, viewModel: ExploreVideoDownloadViewModel = hiltViewModel(key = "explore-dl-$assetId")) {
    LaunchedEffect(assetId) { viewModel.start(assetId) }
    val s by viewModel.state.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.explore_video_dl_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (val u = s) {
                    is DownloadUi.Idle, is DownloadUi.Rendering -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.explore_video_dl_rendering))
                    }
                    is DownloadUi.Receiving -> {
                        Text(stringResource(R.string.explore_video_dl_receiving, u.percent))
                        LinearProgressIndicator(progress = { u.percent / 100f })
                    }
                    is DownloadUi.Finished -> Text(stringResource(R.string.explore_video_dl_finished))
                    is DownloadUi.Failed -> Text(stringResource(u.failure.message))
                }
            }
        },
        confirmButton = {
            if (s is DownloadUi.Failed) TextButton(onClick = { viewModel.retry(assetId) }) { Text(stringResource(R.string.explore_video_retry)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(R.string.explore_video_dl_close)) }
        },
        dismissButton = if (s is DownloadUi.Failed) ({ TextButton(onClick = onDismiss) { Text(stringResource(R.string.explore_video_dl_close)) } }) else null,
    )
}
