package com.tappyai.app.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyButton
import com.tappyai.core.designsystem.component.TappyButtonSize
import com.tappyai.core.designsystem.component.TappyButtonVariant

/** The note itself (web `ProUpsellNote`): a quiet line + a small button that opens the Plans screen. */
@Composable
internal fun ProUpsellNote(onOpenPlans: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.testTag("pro-upsell-note"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 2.dp).size(14.dp))
            Text(stringResource(R.string.pres_pro_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TappyButton(
            text = stringResource(R.string.pres_pro_note_cta),
            onClick = onOpenPlans,
            variant = TappyButtonVariant.Secondary,
            size = TappyButtonSize.Small,
            modifier = Modifier.testTag("pro-upsell-open"),
        )
    }
}

/**
 * When the one-line "Use the Pro plan for smarter answers…" note + "See the Pro plan" button is drawn under a finished answer
 * (web `ProUpsellNote`, strings `pres.proNote` / `pres.proNote.cta`, 17/11/2026).
 *
 * Both must hold:
 *  - plans are on sale (`GET /api/config` → `flags.subscriptions`): with sales off there is no Pro to buy, Free answers with every
 *    tool, and the note would promise a difference that does not exist;
 *  - the server says the person is on Free (`GET /api/subscription` → `plan`): "free", and "guest" — an anonymous visitor session,
 *    which the server reports as the free tier. Any paid plan, an unknown plan or a failed read draws nothing: the note is an offer,
 *    never shown on a guess.
 */
internal fun shouldShowProNote(subscriptionsOnSale: Boolean, plan: String?): Boolean =
    subscriptionsOnSale && (plan == "free" || plan == "guest")
