import SwiftUI
import Combine

/// The two supported UI languages (docs/ios/06). AI reply language is auto-detected per message and
/// is independent of this UI locale — do not couple them.
enum AppLanguage: String, CaseIterable, Identifiable, Sendable {
    case vi, en
    var id: String { rawValue }
    /// Endonyms — each language named in ITSELF, which is what a language picker must show.
    /// Localizing these would render "Vietnamese" to someone who cannot read English, which is
    /// precisely the person the picker exists for.
    var displayName: String { self == .vi ? "Tiếng Việt" : "English" } // l10n:exempt
    var localeIdentifier: String { rawValue }
}

/// Manages the UI language at runtime (switch without restart) and persists it like the web
/// `localStorage['tappy_lang']`. RTL-ready via `layoutDirection` (vi/en are LTR today).
@MainActor
final class LocalizationManager: AppObservableObject {
    @AppPublished private(set) var language: AppLanguage
    @AppPublished private(set) var hasSelectedLanguage: Bool

    private let store: UserDefaultsStore

    init(store: UserDefaultsStore = UserDefaultsStore()) {
        // Every `NSLocalizedString` in the app now answers in the app's own language, not the phone's (see `AppLanguageBundle`).
        AppLanguageBundle.install()
        self.store = store
        let saved = store.string(.language).flatMap(AppLanguage.init(rawValue:))
        self.language = saved ?? Self.systemDefault()
        self.hasSelectedLanguage = store.bool(.hasSeenLanguagePicker)
    }

    func setLanguage(_ language: AppLanguage) {
        self.language = language
        store.set(language.rawValue, .language)
        store.set(true, .hasSeenLanguagePicker)
        hasSelectedLanguage = true
    }

    /// Locale to inject into the SwiftUI environment for runtime switching.
    var locale: Locale { Locale(identifier: language.localeIdentifier) }

    /// LTR for both supported languages; wired now so future RTL locales need no structural change.
    var layoutDirection: LayoutDirection { .leftToRight }

    nonisolated private static func systemDefault() -> AppLanguage {
        let code = Locale.preferredLanguages.first?.prefix(2).lowercased()
        return code == "vi" ? .vi : .en
    }

    /// The persisted UI language, readable without a manager instance.
    ///
    /// Exists for non-`@MainActor` collaborators constructed before the environment is available —
    /// today `VoiceInputManager`, which needs a dictation locale at init. It reads the same stored
    /// value `init` does and falls back the same way, so the two cannot disagree.
    nonisolated static var currentLanguageCode: String {
        let saved = UserDefaultsStore().string(.language).flatMap(AppLanguage.init(rawValue:))
        return (saved ?? systemDefault()).rawValue
    }
}
