package com.tappyai.app.profile

import com.tappyai.features.auth.ui.login.AuthTermsGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Apple 1.2 parity (web 0d8e15d, iOS AuthTermsConsentView / SettingsView): the Terms are the published
 * web page, Community Guidelines are reachable from Settings and from the sign-in screen, and no
 * sign-in method runs before the box is ticked.
 */
class TermsGuidelinesParityTest {
    private fun read(p: String) = File(p).readText()

    @Test
    fun `gate refuses an unticked box and admits a ticked one`() {
        assertFalse(AuthTermsGate.allows(false))
        assertTrue(AuthTermsGate.allows(true))
        assertEquals("/community-guidelines", AuthTermsGate.GUIDELINES_PATH)
        assertEquals("/terms", AuthTermsGate.TERMS_PATH)
    }

    @Test
    fun `public page urls use the canonical origin`() {
        assertTrue(publicPageUrl("/terms").endsWith("/terms"))
        assertTrue(publicPageUrl("/community-guidelines").endsWith("/community-guidelines"))
    }

    @Test
    fun `every sign-in method on the login screen asks the gate first`() {
        val src = read("../features/auth/src/main/java/com/tappyai/features/auth/ui/login/LoginScreen.kt")
        assertTrue(src.contains("withTerms { viewModel.onGoogleSignInClick(context) }"))
        assertTrue(src.contains("withTerms { viewModel.onZaloSignInClick(context) }"))
        assertTrue(src.contains("withTerms { viewModel.onPasswordSignInClick() }"))
        assertTrue(src.contains("community-guidelines"))
    }

    @Test
    fun `settings opens the web terms and guidelines, the static English copy is gone`() {
        val tab = read("src/main/java/com/tappyai/app/profile/ProfileTab.kt")
        assertTrue(tab.contains("openPublicPage(context, \"/terms\")"))
        assertTrue(tab.contains("openPublicPage(context, \"/community-guidelines\")"))
        assertFalse(File("src/main/java/com/tappyai/app/profile/TermsOfServiceScreen.kt").exists())
    }

    @Test
    fun `terms strings exist in vi and en`() {
        val keys = listOf("auth_terms_agree", "auth_terms_link_guidelines", "auth_terms_zero_tolerance", "auth_terms_required")
        for (dir in listOf("values", "values-vi")) {
            val x = read("../features/auth/src/main/res/$dir/strings.xml")
            keys.forEach { assertTrue("$dir $it", x.contains("name=\"$it\"")) }
            val s = read("src/main/res/$dir/strings_settings.xml")
            assertTrue(s.contains("name=\"settings_community_guidelines\""))
        }
    }
}
