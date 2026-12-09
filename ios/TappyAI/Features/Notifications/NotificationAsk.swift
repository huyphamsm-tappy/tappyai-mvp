import Foundation
import UserNotifications

extension Notification.Name {
    /// Posted by the chat when a reply finished (a whole one, not stopped or cut). The shell uses it to ask, once and at a good moment, for the notification permission.
    static let chatAnswerCompleted = Notification.Name("tappy.chatAnswerCompleted")
}

/// When to ask a signed-in person for the notification permission (decided 09/12/2026): not at the first launch, when they have seen nothing of the app,
/// but after the first answer they received, with a short sentence on what the notifications are for. A «Để sau» is asked again once, a week later; a
/// refusal at the system dialog is final (iOS never shows it twice), and the setting stays in Cài đặt → Thông báo.
enum NotificationAsk {
    /// How many times our own explanation is shown at most.
    static let maxAsks = 2
    /// The wait between two explanations.
    static let gap: TimeInterval = 7 * 24 * 3600

    /// The rule, pure. `status` is what the system says now: only «not decided yet» is worth asking (authorised, denied or provisional are left alone).
    static func shouldAsk(status: UNAuthorizationStatus, signedIn: Bool, asks: Int, lastAskedAt: Date?, now: Date) -> Bool {
        guard signedIn, status == .notDetermined, asks < maxAsks else { return false }
        if let last = lastAskedAt, now.timeIntervalSince(last) < gap { return false }
        return true
    }
}

/// How often the explanation was shown (kept on the phone only).
struct NotificationAskMemory {
    private let defaults: UserDefaults
    private let countKey = "notification.ask.count"
    private let lastKey = "notification.ask.last"

    init(defaults: UserDefaults = .standard) { self.defaults = defaults }

    var asks: Int { defaults.integer(forKey: countKey) }
    var lastAskedAt: Date? { defaults.object(forKey: lastKey) as? Date }

    func recordAsk(at date: Date = Date()) {
        defaults.set(asks + 1, forKey: countKey)
        defaults.set(date, forKey: lastKey)
    }
}
