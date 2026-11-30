import Foundation
import Supabase

@MainActor
final class NotificationsViewModel: AppObservableObject {
    enum LoadState: Equatable { case idle, loading, loaded, failed }

    @AppPublished var state: LoadState = .idle
    @AppPublished var items: [NotificationDTO] = []
    @AppPublished var unreadCount: Int = 0

    private let service: NotificationsService
    private let supabase: SupabaseClient
    private let userId: String?
    private let log = AppLogger.app
    private var realtimeTask: Task<Void, Never>?
    private var refetchDebounce: Task<Void, Never>?

    init(service: NotificationsService, supabase: SupabaseClient, userId: String?) {
        self.service = service
        self.supabase = supabase
        self.userId = userId
    }

    func load() async {
        // 03/11: a reload of a list already on screen (after mark-read, a realtime push) must not blank it to the spinner.
        if state != .loaded { state = .loading }
        do {
            let response = try await service.fetchNotifications()
            items = response.notifications
            unreadCount = response.unreadCount
            state = .loaded
        } catch {
            state = Task.isCancelled ? .idle : .failed
            log.error("notifications load failed: \(error)")
        }
    }

    /// Rows the person opened in this visit: they stop looking unread at once, before the server answers.
    @AppPublished var openedIds: Set<String> = []

    func isUnread(_ item: NotificationDTO) -> Bool { item.isUnread && !openedIds.contains(item.id) }

    /// Opening a row reads it (as the web does): the dot goes at once, the server is told, the count is reconciled.
    func markOpened(_ item: NotificationDTO) {
        guard isUnread(item) else { return }
        openedIds.insert(item.id)
        unreadCount = max(0, unreadCount - 1)
        Task {
            do { try await service.markRead(id: item.id) } catch { log.error("mark-read failed: \(error)") }
        }
    }

    func markAllRead() {
        let hadUnread = items.contains { $0.isUnread }
        guard hadUnread else { return }
        Task {
            do {
                try await service.markRead()
                await load()
            } catch {
                log.error("mark-all-read failed: \(error)")
            }
        }
    }

    /// Subscribes to Postgres changes on this user's `notifications` rows and debounce-refetches
    /// (ADR-014: the client re-fetches the REST endpoint rather than trusting the realtime payload
    /// as state directly — same pattern as Web's `NotificationProvider`).
    ///
    /// UNVERIFIED — the exact `supabase-swift` v2 Realtime channel/postgresChange API surface has
    /// not been confirmed against a real compile in this environment (no Mac/Xcode here; same
    /// class of risk already flagged for the Auth SDK calls in `SupabaseAuthService`). If the API
    /// differs by version, this method is the one place to fix — `load()` above works standalone
    /// via plain polling/pull-to-refresh regardless of whether this succeeds.
    func startRealtimeIfPossible() {
        guard let userId, realtimeTask == nil else { return }
        realtimeTask = Task { [weak self] in
            guard let self else { return }
            let channel = self.supabase.channel("notifications:\(userId)")
            let changes = channel.postgresChange(AnyAction.self, schema: "public", table: "notifications")
            do {
                try await channel.subscribeWithError()
            } catch {
                self.log.error("notifications realtime subscribe failed: \(error)")
                await self.supabase.removeChannel(channel)
                return
            }
            for await _ in changes {
                guard !Task.isCancelled else { break }
                self.scheduleRefetch()
            }
            // 03/11: see NotificationCenterStore: leaving the screen must leave the channel too.
            await self.supabase.removeChannel(channel)
        }
    }

    func stopRealtime() {
        realtimeTask?.cancel()
        realtimeTask = nil
    }

    private func scheduleRefetch() {
        refetchDebounce?.cancel()
        refetchDebounce = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 300_000_000)
            guard !Task.isCancelled else { return }
            await self?.load()
        }
    }
}
