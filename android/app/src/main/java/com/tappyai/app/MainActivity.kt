package com.tappyai.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.tappyai.app.config.ProductFlagsRepository
import com.tappyai.app.config.SoftUpdate
import com.tappyai.app.config.SoftUpdateDialog
import com.tappyai.app.config.SoftUpdateMemory
import com.tappyai.app.config.openPlayStore
import com.tappyai.app.growth.PublicLinkOpener
import com.tappyai.app.navigation.AppNavHost
import com.tappyai.app.navigation.AppNavHostViewModel
import com.tappyai.app.navigation.PublicWebLinks
import com.tappyai.core.designsystem.theme.TappyAITheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Phase 1B: hosts the real [AppNavHost] instead of directly rendering the Design System
 * Showcase (Phase 0/0.5's scaffold, now just one destination reached through it).
 * `@AndroidEntryPoint` makes `hiltViewModel()` available to Composables hosted here.
 *
 * Extends [AppCompatActivity] (not the plain `ComponentActivity` Compose apps default to)
 * specifically because [androidx.appcompat.app.AppCompatDelegate.setApplicationLocales] — the
 * per-app language switch [com.tappyai.app.language.LanguageManager] calls — is a silent no-op
 * without at least one live `AppCompatDelegate`, which only a real `AppCompatActivity` creates.
 * Confirmed live: with a plain `ComponentActivity`, selecting a language in Settings updated
 * local UI state but never changed `AppCompatDelegate.getApplicationLocales()` or survived an
 * app relaunch, while the OS's own `LocaleManager` (`cmd locale set-app-locales`) worked fine —
 * proving the string resources themselves were correct and the gap was purely this Activity's
 * missing AppCompat delegate.
 */
/** The default navigation-bar scrims of enableEdgeToEdge() (androidx.activity), kept explicit so the theme-following re-application matches them. */
private val NAV_LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val NAV_DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    /**
     * Retrieved the same way `AppNavHost`'s internal `hiltViewModel()` call resolves it —
     * both default to the Activity's own `ViewModelStoreOwner`, so this is the same instance,
     * not a second one. Needed here specifically so [handleIntent] (an Activity lifecycle
     * callback, not a Composable) can reach it.
     */
    private val navHostViewModel: AppNavHostViewModel by viewModels()

    /** The app's existing key-value settings store; see [PREF_DARK_THEME]. */
    @Inject lateinit var languageManager: com.tappyai.app.language.LanguageManager

    @Inject
    lateinit var appearance: AppearanceStore

    @Inject
    lateinit var productFlags: ProductFlagsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // TappyAI is Vietnamese-first, but with no explicit choice AppCompat falls back to the
        // DEVICE locale — so an `en-US` handset got an English UI even though 1118 of 1119 strings
        // are translated. Applied from the Activity, not Application.onCreate: on API 33+ AppCompat
        // delegates to the framework LocaleManager and a call made before any Activity exists does
        // not persist (verified — `cmd locale get-app-locales` stayed empty).
        languageManager.applyDefaultIfUnset()
        enableEdgeToEdge()
        handleIntent(intent)
        // Read once, before the first frame; an unreadable store degrades to "follow the system".
        val initialMode = appearance.initialMode()

        setContent {
            // The appearance mode (see [AppearanceMode] / [AppearanceStore]): SYSTEM until the
            // person picks Light or Dark — in Settings ("Giao diện") or with the Home top-bar
            // toggle — and back to SYSTEM when they pick "Theo hệ thống" again. Kept in DataStore
            // so it survives a full restart; in SYSTEM the OS setting keeps applying live. The
            // first frame reads the store synchronously so an explicit choice is honoured from the
            // first frame instead of flashing the system palette once. This stays the ONE place
            // the app resolves light/dark; everything below, Home V3 included, reads the resolved
            // value rather than asking the system again.
            val mode by appearance.mode.collectAsStateWithLifecycle(initialValue = initialMode)
            val isDark = resolveDarkTheme(mode = mode, systemDark = isSystemInDarkTheme())

            // The system bars' icon colour follows the APP's resolved theme, not the system's: the plain
            // enableEdgeToEdge() above decides once, at start, from the SYSTEM setting — so after the person
            // flips the in-app toggle (or the system theme changes while the app is open) the status-bar clock
            // stayed white on a light screen (matrix 02/10). Re-applied whenever [isDark] changes; same
            // transparent bars and default navigation scrims as enableEdgeToEdge()'s own defaults.
            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark },
                    navigationBarStyle = SystemBarStyle.auto(NAV_LIGHT_SCRIM, NAV_DARK_SCRIM) { isDark },
                )
                onDispose { }
            }

            // Minimum-version flag (`flags.androidMinVersion`, not served by the web yet): read at start, FAIL-OPEN.
            // 02/12 (iOS "suggest"): a newer minimum is a SOFT suggestion - a dialog that never blocks the app, "Later" silences that minimum for 24 h.
            // The full-screen UpdateRequiredScreen is no longer shown from here.
            LaunchedEffect(Unit) { productFlags.refresh() }
            val minVersion by productFlags.androidMinVersion.collectAsStateWithLifecycle()
            val softMemory = remember { SoftUpdateMemory(this@MainActivity) }
            var snoozeTick by remember { mutableIntStateOf(0) }
            val suggestUpdate = remember(minVersion, snoozeTick) {
                SoftUpdate.shouldSuggest(minVersion, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, softMemory.snoozedMin, softMemory.snoozedAt, System.currentTimeMillis())
            }

            TappyAITheme(darkTheme = isDark) {
                AppNavHost(
                    isDarkTheme = isDark,
                    // The Home toggle is an explicit choice of the OTHER side, never a reset.
                    onToggleDarkTheme = {
                        lifecycleScope.launch { appearance.set(if (isDark) AppearanceMode.Light else AppearanceMode.Dark) }
                    },
                    viewModel = navHostViewModel,
                )
                if (suggestUpdate) {
                    SoftUpdateDialog(
                        onUpdate = { openPlayStore(this@MainActivity) },
                        onLater = { minVersion?.let { softMemory.snooze(it, System.currentTimeMillis()) }; snoozeTick++ },
                    )
                }
            }
        }
    }

    /** The OAuth redirect (`tappyai://auth-callback`) arrives here when the app is already
     *  running in the background — `onCreate`'s intent covers the (less common) cold-start
     *  case, e.g. if the OS killed the app while the browser/Custom-Tab was open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // G1-F: an inbound system share (another app → Share → Tappy) has no data URI; it
        // carries its payload in extras. Handled before the deep-link path so the two never
        // compete — a share intent is never also a link intent.
        // G1 completion: a text selection sent through the toolbar (ACTION_PROCESS_TEXT) is
        // the same inbound shape — extras, no data URI — and takes the same path.
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_PROCESS_TEXT) {
            navHostViewModel.handleIncomingShare(intent)
            return
        }
        val uri = intent.data ?: return
        if (uri.scheme == "tappyai") {
            navHostViewModel.handleDeepLink(intent)
            return
        }
        // App Links (prepared, off by default): a verified https://<origin>/r/<slug> arrives here
        // only when the PublicLinkActivity alias is enabled. The public page is the product — show
        // it in a session-bound Custom Tab. If no browser offers Custom Tabs, the app simply opens.
        if (PublicWebLinks.isPublicResultLink(uri.toString(), BuildConfig.WEB_APP_URL)) {
            PublicLinkOpener.open(this, uri)
        }
    }
}
