package com.tappyai.app.reviews.video.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyImage

private val Swatches = listOf("#ffffff", "#000000", "#ffd400", "#ff3b30", "#34c759", "#0a84ff", "#ff2d92")

/** mm:ss.t for a millisecond position. */
internal fun formatClock(ms: Long): String {
    val t = ms.coerceAtLeast(0)
    return "%d:%02d.%d".format(t / 60_000, (t / 1000) % 60, (t % 1000) / 100)
}

/**
 * The text overlay editor: the clip's poster frame as the canvas, with the layers drawn by [OverlayCanvas] (the same code and
 * geometry the player uses). Drag moves the selected layer, pinch scales and rotates it; below are text, colours, style and
 * the layer's own start/end. Saving sends `PUT .../overlay` with the loaded version; a conflict offers "load new" / "overwrite".
 */
@Composable
fun OverlayEditorScreen(
    assetId: String,
    posterUri: String?,
    durationMs: Long,
    onClose: () -> Unit,
    viewModel: OverlayEditorViewModel = hiltViewModel(key = "overlay-$assetId"),
) {
    androidx.compose.runtime.LaunchedEffect(assetId) { viewModel.start(assetId, durationMs, posterUri) }
    val s by viewModel.state.collectAsStateWithLifecycle()
    val poster by viewModel.posterSize.collectAsStateWithLifecycle()
    var box by remember { mutableStateOf(IntSize.Zero) }
    val sel = s.selected

    Column(Modifier.fillMaxSize().background(Color(0xFF0B0B0F)).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.explore_video_overlay_close), color = Color.White) }
            Text(stringResource(R.string.explore_video_overlay_title), color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1)
            if (s.saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
            else TextButton(onClick = viewModel::save, enabled = !s.loading && s.dirty) { Text(stringResource(R.string.explore_video_overlay_save), color = Color(0xFF6EE7B7)) }
        }

        Box(
            Modifier.weight(1f).fillMaxWidth().background(Color.Black).onSizeChanged { box = it }
                .pointerInput(s.selectedId, poster, box) {
                    detectTransformGestures { _, pan, zoom, rotation ->
                        val f = OverlayGeometry.frameRect(box.width.toFloat(), box.height.toFloat(), poster.first, poster.second, crop = false)
                        viewModel.transform(pan.x, pan.y, zoom, rotation, f.width, f.height)
                    }
                },
        ) {
            if (posterUri != null) TappyImage(url = posterUri, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            OverlayCanvas(s.doc, s.previewMs, poster.first, poster.second, crop = false, modifier = Modifier.fillMaxSize())
            if (s.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }

        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.explore_video_overlay_hint), color = Color(0xFF9CA3AF), fontSize = 12.sp)
            Slider(value = s.previewMs.toFloat(), onValueChange = { viewModel.scrub(it.toLong()) }, valueRange = 0f..maxOf(1f, s.durationMs.toFloat()))

            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                s.doc.layers.forEachIndexed { i, l ->
                    val on = l.id == s.selectedId
                    Text(
                        "${i + 1}. " + l.text.take(12),
                        color = if (on) Color.Black else Color.White, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color(0xFF26262E)).clickable { viewModel.select(l.id) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Text(
                    "+ " + stringResource(R.string.explore_video_overlay_add), color = Color(0xFF6EE7B7), fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Color(0xFF6EE7B7), RoundedCornerShape(50)).clickable { viewModel.addLayer() }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            if (sel != null) {
                TextField(
                    value = sel.text,
                    onValueChange = { t -> viewModel.edit { OverlayEditorOps.setText(it, t) } },
                    placeholder = { Text(stringResource(R.string.explore_video_overlay_text_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.explore_video_overlay_color), color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    for (hex in Swatches) {
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(Color(OverlayGeometry.argb(hex)))
                                .border(if (sel.color == hex) 3.dp else 1.dp, if (sel.color == hex) Color(0xFF6EE7B7) else Color(0xFF52525B), CircleShape)
                                .clickable { viewModel.edit { it.copy(color = hex) } },
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    for ((a, label) in listOf(
                        OverlayAlign.Left to R.string.explore_video_overlay_align_left,
                        OverlayAlign.Center to R.string.explore_video_overlay_align_center,
                        OverlayAlign.Right to R.string.explore_video_overlay_align_right,
                    )) {
                        Text(
                            stringResource(label), color = if (sel.align == a) Color.Black else Color.White, fontSize = 13.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel.align == a) Color.White else Color(0xFF26262E)).clickable { viewModel.edit { it.copy(align = a) } }.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                ToggleRow(R.string.explore_video_overlay_bold, sel.weight == OverlayWeight.Bold) { on -> viewModel.edit { it.copy(weight = if (on) OverlayWeight.Bold else OverlayWeight.Normal) } }
                ToggleRow(R.string.explore_video_overlay_background, sel.background != null) { on -> viewModel.edit { it.copy(background = if (on) OverlayBackground("#000000", 0.5) else null) } }
                ToggleRow(R.string.explore_video_overlay_outline, sel.outline != null) { on -> viewModel.edit { it.copy(outline = if (on) OverlayOutline("#000000", 0.08) else null) } }
                ToggleRow(R.string.explore_video_overlay_shadow, sel.shadow) { on -> viewModel.edit { it.copy(shadow = on) } }

                Text(stringResource(R.string.explore_video_overlay_time, formatClock(sel.startMs), formatClock(sel.endMs)), color = Color.White, fontSize = 13.sp)
                val maxMs = maxOf(2f, s.durationMs.toFloat())
                Slider(value = sel.startMs.toFloat(), valueRange = 0f..maxMs, onValueChange = { v -> viewModel.edit { OverlayEditorOps.setTiming(it, v.toLong(), maxOf(it.endMs, v.toLong() + 1), s.durationMs) } })
                Slider(value = sel.endMs.toFloat(), valueRange = 0f..maxMs, onValueChange = { v -> viewModel.edit { OverlayEditorOps.setTiming(it, minOf(it.startMs, v.toLong() - 1), v.toLong(), s.durationMs) } })
                Text(
                    stringResource(R.string.explore_video_overlay_delete), color = Color(0xFFFCA5A5), fontSize = 13.sp,
                    modifier = Modifier.clickable { viewModel.removeSelected() }.padding(vertical = 4.dp),
                )
            }

            s.message?.let { Text(stringResource(it), color = if (it == R.string.explore_video_overlay_saved) Color(0xFF6EE7B7) else Color(0xFFFCA5A5), fontSize = 13.sp) }
            if (s.unsupportedChars.isNotEmpty()) {
                Text(stringResource(R.string.explore_video_overlay_unsupported_chars, s.unsupportedChars.joinToString(" ")), color = Color(0xFFFCD34D), fontSize = 13.sp)
            }
        }
    }

    if (s.conflictVersion != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.explore_video_overlay_conflict_title)) },
            text = { Text(stringResource(R.string.explore_video_overlay_conflict_body)) },
            confirmButton = { TextButton(onClick = viewModel::overwrite) { Text(stringResource(R.string.explore_video_overlay_conflict_overwrite)) } },
            dismissButton = { TextButton(onClick = viewModel::reload) { Text(stringResource(R.string.explore_video_overlay_conflict_reload)) } },
        )
    }
}

@Composable
private fun ToggleRow(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
