package com.tappyai.app.membership

import androidx.annotation.StringRes
import com.tappyai.app.R

/** One of the three "why Tappy" points above the plans: an icon-less pair of strings (the screen picks the icon). */
data class MembershipPoint(@StringRes val title: Int, @StringRes val sub: Int)

/**
 * Static copy of the Plans screen, as string-resource ids (resolved by `stringResource`, so the text
 * follows the language chosen INSIDE the app, not the phone's). No prices and no per-day numbers live
 * here: prices come from the store ([PlanPriceProvider]), and the screen states no daily question count.
 */
object MembershipContent {
    val points = listOf(
        MembershipPoint(R.string.membership_point_assistant_title, R.string.membership_point_assistant_sub),
        MembershipPoint(R.string.membership_point_personal_title, R.string.membership_point_personal_sub),
        MembershipPoint(R.string.membership_point_full_title, R.string.membership_point_full_sub),
    )

    val freeFeatures = listOf(
        R.string.membership_free_feature_chat,
        R.string.membership_free_feature_lookup,
    )
}
