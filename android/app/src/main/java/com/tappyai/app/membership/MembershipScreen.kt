package com.tappyai.app.membership

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyCard
import com.tappyai.core.designsystem.theme.TappyContainers
import com.tappyai.core.designsystem.theme.TappyShapes
import com.tappyai.core.designsystem.theme.TappySpacing

/**
 * The Plans screen, laid out like the iOS one (web `/subscription`): a small label, the headline with
 * "Tappy" in the brand color, three points, the free Pip card, then the five paid plans on a brand-colored
 * block. Every string is a resource, so the language is the one chosen inside the app.
 *
 *  - No price is written here: each row shows what [PlanPriceProvider] returns, or "Price shows when
 *    Google Play is ready" while the store has none (today: always). A row never leads anywhere to pay.
 *  - A visitor sees the screen; tapping a plan (or "Sign in for free") opens sign-in via [onSignIn].
 *  - The 7-day plan shows only for a signed-in account that has not used it; the paid plans show only while
 *    plans are on sale (`flags.subscriptions`).
 */
@Composable
fun MembershipScreen(
    onBack: () -> Unit,
    onSignIn: () -> Unit = {},
    viewModel: MembershipViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onSale by viewModel.subscriptionsOnSale.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = TappyContainers.content)
                .fillMaxWidth()
                .padding(TappySpacing.xl),
            verticalArrangement = Arrangement.spacedBy(TappySpacing.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Text(text = stringResource(R.string.membership_title), style = MaterialTheme.typography.titleLarge)
            }

            Hero()
            FreeCard(signedIn = state.signedIn, isPro = state.isPro, onSignIn = onSignIn)
            if (onSale) {
                PlansBlock(state = state, prices = viewModel.prices, onSignIn = onSignIn)
            } else {
                Text(
                    text = stringResource(R.string.membership_not_on_sale),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Hero() {
    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
        Text(
            text = stringResource(R.string.membership_eyebrow),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        val brand = MaterialTheme.colorScheme.primary
        Text(
            text = buildAnnotatedString {
                append(stringResource(R.string.membership_headline_prefix))
                append(" ")
                withStyle(SpanStyle(color = brand)) { append(stringResource(R.string.membership_headline_accent)) }
            },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black,
        )
        Text(
            text = stringResource(R.string.membership_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val icons: List<ImageVector> = listOf(Icons.Filled.AutoAwesome, Icons.Filled.Favorite, Icons.Filled.Explore)
        Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.lg)) {
            MembershipContent.points.forEachIndexed { index, point ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TappySpacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(TappyShapes.card)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icons[index],
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(point.title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(point.sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** The free plan, Pip. A visitor gets a button that opens sign-in; a signed-in free account sees "Current plan"; a paid account sees neither. */
@Composable
private fun FreeCard(signedIn: Boolean, isPro: Boolean, onSignIn: () -> Unit) {
    TappyCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TappySpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.plan_pip),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.membership_free_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.membership_free_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.membership_free_price),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                )
            }
            MembershipContent.freeFeatures.forEach { feature ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(text = stringResource(feature), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (!signedIn) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TappyShapes.input)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onSignIn)
                        .padding(vertical = TappySpacing.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.membership_free_sign_in),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            } else if (!isPro) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TappyShapes.input)
                        .border(1.dp, MaterialTheme.colorScheme.outline, TappyShapes.input)
                        .padding(vertical = TappySpacing.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.membership_current_plan),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlansBlock(state: MembershipUiState, prices: PlanPriceProvider, onSignIn: () -> Unit) {
    val rows = visiblePlanRows(signedIn = state.signedIn, pipUsed = state.pipUsed)
    val onBrand = MaterialTheme.colorScheme.onPrimary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TappyShapes.card)
            .background(MaterialTheme.colorScheme.primary)
            .padding(TappySpacing.xl),
        verticalArrangement = Arrangement.spacedBy(TappySpacing.lg),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
            Text(
                text = stringResource(R.string.membership_choose_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = onBrand,
            )
            Text(
                text = stringResource(R.string.membership_choose_sub),
                style = MaterialTheme.typography.bodySmall,
                color = onBrand.copy(alpha = 0.85f),
            )
        }
        rows.forEach { plan ->
            PlanRowCard(plan = plan, price = prices.priceFor(plan), signedIn = state.signedIn, onSignIn = onSignIn)
        }
        if (!state.signedIn) {
            Text(
                text = stringResource(R.string.membership_sign_in_to_buy),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = onBrand,
            )
        }
        if (rows.any { it.oneTimeTrial }) {
            Text(
                text = stringResource(R.string.membership_trial_note),
                style = MaterialTheme.typography.bodySmall,
                color = onBrand.copy(alpha = 0.85f),
            )
        }
        Text(
            text = stringResource(R.string.membership_renewal_note),
            style = MaterialTheme.typography.bodySmall,
            color = onBrand.copy(alpha = 0.85f),
        )
    }
}

/**
 * One plan. A visitor's tap opens sign-in (the store must never charge a session without an account).
 * For a signed-in account the row does nothing yet: with no store price there is nothing to buy (Play
 * Billing is not built), and the row says so instead of showing an amount.
 */
@Composable
private fun PlanRowCard(plan: PlanRow, price: String?, signedIn: Boolean, onSignIn: () -> Unit) {
    val base = Modifier
        .fillMaxWidth()
        .clip(TappyShapes.card)
        .background(MaterialTheme.colorScheme.surface)
    Row(
        modifier = (if (signedIn) base else base.clickable(onClick = onSignIn)).padding(TappySpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.lg),
        verticalAlignment = Alignment.Top,
    ) {
        Image(
            painter = painterResource(plan.mascot),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
            Text(
                text = stringResource(plan.nameRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (plan.oneTimeTrial) {
                Text(
                    text = stringResource(R.string.membership_plan_momo_badge),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = stringResource(plan.descriptionRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(plan.toolsRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = price ?: stringResource(R.string.membership_price_pending),
                style = if (price != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = if (price != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
