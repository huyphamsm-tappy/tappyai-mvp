package com.tappyai.app.profile

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.app.home.HomeV3
import com.tappyai.app.membership.data.MyPlanSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The plan card on the Tôi tab (web `AccountPlanCard`, mockups 1 and 8):
 *   no active plan -> the highlighted "Nâng cấp Tappy - Mở khóa nhiều trải nghiệm hơn" (crown, blue);
 *   active plan    -> the plan's mascot, its name (MoMo / Coco / Tappy), "Đang hoạt động", "Hạn: dd/MM/yyyy".
 * Either way a tap opens the Plans screen (a visitor sees it and signs in there, to buy).
 * Drawn only while plans are on sale (`GET /api/config` -> `flags.subscriptions`) AND the server
 * answered `GET /api/payments/me`; otherwise nothing, as on the web.
 */
internal sealed interface PlanCardState {
    data object Hidden : PlanCardState
    data object Upgrade : PlanCardState
    data class Active(val planName: String, val periodEnd: String?) : PlanCardState
}

internal fun planCardState(onSale: Boolean, summary: MyPlanSummary?): PlanCardState = when {
    !onSale || summary == null -> PlanCardState.Hidden
    summary.state == "ACTIVE" && !summary.planName.isNullOrBlank() -> PlanCardState.Active(summary.planName, summary.periodEnd)
    else -> PlanCardState.Upgrade
}

/** The web's `planArtSrc`: the mascot named like the plan (momo, coco, tappy); any other plan shows Tappy. */
@DrawableRes
internal fun planArtFor(planName: String): Int = when (planName.trim().lowercase()) {
    "momo" -> R.drawable.plan_momo
    "coco" -> R.drawable.plan_coco
    else -> R.drawable.plan_tappy
}

private val VietnamZone: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
private val DayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** The web's `formatDay`: day/month/year in Vietnam time, the same in both languages. Null for an unreadable value. */
internal fun formatPlanDay(iso: String?): String? {
    val t = iso?.trim().orEmpty()
    if (t.isEmpty()) return null
    val instant = runCatching { Instant.parse(t) }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(t).toInstant() }.getOrNull()
        ?: return null
    return DayFormat.format(instant.atZone(VietnamZone))
}

private val PlanCardShape = RoundedCornerShape(24.dp)

@Composable
internal fun ProfilePlanCard(state: PlanCardState, onOpen: () -> Unit) {
    when (state) {
        PlanCardState.Hidden -> Unit
        PlanCardState.Upgrade -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PlanCardShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFF007AFF), Color(0xFF3B82F6))))
                .clickable(onClick = onOpen)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = Color(0xFFFCD34D), modifier = Modifier.size(30.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.membership_card_upgrade_title),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.membership_card_upgrade_desc),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        is PlanCardState.Active -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PlanCardShape)
                .background(HomeV3.Surface)
                .border(1.dp, HomeV3.Outline, PlanCardShape)
                .clickable(onClick = onOpen)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(planArtFor(state.planName)),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = state.planName,
                    color = HomeV3.OnSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.membership_card_active),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF10B981))
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                )
                formatPlanDay(state.periodEnd)?.let { day ->
                    Text(
                        text = stringResource(R.string.membership_card_until, day),
                        color = HomeV3.OnSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = HomeV3.OnSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}
