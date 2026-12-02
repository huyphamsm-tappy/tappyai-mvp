import Foundation

/// Remembers, for ten minutes, that the server answered 404 to the Explore video pipeline (contract §8 item 5; Android keeps the same
/// memory). Without it every clip picked while the server has the pipeline off first calls `POST /api/video/uploads` for nothing.
///
/// Only used when the config does not say (`flags.exploreVideoPipeline` absent): an explicit `true` always tries the pipeline,
/// an explicit `false` never does.
final class ExploreVideoCapabilityGate: @unchecked Sendable {
    static let shared = ExploreVideoCapabilityGate()
    static let memory: TimeInterval = 10 * 60

    private let now: () -> Date
    private let lock = NSLock()
    private var offSince: Date?

    init(now: @escaping () -> Date = Date.init) {
        self.now = now
    }

    /// The server said 404: do not ask again for ten minutes.
    func markOff() {
        lock.lock(); defer { lock.unlock() }
        offSince = now()
    }

    func isRememberedOff() -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard let since = offSince else { return false }
        if now().timeIntervalSince(since) < Self.memory { return true }
        offSince = nil
        return false
    }

    /// The pure rule: does this clip go through the pipeline?
    static func usesPipeline(flag: Bool?, hasUploader: Bool, rememberedOff: Bool) -> Bool {
        guard hasUploader, flag != false else { return false }
        if flag == nil, rememberedOff { return false }
        return true
    }
}
