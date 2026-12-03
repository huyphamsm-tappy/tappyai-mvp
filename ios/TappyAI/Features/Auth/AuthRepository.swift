import Foundation

/// Orchestrates all authentication actions and updates the single authority (`SessionStore`).
/// Transport + routing only — every product rule stays server-side (Thin Client, docs/ios/14).
@MainActor
final class AuthRepository {
    private let auth: AuthService
    private let anon: AnonymousSessionService
    private let gate: ProfileGateService
    private let onboarding: OnboardingService
    private let zalo: ZaloAuthController
    private let webAuth: WebAuthenticator
    private let session: SessionStore
    private let callbackStates: AuthCallbackStateStore
    private let appleCredentials: AppleCredentialStore
    /// Used only to save the name Apple sends on the first authorisation.
    private let profile: ProfileService?
    /// Runs first on every sign-out (and on account deletion, which signs out): set by the composition
    /// root to remove this device's push registration while the session still authorises the call.
    var beforeSignOut: (() async -> Void)?
    private let log = AppLogger.auth

    /// Deep-link scheme + Google redirect (survey §5.1). Register these in Info.plist + Supabase allow-list (D4).
    private let callbackScheme = "tappyai"
    /// 🚨 Must be one of the URLs in Supabase → Authentication → URL Configuration → Redirect URLs. Anything else is silently
    /// replaced by the Site URL (https://www.tappyai.com): the in-app browser then lands on the website Home page and never
    /// returns to the app (TestFlight build 154). The allow-listed native URL is `tappyai://auth-callback` (Android uses it too).
    private let googleRedirect = AuthCallbackURL.googleRedirect

    init(auth: AuthService, anon: AnonymousSessionService, gate: ProfileGateService,
         onboarding: OnboardingService, zalo: ZaloAuthController, webAuth: WebAuthenticator,
         session: SessionStore, callbackStates: AuthCallbackStateStore = AuthCallbackStateStore(),
         appleCredentials: AppleCredentialStore = AppleCredentialStore(), profile: ProfileService? = nil) {
        self.auth = auth; self.anon = anon; self.gate = gate; self.onboarding = onboarding
        self.zalo = zalo; self.webAuth = webAuth; self.session = session
        self.callbackStates = callbackStates
        self.appleCredentials = appleCredentials; self.profile = profile
    }

    // MARK: Launch

    /// Reconcile the app session with the SDK after the synchronous Keychain bootstrap (survey §6):
    /// adopt a restored user session, else obtain a server-authoritative anonymous session (D1).
    func reconcileOnLaunch() async {
        if let tokens = await auth.currentTokens(), let uid = await auth.currentUserId() {
            // The SDK also persists the GUEST session: that is a guest, not an account (no profile gate, no sign-out).
            if tokens.isAnonymousSession {
                // 03/12: through `adoptAnonymousSession`, never `didAuthenticate`: this runs a moment AFTER the Keychain bootstrap, and a guest
                // session the SDK still held replaced the account the person was signed in with — or wiped the «session ended» notice a failed
                // renewal had just raised (UI test testExpiredSessionShowsNotice). A guest never overrides an account.
                session.adoptAnonymousSession(tokens, anonymousId: tokens.claims?.subject ?? "unknown")
                return
            }
            let onboarded = await gate.isOnboarded(userId: uid)
            session.didAuthenticate(tokens, onboarded: onboarded)
        } else {
            await ensureAnonymousSession()
        }
    }

    /// Best-effort anonymous session via the stable contract. Degrades gracefully if the backend
    /// capability is not yet live (survey §0 governance) — browsing still works, just cookieless.
    func ensureAnonymousSession() async {
        guard !session.state.isAuthenticated else { return }
        do {
            let result = try await anon.start()
            session.adoptAnonymousSession(result.tokens, anonymousId: result.anonymousId)
            log.info("anonymous session adopted")
        } catch {
            log.info("anonymous session unavailable (backend dependency) — continuing without a token")
        }
    }

    // MARK: Email OTP (survey §1.5)

    func sendEmailOTP(email: String) async throws { try await auth.sendEmailOTP(email: email) }

    func verifyEmailOTP(email: String, code: String) async throws {
        let claimToken = anonymousTokenToClaim()   // C33
        let tokens = try await auth.verifyEmailOTP(email: email, token: code)
        await finishAuthentication(tokens)
        await claimAnonymousHistory(claimToken)
    }

    // MARK: Email + password sign-in

    func signIn(email: String, password: String) async throws {
        let claimToken = anonymousTokenToClaim()   // C33 — read BEFORE the session is replaced
        let tokens = try await auth.signIn(email: email, password: password)
        await finishAuthentication(tokens)
        await claimAnonymousHistory(claimToken)
    }

    // MARK: Register (survey §1.6) — returns true if a session was issued, false if "check your email"

    func register(email: String, password: String, fullName: String) async throws -> Bool {
        let claimToken = anonymousTokenToClaim()   // C33
        guard let tokens = try await auth.register(email: email, password: password, fullName: fullName) else {
            return false
        }
        await finishAuthentication(tokens)
        await claimAnonymousHistory(claimToken)
        return true
    }

    // MARK: Google (survey §5.1)

    func signInWithGoogle() async throws {
        let claimToken = anonymousTokenToClaim()   // C33 — read BEFORE the session is replaced
        let url = try auth.oauthURL(provider: .google, redirectTo: googleRedirect)
        let callback = try await webAuth.authenticate(url: url, callbackScheme: callbackScheme)
        _ = try AuthCallbackPolicy.google(callback)   // MOB-1: PKCE code only, never a token fragment
        let tokens = try await auth.session(fromCallback: callback)
        await finishAuthentication(tokens)
        await claimAnonymousHistory(claimToken)
    }

    // MARK: Sign in with Apple — native sheet, then Supabase signInWithIdToken (provider apple)

    /// `appleUserId` is kept so a later revocation can be noticed; `fullName` is what Apple sent on the
    /// FIRST authorisation only (nil afterwards) and is saved once, if the profile has no name yet.
    func signInWithApple(idToken: String, nonce: String, appleUserId: String? = nil, fullName: String? = nil) async throws {
        let claimToken = anonymousTokenToClaim()   // C33 — read BEFORE the session is replaced
        let tokens = try await auth.signInWithApple(idToken: idToken, nonce: nonce)
        if let appleUserId, !appleUserId.isEmpty { appleCredentials.record(appleUserId) }
        await finishAuthentication(tokens)
        await claimAnonymousHistory(claimToken)
        await saveAppleName(fullName)
    }

    /// Best effort, and never over a name the person already has: Apple's name is a convenience, and
    /// the sign-in it follows has already succeeded.
    private func saveAppleName(_ fullName: String?) async {
        guard let fullName, !fullName.isEmpty, let profile else { return }
        do {
            let current = try await profile.fetchProfile()
            guard current.fullName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
            try await profile.updateProfile(fullName: fullName, bio: nil)
            log.info("apple name saved to the profile")
        } catch {
            log.info("apple name not saved — continuing signed in")
        }
    }

    // MARK: Zalo (survey §5.2 · D2) — one ASWebAuthenticationSession; existing routes; no new endpoints

    func signInWithZalo() async throws {
        let claimToken = anonymousTokenToClaim()   // C33
        // MOB-1: a fresh state per attempt; the callback is accepted only if the server echoes it.
        let appState = callbackStates.begin()
        let callback: URL
        do { callback = try await zalo.authenticate(appState: appState) }
        catch { callbackStates.clear(); throw error }
        // Server sends tokens in the URL fragment: tappyai://auth/callback#access_token=…&state=…
        switch try AuthCallbackPolicy.zalo(callback, states: callbackStates) {
        case let .tokens(access, refresh):
            let tokens = try await auth.hydrate(accessToken: access, refreshToken: refresh)
            await finishAuthentication(tokens)
        case .pkceCode:
            let tokens = try await auth.session(fromCallback: callback)
            await finishAuthentication(tokens)
        }
        await claimAnonymousHistory(claimToken)
    }

    // MARK: Onboarding (survey §1.9)

    func submitOnboarding(interests: [String], city: String) async throws {
        try await onboarding.submit(interests: interests, city: city)
        session.didCompleteOnboarding()
    }

    // MARK: Sign-out (survey §1.3)

    private var signingOut = false

    func signOut() async {
        // 03/11: the Apple-credential monitor, the settings row and the account-deletion screen can all call this at once; the second call
        // ran the push-token unregister and the server sign-out again against a session already gone.
        guard !signingOut else { return }
        signingOut = true
        defer { signingOut = false }
        await beforeSignOut?()   // e.g. unregister this device's push token while the session can still authorise it
        appleCredentials.clear()
        await auth.signOut()
        session.logout()
        await ensureAnonymousSession()   // return to an anonymous session, not a tokenless state
    }

    // MARK: Helpers

    /// After any successful sign-in: apply the server-side onboarding gate and update `SessionStore`.
    /// The backend guarantees anon→account carry-over (history preservation, no duplicate identity,
    /// seamless upgrade); the client does NOT implement convert/merge (survey §0).
    /**
     The anonymous access token in play right now, captured BEFORE a sign-in replaces it.

     🚨 C33. Order matters: `finishAuthentication` swaps the session, so by the time the new
     account exists the guest token is gone. It has to be read first, and it is only meaningful
     while the current state is `.anonymous`.
     */
    private func anonymousTokenToClaim() -> String? {
        guard case .anonymous = session.state else { return nil }
        return session.currentAccessTokenForClaim
    }

    /**
     Hands a guest's conversations to the account that just signed in (C33).

     Best-effort: sign-in has already succeeded by the time this runs, so a failure here is logged
     and swallowed. Blocking or failing the sign-in over history transfer would be a worse outcome
     than the history loss it is fixing.
     */
    private func claimAnonymousHistory(_ anonymousToken: String?) async {
        guard let anonymousToken, !anonymousToken.isEmpty else { return }
        do {
            try await anon.claim(anonymousAccessToken: anonymousToken)
            log.info("anonymous history claimed")
        } catch {
            log.info("anonymous history claim failed — continuing signed in")
        }
    }

    /// After any successful sign-in: apply the server-side onboarding gate and update `SessionStore`.
    private func finishAuthentication(_ tokens: AuthTokens) async {
        // Prefer extracting the subject directly from the JWT payload (no SDK round-trip needed).
        // The SDK call can return nil under transient state inconsistency immediately after sign-in,
        // which would silently skip onboarding for new users.
        // C53 — `tokens.access` does not exist; AuthTokens declares `accessToken`
        // (Core/Session/AuthState.swift:5). The file had never been compiled, so this sat here.
        if let uid = jwtSubject(from: tokens.accessToken) {
            let onboarded = await gate.isOnboarded(userId: uid)
            session.didAuthenticate(tokens, onboarded: onboarded)
            return
        }
        // Fallback: SDK call; if still nil, mark onboarded to avoid permanently locking out the user.
        if let uid = await auth.currentUserId() {
            let onboarded = await gate.isOnboarded(userId: uid)
            session.didAuthenticate(tokens, onboarded: onboarded)
        } else {
            session.didAuthenticate(tokens, onboarded: true)
        }
    }

    private func jwtSubject(from jwt: String) -> String? {
        let parts = jwt.split(separator: ".", maxSplits: 2, omittingEmptySubsequences: false)
        guard parts.count == 3 else { return nil }
        var b64 = String(parts[1])
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        while b64.count % 4 != 0 { b64 += "=" }
        guard let data = Data(base64Encoded: b64),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return obj["sub"] as? String
    }
}
