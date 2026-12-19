import Foundation

/// The server's own sentence for a refusal, when it sent one a person can read (web 02–03/12: `invalid_media`, and the moderation gate
/// `content_blocked` 422 / `moderation_locked` 429 / `moderation_unavailable` 503 on comments, groups, profile, uploads, posts).
/// `APIClient.mapHTTP` carries these as `.validation(message:)`; nil means «no sentence», and the screen keeps its own generic line.
enum ServerSentence {

    /// The codes of the moderation gate (`src/lib/safety/autoModeration/http.ts`).
    static let moderationCodes: Set<String> = ["content_blocked", "moderation_locked", "moderation_unavailable"]

    static func of(_ error: Error) -> String? {
        guard let app = error as? AppError, case .validation(let message) = app else { return nil }
        let text = message.trimmingCharacters(in: .whitespacesAndNewlines)
        // Without a `message`, `mapHTTP` falls back to the machine code in `error` («invalid_media»): a code is not a sentence either.
        let isCode = text.range(of: #"^[a-z0-9_]+$"#, options: .regularExpression) != nil
        return text.isEmpty || text == "Invalid request" || isCode ? nil : text
    }

    /// `of(error)`, else the screen's own line.
    static func of(_ error: Error, else fallback: String) -> String { of(error) ?? fallback }
}
