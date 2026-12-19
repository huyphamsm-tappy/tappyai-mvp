package com.tappyai.app.membership

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.tappyai.app.R
import com.tappyai.app.billing.PlayStorePriceProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import javax.inject.Singleton

/**
 * The five paid plans of the Plans screen, in the order the web and iOS show them: MoMo (the 7-day
 * one-time trial), then Coco 1 month, Tappy 1 month, Coco 3 months, Tappy 3 months. Pure data (ids to
 * string and image resources): no price lives here — it comes from the store through [PlanPriceProvider].
 *
 * [key] is the app's own plan key, NOT a Google Play product id (those are not decided yet).
 */
enum class PlanRow(
    val key: String,
    @DrawableRes val mascot: Int,
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
    @StringRes val toolsRes: Int,
    /** The 7-day plan: bought once per account, never renews. */
    val oneTimeTrial: Boolean = false,
) {
    Momo("momo_7d", R.drawable.plan_momo, R.string.membership_plan_momo_name, R.string.membership_plan_momo_desc, R.string.membership_tools_standard, oneTimeTrial = true),
    Coco1m("coco_1m", R.drawable.plan_coco, R.string.membership_plan_coco_name, R.string.membership_plan_coco_1m_desc, R.string.membership_tools_standard),
    Tappy1m("tappy_1m", R.drawable.plan_tappy, R.string.membership_plan_tappy_name, R.string.membership_plan_tappy_1m_desc, R.string.membership_tools_tappy),
    Coco3m("coco_3m", R.drawable.plan_coco, R.string.membership_plan_coco_name, R.string.membership_plan_coco_3m_desc, R.string.membership_tools_standard),
    Tappy3m("tappy_3m", R.drawable.plan_tappy, R.string.membership_plan_tappy_name, R.string.membership_plan_tappy_3m_desc, R.string.membership_tools_tappy),
}

/**
 * The rows to draw. The 7-day trial appears only for a signed-in account that has not used it:
 * the server reports `pipUsed=true` for a visitor, and for any account that already took it, and an
 * unknown answer is treated the same way (fail closed), so a visitor is never offered it.
 */
fun visiblePlanRows(signedIn: Boolean, pipUsed: Boolean): List<PlanRow> =
    if (signedIn && !pipUsed) PlanRow.entries else PlanRow.entries.filterNot { it.oneTimeTrial }

/** The price the store shows for a plan, already formatted for the account's country; null = the store has none yet. */
interface PlanPriceProvider {
    fun priceFor(plan: PlanRow): String?

    /** Emits when the store's prices changed, so the screen can read them again. */
    val updates: Flow<Unit> get() = emptyFlow()
}

/** A provider with no store price: every row says the price shows when Google Play is ready. Used by tests and previews. */
object NoStorePrices : PlanPriceProvider {
    override fun priceFor(plan: PlanRow): String? = null
}

@Module
@InstallIn(SingletonComponent::class)
object PlanPriceModule {
    /** The real prices come from Google Play (see `billing/PlayStorePriceProvider`). */
    @Provides
    @Singleton
    fun providePlanPriceProvider(impl: PlayStorePriceProvider): PlanPriceProvider = impl
}
