import Foundation
import ObjectiveC

/// Makes EVERY string lookup follow the language chosen INSIDE the app (`LocalizationManager`), not the phone's language.
///
/// Why: SwiftUI `Text("key")` reads the language from the environment (`.environment(\.locale, …)`), but `NSLocalizedString`, `String(localized:)`,
/// `String(format: NSLocalizedString…)` and every `navigationTitle(String)` / error text built from them read `Bundle.main`, i.e. the PHONE's language.
/// With the app in Vietnamese on an English phone the screens mixed the two ("Bài viết mới" title next to "Choose video"). Roughly 740 call sites
/// use `NSLocalizedString`, so the one fix is at the bundle: `Bundle.main` answers `localizedString(forKey:)` from the `.lproj` of the app language.
///
/// The language is read on every call (cheaply cached per code), so switching language at runtime needs no restart. A key the app-language table does
/// not have falls back to what the system would have answered, exactly as before.
final class AppLanguageBundle: Bundle, @unchecked Sendable {
    nonisolated(unsafe) private static var cache: [String: Bundle] = [:]
    private static let lock = NSLock()

    /// Turns `Bundle.main` into an `AppLanguageBundle` (once; a second call does nothing).
    static func install() {
        guard object_getClass(Bundle.main) != AppLanguageBundle.self else { return }
        object_setClass(Bundle.main, AppLanguageBundle.self)
    }

    /// The `.lproj` bundle of the app language, or nil when the build has none for it.
    private static func languageBundle() -> Bundle? {
        let code = LocalizationManager.currentLanguageCode
        lock.lock()
        defer { lock.unlock() }
        if let cached = cache[code] { return cached }
        guard let path = Bundle.main.path(forResource: code, ofType: "lproj"), let bundle = Bundle(path: path) else { return nil }
        cache[code] = bundle
        return bundle
    }

    override func localizedString(forKey key: String, value: String?, table tableName: String?) -> String {
        guard let bundle = Self.languageBundle() else {
            return super.localizedString(forKey: key, value: value, table: tableName)
        }
        // A sentinel tells «this language has no such key» from «the key is its own value».
        let missing = "\u{0}__missing__\u{0}"
        let found = bundle.localizedString(forKey: key, value: missing, table: tableName)
        if found != missing { return found }
        return super.localizedString(forKey: key, value: value, table: tableName)
    }
}
