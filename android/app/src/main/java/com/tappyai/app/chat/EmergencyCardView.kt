package com.tappyai.app.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tappyai.app.R
import com.tappyai.app.chat.data.EmergencyCardItem

/** "Trực 24/7 · Miễn phí": the hours and the cost the server stated, never anything else (an unstated one is not guessed). Null when neither. */
internal fun emergencyDetailParts(hours: String?, free: Boolean): List<EmergencyDetailPart> = buildList {
    if (!hours.isNullOrBlank()) add(EmergencyDetailPart.Hours(hours))
    if (free) add(EmergencyDetailPart.Free)
}

internal sealed interface EmergencyDetailPart {
    data class Hours(val value: String) : EmergencyDetailPart
    data object Free : EmergencyDetailPart
}

/**
 * The web's emergency card (`tappy.safety.v1`; iOS `EmergencyCardView`): the verified hotlines of a dangerous situation, each with a button that
 * OPENS THE DIALER (`ACTION_DIAL`): nothing is dialled without the person's tap, and no CALL_PHONE permission is needed. The reply's text already
 * lists the same numbers; this card makes them one tap.
 */
@Composable
internal fun EmergencyCardView(cards: List<EmergencyCardItem>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp)
            .testTag("emergency-card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.safety_emergency_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { heading() },
        )
        cards.forEach { card -> EmergencyRow(card) { dial(context, card) } }
    }
}

@Composable
private fun EmergencyRow(card: EmergencyCardItem, onCall: () -> Unit) {
    val hoursLabel = emergencyDetailParts(card.operatingHours, card.freeOfCharge).map {
        when (it) {
            is EmergencyDetailPart.Hours -> stringResource(R.string.safety_emergency_hours, it.value)
            EmergencyDetailPart.Free -> stringResource(R.string.safety_emergency_free)
        }
    }.joinToString(" · ")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(card.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            if (hoursLabel.isNotEmpty()) Text(hoursLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val label = card.displayName + " " + card.phoneNumber
        Button(
            onClick = onCall,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            modifier = Modifier.testTag("emergency-call-" + card.phoneNumber).semantics { contentDescription = label },
        ) {
            Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(card.phoneNumber, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

private fun dial(context: Context, card: EmergencyCardItem) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(card.telUri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
