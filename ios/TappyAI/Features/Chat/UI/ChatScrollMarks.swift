import SwiftUI

/// Where the chat list's first row sits (its top edge, in the scroll view's space). Nil when that row is not built (a lazy list far from it).
struct ChatTopMarkKey: PreferenceKey {
    static var defaultValue: CGFloat? { nil }
    static func reduce(value: inout CGFloat?, nextValue: () -> CGFloat?) { value = nextValue() ?? value }
}

/// Where the chat list's last row sits (its bottom edge, in the scroll view's space). Nil when that row is not built.
struct ChatBottomMarkKey: PreferenceKey {
    static var defaultValue: CGFloat? { nil }
    static func reduce(value: inout CGFloat?, nextValue: () -> CGFloat?) { value = nextValue() ?? value }
}
