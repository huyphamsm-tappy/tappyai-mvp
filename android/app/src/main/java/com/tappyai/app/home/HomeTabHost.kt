package com.tappyai.app.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tappyai.app.ProductFlags
import com.tappyai.app.account.AccountGate
import com.tappyai.app.currency.CurrencyRoute
import com.tappyai.app.currency.CurrencyScreen
import com.tappyai.app.deals.DealsRoute
import com.tappyai.app.deals.DealsScreen
import com.tappyai.app.fortune.FortuneHubScreen
import com.tappyai.app.fortune.FortuneRoute
import com.tappyai.app.fortune.tarot.TarotScreen
import com.tappyai.app.fortune.tuvi.TuViScreen
import com.tappyai.app.fortune.zodiac.ZodiacScreen
import com.tappyai.app.games.GamesRoute
import com.tappyai.app.games.GamesScreen
import com.tappyai.app.groupdining.GroupDiningScreen
import com.tappyai.app.recommendations.RecommendationsRoute
import com.tappyai.app.recommendations.RecommendationsScreen
import com.tappyai.app.scan.ScanRoute
import com.tappyai.app.scan.ScanScreen
import com.tappyai.app.scamshield.ScamShieldRoute
import com.tappyai.app.scamshield.ScamShieldScreen
import com.tappyai.app.splitbill.SplitBillRoute
import com.tappyai.app.splitbill.SplitBillScreen
import com.tappyai.app.translate.TranslateRoute
import com.tappyai.app.translate.TranslateScreen
import com.tappyai.app.vietwriter.VietWriterRoute
import com.tappyai.app.vietwriter.VietWriterScreen

/** The destination of a hidden tool: draws nothing and pops back to wherever the user came from. */
@Composable
private fun LeaveHiddenTool(onLeave: () -> Unit) {
    LaunchedEffect(Unit) { onLeave() }
}

/**
 * The Home tab's content. Hosts its own nested NavHost (Landing → Fortune sub-screens)
 * so each flow drills in with its own back stack without touching the app shell or other tabs.
 * [onNavigateToTab] is forwarded from the shell so the launchpad's quick actions can still
 * switch top-level tabs. [onOpenChatWithPrefill] likewise reaches back to the shell to open the
 * Chat tab pre-filled (used by the recommendations "ask Tappy" shortcut), since Chat is a shell
 * tab and can't be reached from this tab-local NavHost.
 */
@Composable
fun HomeTabHost(
    onNavigateToTab: (HomeTab) -> Unit,
    onOpenChatWithPrefill: (String) -> Unit,
    onOpenChatWithCategory: (String) -> Unit,
    onOpenConversation: (String) -> Unit,
    onSignIn: () -> Unit = {},
    /** Home's ask box "+ → Deep Research": the Chat tab, the next question set to Deep Research. */
    onOpenChatDeep: () -> Unit = {},
) {
    val navController = rememberNavController()
    ReportNestedScreen(HomeTab.Home, navController)

    NavHost(navController = navController, startDestination = HomeTabRoute.Landing) {
        composable<HomeTabRoute.Landing> {
            HomeScreen(
                onNavigateToTab = onNavigateToTab,
                onOpenChatWithCategory = onOpenChatWithCategory,
                onOpenChatWithPrefill = onOpenChatWithPrefill,
                onOpenChatDeep = onOpenChatDeep,
                onOpenConversation = onOpenConversation,
                onOpenTranslate = { navController.navigate(TranslateRoute.Main) },
                onOpenCurrency = { navController.navigate(CurrencyRoute.Main) },
                onOpenDeals = { navController.navigate(DealsRoute.Main) },
                onOpenGames = { navController.navigate(GamesRoute.Main) },
                onOpenScan = { navController.navigate(ScanRoute.Main) },
                onOpenScamShield = { navController.navigate(ScamShieldRoute.Main) },
                onOpenVietWriter = { navController.navigate(VietWriterRoute.Main) },
                onOpenTappyTogether = { navController.navigate(HomeTabRoute.GroupDining) },
                onOpenSplitBill = { navController.navigate(SplitBillRoute.Main) },
                onOpenSmartTools = { navController.navigate(HomeTabRoute.SmartTools) },
            )
        }
        // The catalogue page: the SAME destinations the landing's callbacks above navigate to,
        // keyed by the registry id — one route table, read from two surfaces.
        composable<HomeTabRoute.SmartTools> {
            SmartToolsScreen(
                onBack = { navController.popBackStack() },
                onOpen = { id ->
                    when (id) {
                        SmartToolId.Scan -> navController.navigate(ScanRoute.Main)
                        SmartToolId.Translate -> navController.navigate(TranslateRoute.Main)
                        SmartToolId.Currency -> navController.navigate(CurrencyRoute.Main)
                        SmartToolId.Split -> navController.navigate(SplitBillRoute.Main)
                        SmartToolId.Safety -> navController.navigate(ScamShieldRoute.Main)
                        SmartToolId.Together -> navController.navigate(HomeTabRoute.GroupDining)
                        SmartToolId.Fortune -> navController.navigate(FortuneRoute.Hub)
                        SmartToolId.Captions -> navController.navigate(VietWriterRoute.Main)
                    }
                },
            )
        }
        composable<HomeTabRoute.GroupDining> {
            // Everything but the chat with Tappy needs an account (web #357): a visitor may look, not use.
            AccountGate(onSignIn = onSignIn) { GroupDiningScreen(onBack = { navController.popBackStack() }) }
        }
        composable<SplitBillRoute.Main> {
            // Runs entirely on the phone, and is locked for a visitor all the same (web AccountGate does too).
            AccountGate(onSignIn = onSignIn) { SplitBillScreen(onBack = { navController.popBackStack() }) }
        }
        composable<RecommendationsRoute.Main> {
            // Hidden (ProductFlags.SHOW_RECOMMENDATIONS, web owner decision 2026-11-20): a stale route leaves at once.
            if (ProductFlags.SHOW_RECOMMENDATIONS) {
                RecommendationsScreen(
                    onBack = { navController.popBackStack() },
                    onAskAboutPlace = { prompt -> onOpenChatWithPrefill(prompt) },
                    // "Xem thêm" → the community Explore feed these places come from (web: /reviews).
                    onSeeMore = { onNavigateToTab(HomeTab.Explore) },
                )
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<TranslateRoute.Main> {
            // Hidden (ProductFlags.SHOW_TRANSLATE, owner decision 2026-10-25): a stale route leaves at once.
            if (ProductFlags.SHOW_TRANSLATE) {
                TranslateScreen(onBack = { navController.popBackStack() })
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<ScamShieldRoute.Main> {
            AccountGate(onSignIn = onSignIn) { ScamShieldScreen(onBack = { navController.popBackStack() }) }
        }
        composable<ScanRoute.Main> {
            // Hidden (ProductFlags.SHOW_SCAN, web SHOW_SCAN = false): a stale route leaves at once.
            if (ProductFlags.SHOW_SCAN) {
                AccountGate(onSignIn = onSignIn) { ScanScreen(onBack = { navController.popBackStack() }) }
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<VietWriterRoute.Main> {
            // Hidden (ProductFlags.SHOW_VIET_CONTENT, owner decision 2026-10-25): a stale route leaves at once.
            if (ProductFlags.SHOW_VIET_CONTENT) {
                VietWriterScreen(onBack = { navController.popBackStack() })
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<CurrencyRoute.Main> {
            // Hidden (ProductFlags.SHOW_CURRENCY, web SHOW_CURRENCY = false): a stale route leaves at once.
            if (ProductFlags.SHOW_CURRENCY) {
                AccountGate(onSignIn = onSignIn) { CurrencyScreen(onBack = { navController.popBackStack() }) }
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<DealsRoute.Main> {
            DealsScreen(onBack = { navController.popBackStack() })
        }
        composable<GamesRoute.Main> {
            GamesScreen(onBack = { navController.popBackStack() })
        }
        // Hidden (ProductFlags.SHOW_FORTUNE, owner decision 2026-11-18): a stale route to any fortune
        // screen leaves at once.
        composable<FortuneRoute.Hub> {
            if (ProductFlags.SHOW_FORTUNE) {
                FortuneHubScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTarot = { navController.navigate(FortuneRoute.Tarot) },
                    onOpenTuVi = { navController.navigate(FortuneRoute.TuVi) },
                    onOpenZodiac = { navController.navigate(FortuneRoute.Zodiac) },
                )
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<FortuneRoute.Tarot> {
            if (ProductFlags.SHOW_FORTUNE) {
                TarotScreen(onBack = { navController.popBackStack() })
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<FortuneRoute.TuVi> {
            if (ProductFlags.SHOW_FORTUNE) {
                TuViScreen(onBack = { navController.popBackStack() })
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
        composable<FortuneRoute.Zodiac> {
            if (ProductFlags.SHOW_FORTUNE) {
                ZodiacScreen(onBack = { navController.popBackStack() })
            } else {
                LeaveHiddenTool(onLeave = { navController.popBackStack() })
            }
        }
    }
}
