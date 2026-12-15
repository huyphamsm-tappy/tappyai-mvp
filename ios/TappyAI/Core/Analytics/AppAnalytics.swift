import Foundation
import FirebaseAnalytics

/// One analytics event, built only from the closed lists below. There is no free-text parameter on purpose:
/// no chat text, prompt, email, phone number or location can reach Google Analytics through this type.
struct AnalyticsEvent: Equatable {
    let name: String
    let params: [String: String]

    // MARK: Names (GA4 recommended names where one exists; none duplicates what Firebase records by itself)
    static let screenViewName = "screen_view"
    static let loginName = "login"
    static let chatSentName = "chat_message_sent"
    static let scamCheckName = "scam_shield_check"
    static let repostName = "review_repost"

    /// The only parameter values a caller may send. Anything else is dropped, so a typo or a future
    /// free-text value cannot leak.
    static let allowedScreens: Set<String> = ["home", "chat", "explore", "deals", "profile", "subscription", "scam_shield"]
    static let allowedLoginMethods: Set<String> = ["password", "email_otp", "google", "apple", "zalo"]
    static let allowedScamKinds: Set<String> = ["message", "link"]

    static func screen(_ name: String) -> AnalyticsEvent? {
        guard allowedScreens.contains(name) else { return nil }
        // `screen_view` is a GA4 recommended event: screen_name + screen_class are its documented parameters.
        return AnalyticsEvent(name: screenViewName, params: ["screen_name": name, "screen_class": name])
    }

    static func login(method: String) -> AnalyticsEvent? {
        guard allowedLoginMethods.contains(method) else { return nil }
        return AnalyticsEvent(name: loginName, params: ["method": method])
    }

    /// `hasAttachment` is the only thing recorded about a chat message — never its text.
    static func chatSent(hasAttachment: Bool) -> AnalyticsEvent {
        AnalyticsEvent(name: chatSentName, params: ["has_attachment": hasAttachment ? "yes" : "no"])
    }

    static func scamCheck(kind: String) -> AnalyticsEvent? {
        guard allowedScamKinds.contains(kind) else { return nil }
        return AnalyticsEvent(name: scamCheckName, params: ["kind": kind])
    }

    static func repost() -> AnalyticsEvent { AnalyticsEvent(name: repostName, params: [:]) }
}

/// The single door to Google Analytics for Firebase. A no-op when the build has no `GoogleService-Info.plist`
/// (forks, CI runs without the secret). Uses the Firebase app already configured by `FirebaseSetup`: it never
/// configures Firebase itself, so it cannot configure it twice. No advertising ID is read (the SDK product is
/// `FirebaseAnalyticsWithoutAdIdSupport`) and no App Tracking Transparency prompt is involved.
enum AppAnalytics {
    /// The `GoogleService-Info.plist` the Firebase Console hands out for this app carries
    /// `IS_ANALYTICS_ENABLED = false` (checked 15/12 on a freshly downloaded file), and with that flag the SDK
    /// may collect nothing — the most likely reason the iOS stream stayed empty (to be confirmed with DebugView).
    /// An explicit runtime switch overrides the plist. Call once, right after `FirebaseSetup.configureIfAvailable()`.
    /// Analytics only: no advertising ID is read (WithoutAdIdSupport) and there is no tracking prompt.
    static func enableCollection() {
        guard FirebaseSetup.isAvailable else { return }
        Analytics.setAnalyticsCollectionEnabled(true)
    }

    static func log(_ event: AnalyticsEvent?) {
        guard let event else { return }
        #if DEBUG
        AppLogger.app.info("analytics (debug) \(event.name)")
        #endif
        guard FirebaseSetup.isAvailable else { return }
        Analytics.logEvent(event.name, parameters: event.params.isEmpty ? nil : event.params)
    }
}
