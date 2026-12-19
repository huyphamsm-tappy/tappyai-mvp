import Foundation

/// App Store product identifiers. Must match App Store Connect configuration exactly.
/// Enable `SHOW_PRO_UPGRADE` in /api/config after creating the product in App Store Connect.
enum ProductCatalog {
    /// Monthly Pro subscription — the product the app first shipped with. No longer sold, but a person who still holds it keeps it (Restore, renewals).
    static let proMonthlyId = "com.tappyai.ios.pro.monthly"
    /// Monthly plan identifier from canonical catalog (Momo).
    static let momoMonthlyId = "tappy_momo_1m"
    /// The 7-day Pip pack: a NON-renewing product, one per account for life (the server refuses a second one).
    static let pipId = "tappy_pip_1w"

    /// A plan sold in the app: the same five the web sells (`SALE_PLAN_IDS`), in the order the screen lists them. The name is the brand's own
    /// (the web shows the same names); the length is what the plan buys. The price is never here: it is the App Store's, per storefront.
    struct SalePlan: Equatable, Sendable {
        let productId: String
        let name: String
        /// The catalogue key of the length (`sub.period.7d` / `1m` / `3m`); read through the catalogue each time so a language change applies.
        let periodKey: String
        /// True for the one product that does not renew.
        let isOneTime: Bool

        /// What the length reads as on the screen, in the app's language.
        var periodLabel: String { NSLocalizedString(periodKey, comment: "") }
    }

    static let salePlans: [SalePlan] = [
        // The names are the ones the web shows (planConfig labels): the stored id `pip` is the 7-day «MoMo» trial; «Pip» is the Free plan.
        SalePlan(productId: pipId, name: "MoMo", periodKey: "sub.period.7d", isOneTime: true),
        SalePlan(productId: momoMonthlyId, name: "Coco", periodKey: "sub.period.1m", isOneTime: false),
        // The web's order (28/11): MoMo, Coco 1 month, Tappy 1 month, Coco 3 months, Tappy 3 months.
        SalePlan(productId: "tappy_promax_1m", name: "Tappy", periodKey: "sub.period.1m", isOneTime: false),
        SalePlan(productId: "tappy_coco_3m", name: "Coco", periodKey: "sub.period.3m", isOneTime: false),
        SalePlan(productId: "tappy_promax_3m", name: "Tappy", periodKey: "sub.period.3m", isOneTime: false),
    ]

    /// The product ids the screen asks the App Store for.
    static var saleProductIds: [String] { salePlans.map(\.productId) }

    static func salePlan(for productId: String) -> SalePlan? { salePlans.first { $0.productId == productId } }

    /// The name of a plan by the server's plan id (`GET /api/subscription` → `plan`): the same names and lengths as `salePlans`. Nil for `free`,
    /// `guest`, an unknown id, or the old `pro` (no name the app can state).
    static func planName(forPlanId plan: String?) -> String? {
        let productId: String
        switch plan {
        case "pip": productId = pipId
        case "momo": productId = momoMonthlyId
        case "promax1m": productId = "tappy_promax_1m"
        case "coco": productId = "tappy_coco_3m"
        case "promax3m": productId = "tappy_promax_3m"
        default: return nil
        }
        guard let sale = salePlan(for: productId) else { return nil }
        return "\(sale.name) · \(sale.periodLabel)"
    }

    /// All product IDs recognized by TappyAI In-App Purchases (Restore and transaction updates accept these). `proMonthlyId` stays first and the
    /// two plans that are no longer sold stay in the list so an older purchase is still recognized.
    static let allProductIds: [String] = [
        proMonthlyId,
        momoMonthlyId,
        pipId,
        "tappy_coco_3m",
        "tappy_promax_1m",
        "tappy_promax_3m",
        "tappy_milo_6m",
        "tappy_sunny_12m"
    ]
}
