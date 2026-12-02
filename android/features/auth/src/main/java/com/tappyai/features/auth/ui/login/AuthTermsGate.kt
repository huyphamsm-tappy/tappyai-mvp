package com.tappyai.features.auth.ui.login

/**
 * App Review 1.2 (iOS `AuthTermsGate`): the person agrees to the Terms of Service and the Community
 * Guidelines BEFORE signing in or creating an account, whichever provider they use. Pure decision, so
 * every sign-in path on the login screen asks the same question and none can forget it.
 */
object AuthTermsGate {
    /** True when the sign-in may proceed. An unticked box refuses and changes nothing. */
    fun allows(agreed: Boolean): Boolean = agreed

    /** The path of the published Community Guidelines page (same page Settings opens). */
    const val GUIDELINES_PATH = "/community-guidelines"
    const val TERMS_PATH = "/terms"
}
