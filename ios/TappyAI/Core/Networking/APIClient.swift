import Foundation

struct APIResponse: Sendable {
    let data: Data
    let statusCode: Int
    let headers: [String: String]
}

/// The single typed gateway to the Next.js backend (docs/ios/04). Endpoint-specific methods are
/// NOT defined here in Phase 0 — feature repositories compose `Endpoint` values and call `send`.
protocol APIClient: Sendable {
    func send(_ endpoint: Endpoint) async throws -> Data
    func send<T: Decodable>(_ endpoint: Endpoint, as type: T.Type) async throws -> T
    func sendWithResponse(_ endpoint: Endpoint) async throws -> APIResponse
    /// A large body (a video) written straight to a temporary file instead of held in memory. The caller removes the file.
    func download(_ endpoint: Endpoint, fileExtension: String) async throws -> URL
}

extension APIClient {
    func sendWithResponse(_ endpoint: Endpoint) async throws -> APIResponse {
        let data = try await send(endpoint)
        return APIResponse(data: data, statusCode: 200, headers: [:])
    }

    /// Fallback for clients without a streaming download (test doubles): the body is written out after it arrived.
    func download(_ endpoint: Endpoint, fileExtension: String) async throws -> URL {
        let data = try await send(endpoint)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("tappyai-download-\(UUID().uuidString).\(fileExtension)")
        try data.write(to: url, options: .atomic)
        return url
    }
}

final class URLSessionAPIClient: APIClient {
    private let builder: RequestBuilder
    private let session: URLSession
    private let auth: AuthInterceptor
    private let retry: RetryPolicy
    private let decoder: JSONDecoder
    private let consent: AIConsentStore
    private let log = AppLogger.network

    init(baseURL: URL,
         auth: AuthInterceptor,
         session: URLSession = .shared,
         retry: RetryPolicy = .default,
         decoder: JSONDecoder = ResponseDecoder.json,
         defaultTimeout: TimeInterval = 30,
         consent: AIConsentStore = .shared) {
        self.consent = consent
        self.builder = RequestBuilder(baseURL: baseURL, defaultTimeout: defaultTimeout)
        self.session = session
        self.auth = auth
        self.retry = retry
        self.decoder = decoder
    }

    func send<T: Decodable>(_ endpoint: Endpoint, as type: T.Type) async throws -> T {
        let data = try await send(endpoint)
        do { return try decoder.decode(T.self, from: data) }
        catch { throw AppError.unexpected(message: "Response decoding failed: \(error.localizedDescription)") }
    }

    func send(_ endpoint: Endpoint) async throws -> Data {
        let (data, _) = try await executeRaw(endpoint)
        return data
    }

    func sendWithResponse(_ endpoint: Endpoint) async throws -> APIResponse {
        let (data, http) = try await executeRaw(endpoint)
        let headers = Dictionary(
            http.allHeaderFields.compactMap { key, value -> (String, String)? in
                guard let k = key as? String, let v = value as? String else { return nil }
                return (k.lowercased(), v)
            },
            uniquingKeysWith: { _, last in last }
        )
        return APIResponse(data: data, statusCode: http.statusCode, headers: headers)
    }

    /// Same sign-in, consent gate, renewal on 401 and error mapping as `send`, but the body goes to disk while it arrives.
    func download(_ endpoint: Endpoint, fileExtension: String) async throws -> URL {
        if consent.blocks(path: endpoint.path) { throw AIConsentStore.blockedError }
        var request = try builder.makeRequest(endpoint)
        if endpoint.requiresAuth { await auth.authorize(&request) }
        return try await executeDownload(request, endpoint: endpoint, fileExtension: fileExtension, didRetryAuth: false)
    }

    private func executeDownload(_ request: URLRequest, endpoint: Endpoint, fileExtension: String,
                                 didRetryAuth: Bool) async throws -> URL {
        try Task.checkCancellation()
        let tempFile: URL, response: URLResponse
        do {
            (tempFile, response) = try await session.download(for: request)
        } catch {
            throw Self.mapTransport(error)
        }
        // URLSession's own file is only guaranteed until this call returns: take it at once.
        let kept = FileManager.default.temporaryDirectory.appendingPathComponent("tappyai-download-\(UUID().uuidString).\(fileExtension)")
        do { try FileManager.default.moveItem(at: tempFile, to: kept) } catch { throw AppError.unexpected(message: "download file lost") }

        guard let http = response as? HTTPURLResponse else {
            try? FileManager.default.removeItem(at: kept)
            throw AppError.network(status: nil, code: nil)
        }
        if (200...299).contains(http.statusCode) { return kept }

        // A refusal is a small JSON body: read it, drop the file, answer like `execute`.
        let body = (try? Data(contentsOf: kept, options: .mappedIfSafe)) ?? Data()
        try? FileManager.default.removeItem(at: kept)
        if http.statusCode == 401, endpoint.requiresAuth, !didRetryAuth,
           let retried = await auth.retryAfterUnauthorized(request) {
            return try await executeDownload(retried, endpoint: endpoint, fileExtension: fileExtension, didRetryAuth: true)
        }
        throw Self.announceAccountRequired(Self.mapHTTP(status: http.statusCode, data: body), endpoint: endpoint)
    }

    private func executeRaw(_ endpoint: Endpoint) async throws -> (Data, HTTPURLResponse) {
        // App Review 5.1.2(i): no AI request leaves the phone before the person has agreed.
        if consent.blocks(path: endpoint.path) { throw AIConsentStore.blockedError }
        var request = try builder.makeRequest(endpoint)
        if endpoint.requiresAuth { await auth.authorize(&request) }
        return try await execute(request, endpoint: endpoint, didRetryAuth: false, attempt: 0)
    }

    private func execute(_ request: URLRequest, endpoint: Endpoint,
                         didRetryAuth: Bool, attempt: Int) async throws -> (Data, HTTPURLResponse) {
        try Task.checkCancellation()
        let data: Data, response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch {
            throw Self.mapTransport(error)
        }
        guard let http = response as? HTTPURLResponse else {
            throw AppError.network(status: nil, code: nil)
        }

        switch http.statusCode {
        case 200...299:
            return (data, http)

        case 401 where endpoint.requiresAuth && !didRetryAuth:
            if let retried = await auth.retryAfterUnauthorized(request) {
                return try await execute(retried, endpoint: endpoint, didRetryAuth: true, attempt: attempt)
            }
            throw Self.announceAccountRequired(Self.mapHTTP(status: 401, data: data), endpoint: endpoint)

        default:
            if retry.shouldRetry(status: http.statusCode, attempt: attempt, method: endpoint.method),
               !Self.isKnownLimit(status: http.statusCode, data: data),
               !UploadUnavailable.matches(status: http.statusCode, data: data) {
                let delay = retry.delay(forAttempt: attempt)
                log.debug("retry \(endpoint.path) status=\(http.statusCode) attempt=\(attempt) in \(delay)s")
                try await Task.sleep(nanoseconds: UInt64(delay * 1_000_000_000))
                return try await execute(request, endpoint: endpoint, didRetryAuth: didRetryAuth, attempt: attempt + 1)
            }
            throw Self.announceAccountRequired(Self.mapHTTP(status: http.statusCode, data: data), endpoint: endpoint)
        }
    }

    /// Reads a guest that touches a route closed to guests: the shell then offers the sign-in screen over whatever is on screen.
    /// A READ is announced only for the screens a person opens on purpose (rates, bookings, price watch, people search, integrations);
    /// any other read may be a background load, which must not pop a sign-in screen. Returns the error unchanged.
    static func announceAccountRequired(_ error: AppError, endpoint: Endpoint) -> AppError {
        guard case .authentication(.accountRequired) = error else { return error }
        let opened = ["/api/rates", "/api/bookings", "/api/price-watch", "/api/users/search", "/api/integrations"]
        if endpoint.method == .get, !opened.contains(where: { endpoint.path.hasPrefix($0) }) { return error }
        NotificationCenter.default.post(name: .accountRequired, object: nil)
        return error
    }

    // MARK: - Error mapping

    static func mapTransport(_ error: Error) -> AppError {
        if error is CancellationError { return .cancellation }
        let ns = error as NSError
        if ns.domain == NSURLErrorDomain {
            switch ns.code {
            case NSURLErrorCancelled: return .cancellation
            case NSURLErrorNotConnectedToInternet, NSURLErrorNetworkConnectionLost,
                 NSURLErrorDataNotAllowed, NSURLErrorTimedOut:
                return .offline
            default: return .network(status: nil, code: nil)
            }
        }
        return .network(status: nil, code: nil)
    }

    /// `mapTransport` for the chat STREAM: a stream that stayed silent past its limit is a timeout, not a missing
    /// connection (the person was told "no internet" while the network was fine). Everything else is unchanged.
    static func mapStreamTransport(_ error: Error) -> AppError {
        let ns = error as NSError
        if ns.domain == NSURLErrorDomain, ns.code == NSURLErrorTimedOut {
            return .streaming(reason: "timeout")
        }
        return mapTransport(error)
    }

    static func mapHTTP(status: Int, data: Data) -> AppError {
        // The 502 session body keeps its message in `error` and the machine code in `code`; carry the code through.
        let code = UploadUnavailable.matches(status: status, data: data) ? UploadUnavailable.code : errorCode(from: data)
        switch (status, code) {
        case (_, "anon_limit_reached"): return .authentication(reason: .anonLimitReached)
        case (_, "free_limit_reached"): return .authentication(reason: .freeLimitReached)
        // A paid plan that spent its daily questions, and an account without a current AI-sharing
        // agreement: each has its own server sentence and its own remedy (Phase K, web parity).
        case (429, "plan_limit_reached"): return .authentication(reason: .planLimitReached(message: serverMessage(from: data)))
        case (429, "deep_research_limit_reached"): return .authentication(reason: .deepResearchLimitReached(message: serverMessage(from: data)))
        case (429, "pro_daily_limit_reached"): return .authentication(reason: .proDailyLimitReached(message: serverMessage(from: data)))
        case (403, "ai_consent_required"): return .authentication(reason: .aiConsentRequired(message: serverMessage(from: data)))
        // Explore video: the clip-conditions gate keeps its code (a sheet follows, not a sign-in or an AI-consent message).
        case (403, "video_consent_required"): return .network(status: 403, code: "video_consent_required")
        // Web 28/11: «everything but chatting with Tappy needs an account». `login_required` = no session, `account_required` = a guest session.
        case (401, "login_required"), (403, "account_required"):
            return .authentication(reason: .accountRequired(message: serverMessage(from: data)))
        // Web 03/12: the moderation gate's refusals (422 / 429 / 503) keep the server's sentence, as a 400 does (`ServerSentence`).
        case (_, let moderation?) where ServerSentence.moderationCodes.contains(moderation):
            return .validation(message: serverMessage(from: data) ?? moderation)
        case (400, _): return .validation(message: errorMessage(from: data) ?? "Invalid request")
        case (401, _): return .authentication(reason: .unauthenticated)
        case (403, let code?) where AgeGateCode(rawValue: code) != nil:
            let message = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["message"] as? String
            return .authentication(reason: .ageGate(code: code, message: message))
        case (403, _): return .authentication(reason: .forbidden)
        default: return .network(status: status, code: code)
        }
    }

    /// `mapHTTP` for the chat stream: the same, except that the burst limit (`429 rate_limit`) is read with the server's own
    /// sentence. Other endpoints keep seeing it as `.network(429, "rate_limit")` (Scam Shield reads that), so the shared
    /// mapping is not changed.
    static func mapChatHTTP(status: Int, data: Data) -> AppError {
        if status == 429, errorCode(from: data) == "rate_limit" {
            return .authentication(reason: .rateLimited(message: serverMessage(from: data)))
        }
        return mapHTTP(status: status, data: data)
    }

    /// A refusal that repeating cannot change (a spent allowance or a burst limit): never retried by the client.
    static func isKnownLimit(status: Int, data: Data) -> Bool {
        let code = errorCode(from: data)
        return code == "free_limit_reached" || code == "anon_limit_reached" || code == "plan_limit_reached"
            || code == "deep_research_limit_reached" || code == "pro_daily_limit_reached" || code == "rate_limit"
    }

    /// The server's own `message` sentence (already in the request locale), or nil. Unlike
    /// `errorMessage`, never falls back to the machine code in `error`.
    private static func serverMessage(from data: Data) -> String? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let message = (obj["message"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
              !message.isEmpty else { return nil }
        return message
    }

    private static func errorCode(from data: Data) -> String? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return (obj["error"] as? String) ?? (obj["code"] as? String)
    }
    private static func errorMessage(from data: Data) -> String? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return (obj["message"] as? String) ?? (obj["error"] as? String)
    }
}
