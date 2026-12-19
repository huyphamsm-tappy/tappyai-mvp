import SwiftUI
import Supabase

/// Composition root — the single place that wires concrete implementations together at launch
/// (pragmatic DI, ADR-001/008). Exposes the app-scoped stores injected into the SwiftUI environment,
/// and registers cross-cutting services in `DIContainer` for non-View code.
@MainActor
final class AppDependencies: AppObservableObject {
    let env: AppEnvironment
    let session: SessionStore
    let router: AppRouter
    let theme: ThemeManager
    let localization: LocalizationManager
    let api: APIClient
    let streaming: StreamingClient
    let deepLinks: DeepLinkHandler
    let entitlements: EntitlementService
    let paymentProvider: StoreKitProvider
    let supabase: SupabaseClient
    let authService: AuthService
    let authRepository: AuthRepository
    let configService: AppConfigService
    let notificationManager: NotificationManager
    /// The unread count of the in-app inbox, read by the tab bar (it must not live in one screen).
    let notificationCenter: NotificationCenterStore
    let safety: SafetyStore
    /// One-time «share data with AI» consent (App Review 5.1.2(i)); the networking layer enforces it too.
    let aiConsent = AIConsentCoordinator()

    init(env: AppEnvironment = .current) {
        self.env = env

        // I-04: the Keychain survives deleting the app; a first launch of a fresh install must not resume the previous owner's session.
        FreshInstallGuard.run(tokens: KeychainTokenStorage())

        // Infrastructure + auth engine first, so SessionStore can delegate refresh to the SDK.
        let supabase = SupabaseClientProvider.make(env)
        let authService = SupabaseAuthService(supabase: supabase)

        // SessionStore is the single JWT authority; refresh is SDK-backed (ADR-004/005).
        #if DEBUG
        // CI screenshot test `-uitest-expired`: the CI runner has no real Supabase, so a renewal there is «no connection» (which keeps the
        // session since 03/11), never «refused». This makes the renewal REFUSED, as the server does for a dead token. Debug builds only.
        let refresher: TokenRefreshing = ProcessInfo.processInfo.arguments.contains("-uitest-expired")
            ? UnavailableTokenRefreshing()
            : SupabaseTokenRefreshing(auth: authService)
        #else
        let refresher: TokenRefreshing = SupabaseTokenRefreshing(auth: authService)
        #endif
        let session = SessionStore(storage: KeychainTokenStorage(), refresher: refresher)
        let interceptor = AuthInterceptor(provider: SessionAuthProvider(session: session))
        let api = URLSessionAPIClient(baseURL: env.apiBaseURL, auth: interceptor)

        let configService = AppConfigService(api: api)

        self.supabase = supabase
        self.authService = authService
        self.session = session
        self.api = api
        self.configService = configService
        self.streaming = URLSessionStreamingClient(baseURL: env.apiBaseURL, auth: interceptor)
        let router = AppRouter()
        let deepLinks = DeepLinkHandler()
        self.router = router
        self.theme = ThemeManager()
        self.localization = LocalizationManager()
        self.deepLinks = deepLinks
        self.entitlements = ServerEntitlementService(api: api)
        self.paymentProvider = StoreKitProvider(api: api, session: session)
        self.notificationManager = NotificationManager(api: api, deepLinks: deepLinks, router: router, session: session)
        self.notificationCenter = NotificationCenterStore(service: NotificationsService(api: api), supabase: supabase, session: session,
                                                          messaging: MessagingService(api: api))
        self.safety = SafetyStore(service: SafetyService(api: api), config: configService, session: session)

        // Auth feature wiring (Phase 1).
        let webAuth = WebAuthenticator()
        self.authRepository = AuthRepository(
            auth: authService,
            anon: AnonymousSessionService(api: api, auth: authService),
            gate: ProfileGateService(supabase: supabase),
            onboarding: OnboardingService(api: api),
            zalo: ZaloAuthController(apiBaseURL: env.apiBaseURL, webAuth: webAuth, callbackScheme: "tappyai"),
            webAuth: webAuth,
            session: session,
            profile: ProfileService(api: api)
        )

        registerServices()
        // Every sign-out (and the sign-out that follows account deletion) first releases THIS phone's push
        // registration, while the session can still authorise the call.
        // A real account's session that cannot be renewed → guest + notice; a fresh guest session keeps chat usable.
        session.onSessionEnded = { [weak self] in Task { await self?.authRepository.ensureAnonymousSession() } }
        authRepository.beforeSignOut = { [weak self] in
            await self?.notificationManager.releaseThisDevice()
            // The pictures this phone saved from Messenger conversations belong to the account that is leaving: remove them (never throws).
            ChatPhotoFiles.clearAll(base: ChatPhotoFiles.defaultBase)
        }
        AppLogger.app.info("Dependencies composed (env=\(env.kind.rawValue))")
    }

    private func registerServices() {
        let c = DIContainer.shared
        c.register(APIClient.self, instance: api)
        // Commerce handoff beacon (CCP event 6): opaque ids to /api/commerce/handoff, events to the logger.
        c.register(CommerceHandoffTransport.self, instance: APICommerceHandoffTransport(api: api))
        c.register(CommerceEventSink.self, instance: LoggingCommerceEventSink())
        c.register(StreamingClient.self, instance: streaming)
        c.register(EntitlementService.self, instance: entitlements)
        c.register(SupabaseClient.self, instance: supabase)
        c.register(AppConfigService.self, instance: configService)
        c.register(NotificationManager.self, instance: notificationManager)
        // Explore video pipeline handle for the feed player and the post menu (every route answers 404 while the server flag is off).
        ExploreVideoRuntime.service = ExploreVideoService(api: api)
    }

    /// Fast, synchronous launch routing (F12): read Keychain, pick the root, no blocking network.
    /// Then asynchronously reconcile with the SDK session / obtain an anonymous session (survey §6).
    func bootstrap() {
        AppLogger.performance.measure("bootstrap") { session.bootstrap() }
        Task { await authRepository.reconcileOnLaunch() }
        Task { await notificationManager.registerIfAuthorized() }
        Task { await safety.refresh() }
        // Sign in with Apple: notice the person revoking the app in iOS Settings and sign out.
        appleMonitor = AppleCredentialMonitor { [weak self] in await self?.authRepository.signOut() }
        appleMonitor?.start()
    }

    private var appleMonitor: AppleCredentialMonitor?

    func handleDeepLink(_ urlOrPath: String) {
        if let target = deepLinks.target(for: urlOrPath) { router.handle(target) }
    }
}
