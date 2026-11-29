import Foundation

/// When the person behind the session changes, every screen that holds the PREVIOUS account's data in memory must be rebuilt.
///
/// Owner UAT 29/11: sign out of account A, sign in as B, and the Chat tab still showed A's conversation (answers, pictures) until the app was
/// quit and reopened — the tab roots keep their view models alive, and signing out only reset the navigation stacks.
enum AccountSwitch {
    /// `true` when `previous` was a signed-in account and the new identity is a different one (including «nobody», i.e. signed out).
    ///
    /// A GUEST has no user id, so guest → account does NOT reset: the visitor's held message is resent after signing in (`loginCompleted`), and the
    /// conversation they were having is theirs to keep.
    static func resetsScreens(from previous: String?, to new: String?) -> Bool {
        guard let previous else { return false }
        return previous != new
    }
}
