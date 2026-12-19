import SwiftUI
import UIKit

/// The bottom bar of the mockup (v206): a dark blurred bar (#091022) with a hairline on top, the selected tab in sky blue (#38BDF8) and the
/// others in slate. On a light screen the same roles are white, blue and grey. Applied once at launch, for every tab bar of the app.
enum TabBarStyle {
    static func apply() {
        func color(light: UInt, dark: UInt) -> UIColor {
            UIColor { trait in
                let hex = trait.userInterfaceStyle == .dark ? dark : light
                return UIColor(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                               blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
            }
        }
        let selected = color(light: 0x1D68FE, dark: 0x38BDF8)
        let normal = color(light: 0x6B7280, dark: 0x9AA8C2)

        let item = UITabBarItemAppearance()
        item.normal.iconColor = normal
        item.normal.titleTextAttributes = [.foregroundColor: normal, .font: UIFont.systemFont(ofSize: 10, weight: .medium)]
        item.selected.iconColor = selected
        item.selected.titleTextAttributes = [.foregroundColor: selected, .font: UIFont.systemFont(ofSize: 10, weight: .semibold)]

        let appearance = UITabBarAppearance()
        appearance.configureWithOpaqueBackground()
        appearance.backgroundColor = color(light: 0xFFFFFF, dark: 0x091022)
        appearance.shadowColor = color(light: 0xE3E8EF, dark: 0x1B2A47)
        appearance.stackedLayoutAppearance = item
        appearance.inlineLayoutAppearance = item
        appearance.compactInlineLayoutAppearance = item

        UITabBar.appearance().standardAppearance = appearance
        UITabBar.appearance().scrollEdgeAppearance = appearance
    }
}
