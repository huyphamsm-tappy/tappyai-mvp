package com.tappyai.app.config

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tappyai.app.R

/**
 * The soft update suggestion (iOS `AppUpdatePrompt` "suggest": "Để sau" silences the notice for 24 hours): when `GET /api/config` serves a
 * `flags.androidMinVersion` newer than this build ([MinimumVersion.isUpdateRequired] reads the flag, fail-open), the app offers the Google Play page in
 * a dialog. It never blocks use: "Later" closes it and the same minimum is not offered again for 24 hours; a newer minimum is offered at once.
 * Pure rule in [SoftUpdate.shouldSuggest]; the memory is a tiny preferences file.
 */
internal object SoftUpdate {
    const val SNOOZE_MILLIS = 24L * 60 * 60 * 1000

    /** True when a newer build is wanted and this minimum was not snoozed within the last 24 h. Anything unclear gives false. */
    fun shouldSuggest(
        minRaw: String?,
        versionCode: Int,
        versionName: String,
        snoozedMin: String?,
        snoozedAtMillis: Long,
        nowMillis: Long,
    ): Boolean {
        if (!MinimumVersion.isUpdateRequired(minRaw, versionCode, versionName)) return false
        val min = minRaw?.trim().orEmpty()
        if (snoozedMin == min && snoozedAtMillis > 0 && nowMillis - snoozedAtMillis in 0 until SNOOZE_MILLIS) return false
        return true
    }
}

/** Remembers which minimum was snoozed and when ("Để sau"). A failing read or write is never fatal. */
internal class SoftUpdateMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("soft_update", Context.MODE_PRIVATE)

    val snoozedMin: String? get() = runCatching { prefs.getString(KEY_MIN, null) }.getOrNull()
    val snoozedAt: Long get() = runCatching { prefs.getLong(KEY_AT, 0L) }.getOrDefault(0L)

    fun snooze(min: String, nowMillis: Long) {
        runCatching { prefs.edit().putString(KEY_MIN, min.trim()).putLong(KEY_AT, nowMillis).apply() }
    }

    private companion object {
        const val KEY_MIN = "snoozed_min"
        const val KEY_AT = "snoozed_at"
    }
}

/** "A new version of Tappy is ready": Update (opens Google Play) or Later (silent for 24 h). Tapping outside is the same as Later. */
@Composable
internal fun SoftUpdateDialog(onUpdate: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.update_soft_title)) },
        text = { Text(stringResource(R.string.update_soft_body)) },
        confirmButton = { TextButton(onClick = onUpdate, modifier = Modifier.testTag("soft-update-now")) { Text(stringResource(R.string.update_soft_now)) } },
        dismissButton = { TextButton(onClick = onLater, modifier = Modifier.testTag("soft-update-later")) { Text(stringResource(R.string.update_soft_later)) } },
        modifier = Modifier.testTag("soft-update"),
    )
}
