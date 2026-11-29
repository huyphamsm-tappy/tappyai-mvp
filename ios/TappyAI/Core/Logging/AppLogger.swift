import Foundation
import os

/// Thin wrapper over `os.Logger`. Verbose/debug output is compiled/gated out of Release.
/// Categories keep the console navigable; performance signposts are available for profiling.
enum LogCategory: String {
    case app, network, auth, session, navigation, storage, ui, performance, chat, reviews, music
}

struct AppLogger {
    private let logger: Logger
    let category: LogCategory

    init(_ category: LogCategory) {
        self.category = category
        self.logger = Logger(subsystem: Bundle.main.bundleIdentifier ?? "com.tappyai.ios",
                             category: category.rawValue)
    }

    /// Debug/verbose — only emitted in DEBUG builds.
    func debug(_ message: @autoclosure () -> String) {
        #if DEBUG
        let text = message()  // os.Logger interpolation is an escaping autoclosure
        logger.debug("\(text, privacy: .public)")
        #endif
    }

    func info(_ message: @autoclosure () -> String) {
        #if DEBUG
        let text = message()  // os.Logger interpolation is an escaping autoclosure
        logger.info("\(text, privacy: .public)")
        #endif
    }

    /// Diagnostic outcomes (e.g. a store request result). Recorded in Release/TestFlight, not
    /// DEBUG-gated. Only non-sensitive values (IDs, counts, durations) may be passed here.
    func notice(_ message: @autoclosure () -> String) {
        let text = message()  // os.Logger interpolation is an escaping autoclosure
        logger.notice("\(text, privacy: .public)")
    }

    /// Errors are always recorded (Release included), but keep sensitive data private.
    /// Security audit 04/11 (I-02): the text is `.private`. Callers interpolate `\(error)`, which can carry a URL, a server message or
    /// a piece of the person's own text; `.public` put all of it in sysdiagnose / Console. A Release log line now reads `<private>` unless
    /// a debugger is attached; pass `error.diagnosticTag` when a readable, safe code is wanted in Release.
    func error(_ message: @autoclosure () -> String) {
        let text = message()  // os.Logger interpolation is an escaping autoclosure
        logger.error("\(text, privacy: .private)")
    }

    /// Lightweight performance marker. Use around expensive foundation operations only.
    func measure<T>(_ label: StaticString, _ work: () throws -> T) rethrows -> T {
        #if DEBUG
        let start = DispatchTime.now()
        defer {
            let ms = Double(DispatchTime.now().uptimeNanoseconds - start.uptimeNanoseconds) / 1_000_000
            logger.log("[perf] \(String(describing: label), privacy: .public): \(ms, format: .fixed(precision: 2))ms")
        }
        #endif
        return try work()
    }
}

extension AppLogger {
    static let app = AppLogger(.app)
    static let network = AppLogger(.network)
    static let auth = AppLogger(.auth)
    static let session = AppLogger(.session)
    static let navigation = AppLogger(.navigation)
    static let storage = AppLogger(.storage)
    static let ui = AppLogger(.ui)
    static let performance = AppLogger(.performance)
    static let chat = AppLogger(.chat)
    static let reviews = AppLogger(.reviews)
    static let music = AppLogger(.music)
}

extension Error {
    /// Log-safe tag: an allowlisted type plus its code. Never `localizedDescription` or the
    /// associated values of an error, which can carry URLs, server messages or user text.
    var diagnosticTag: String {
        switch self {
        case let appError as AppError:
            switch appError {
            case .network(let status, let code):
                // The server's machine code (`image_too_large`, `invalid_content`…) is a short identifier, never user text: it is kept only
                // when it looks like one, so a refused request can be told from a dropped connection in the diagnostics.
                let safeCode = code.flatMap { c in
                    (1...40).contains(c.count) && c.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "_" || $0 == "-") } ? c : nil
                }
                switch (status, safeCode) {
                case let (status?, code?): return "AppError.network(status=\(status) code=\(code))"
                case let (status?, nil): return "AppError.network(status=\(status))"
                case let (nil, code?): return "AppError.network(code=\(code))"
                case (nil, nil): return "AppError.network"
                }
            case .authentication: return "AppError.authentication"
            case .streaming: return "AppError.streaming"
            case .validation: return "AppError.validation"
            case .cancellation: return "AppError.cancellation"
            case .offline: return "AppError.offline"
            case .unexpected: return "AppError.unexpected"
            }
        case is CancellationError:
            return "CancellationError"
        default:
            let ns = self as NSError
            // Only domains that carry diagnostic codes are named; anything else is reduced to its code.
            if ns.domain == URLError.errorDomain || ns.domain == "SKErrorDomain" {
                return "\(ns.domain)#\(ns.code)"
            }
            return "NSError#\(ns.code)"
        }
    }
}
