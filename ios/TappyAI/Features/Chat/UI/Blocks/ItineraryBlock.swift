import SwiftUI
import UniformTypeIdentifiers

/// ItineraryBlock (mockup v206 itinerary): the hero («HÀNH TRÌNH» with the title, the pills and the themes), the tabs (Tất cả · Ngày n · Dự toán),
/// the numbered timeline, the budget table, the places the plan suggests, the tips sheet and the PDF.
///
/// It draws a `[TAPPY_PLAN]` and nothing else: a part the plan does not have is not drawn. No sum is made here, no tip is written here, a stop
/// with no picture has none. The same block serves a trip, an evening out, a food or a shopping plan (`PlanArea`).
struct ItineraryBlock: View {
    let plan: TappyPlan
    /// Pictures the server found for stops without a photo, by `SubjectImages.key(stop name)`.
    var stopImages: [String: URL] = [:]
    var placeEntries: [AnswerBlockAssembly.PlaceEntry] = []
    var placesTitle: String? = nil
    var mapsSearchURL: String? = nil
    var placesShown: Int? = nil

    private enum Tab: Hashable { case all, day(Int), budget }

    @State private var tab: Tab = .all
    @State private var stopDetail: PlanCardModel.Stop?
    @State private var showTips = false
    @State private var pdfDocument = ReportFileDocument()
    @State private var pdfExporting = false
    @State private var pdfPreparing = false
    @State private var pdfNotice: ReportSaveNotice? = nil

    private var card: PlanCardModel { PlanCardModel.of(plan) }
    private var overview: TripOverviewModel.Overview { TripOverviewModel.of(plan, card: card) }
    private var tips: [(place: String?, text: String)] { PlanCardContent.tips(plan) }
    private var costs: [TappyPlan.CostLine] { plan.costBreakdown ?? [] }
    private var stopCount: Int { card.days.reduce(0) { $0 + $1.stops.count } }
    private var hasBudgetTab: Bool { !costs.isEmpty }

    var body: some View {
        let model = card
        VStack(alignment: .leading, spacing: Spacing.sm) {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                hero(model)
                if model.days.count > 1 || hasBudgetTab { tabs(model) }
                content(model)
            }
            .padding(Spacing.sm)
            .blockCard()
            .accessibilityIdentifier("itinerary-block")

            if !placeEntries.isEmpty {
                if let placesTitle {
                    Text("\(placesTitle) (\(placeEntries.count))").font(.headline).foregroundStyle(BlockTheme.text).padding(.top, Spacing.xxs)
                }
                PlaceBlockList(entries: placeEntries, mapsSearchURL: mapsSearchURL, shown: placesShown)
            }
            staysSection
            dishesSection
            footer
        }
        .sheet(item: $stopDetail) { stop in
            ItineraryStopSheet(stop: stop, photo: photo(for: stop)).presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showTips) { TipsSheet(tips: tips) }
        .fileExporter(isPresented: $pdfExporting, document: pdfDocument, contentType: .pdf, defaultFilename: PlanPdf.fileName(for: plan)) { result in
            pdfNotice = ResearchReportFile.notice(for: result)
        }
        .task(id: pdfNotice) {
            guard pdfNotice != nil else { return }
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            if !Task.isCancelled { pdfNotice = nil }
        }
    }

    // MARK: Hero

    private func hero(_ model: PlanCardModel) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(BlockTheme.isEnglish ? "ITINERARY" : "HÀNH TRÌNH").font(.system(size: 11, weight: .heavy)).tracking(0.8).foregroundStyle(BlockTheme.sky)
            if !model.title.isEmpty {
                Text(verbatim: model.title).font(.system(size: 20, weight: .bold)).foregroundStyle(BlockTheme.text)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let tagline = model.tagline {
                Text(verbatim: tagline).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
            }
            let pills = heroPills(model)
            if !pills.isEmpty {
                ChatFlowLayout(spacing: 6) { ForEach(pills, id: \.self) { pill($0) } }
            }
            if !model.highlights.isEmpty {
                ChatFlowLayout(spacing: 6) {
                    ForEach(model.highlights) { h in
                        Text(verbatim: h.label).font(.caption.weight(.semibold)).foregroundStyle(BlockTheme.text)
                            .padding(.horizontal, 10).padding(.vertical, 5)
                            .background(BlockTheme.sky.opacity(0.14), in: Capsule())
                    }
                }
            }
            if !overview.assumptions.isEmpty { assumptions }
            if let paragraph = overview.paragraph {
                Text(verbatim: paragraph).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// Days · stops · budget · people: only the ones the plan has. The budget is the server's figure, short enough for a pill.
    private func heroPills(_ model: PlanCardModel) -> [String] {
        var out: [String] = []
        let duration = model.duration ?? TripOverviewModel.derivedDuration(days: model.days.count, area: model.area)
        if let duration { out.append(duration) }
        if stopCount > 0 {
            out.append(String(format: BlockTheme.isEnglish ? "%d stops" : "%d điểm dừng", stopCount))
        }
        for chip in overview.chips where chip.kind != .duration { out.append(chip.value) }
        return out
    }

    private func pill(_ text: String) -> some View {
        Text(verbatim: text).font(.caption.weight(.semibold)).foregroundStyle(BlockTheme.text)
            .padding(.horizontal, 10).padding(.vertical, 5)
            .background(BlockTheme.inner, in: Capsule())
            .overlay(Capsule().stroke(BlockTheme.line, lineWidth: 1))
    }

    private var assumptions: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(BlockTheme.isEnglish ? "I assumed:" : "Mình giả định:").font(.caption.weight(.bold)).foregroundStyle(BlockTheme.gold)
            ForEach(Array(overview.assumptions.enumerated()), id: \.offset) { _, a in
                Text(verbatim: "• " + a).font(.caption).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(Spacing.xs).frame(maxWidth: .infinity, alignment: .leading).blockInner(radius: 12)
    }

    // MARK: Tabs

    private func tabs(_ model: PlanCardModel) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                if model.days.count > 1 { tabButton(BlockTheme.isEnglish ? "All" : "Tất cả", .all) }
                ForEach(model.days) { day in
                    tabButton(day.label.isEmpty ? String(format: NSLocalizedString("chat.plan.dayFallback", comment: ""), day.number) : dayTabLabel(day),
                              .day(day.index))
                }
                if hasBudgetTab { tabButton(BlockTheme.isEnglish ? "Budget" : "Dự toán", .budget) }
            }
        }
    }

    /// «Ngày 1» from «Ngày 1 — Vào phố»: the tab carries the number, the day's header carries the title.
    private func dayTabLabel(_ day: PlanCardModel.Day) -> String {
        let head = day.label.components(separatedBy: CharacterSet(charactersIn: "—–-:")).first?.trimmingCharacters(in: .whitespaces) ?? day.label
        return head.isEmpty ? day.label : head
    }

    private func tabButton(_ title: String, _ value: Tab) -> some View {
        let selected = effectiveTab == value
        return Button { tab = value } label: {
            Text(verbatim: title).font(.footnote.weight(.semibold))
                .foregroundStyle(selected ? BlockTheme.onGold : BlockTheme.text)
                .padding(.horizontal, 14).padding(.vertical, 7)
                .background(selected ? BlockTheme.gold : BlockTheme.inner, in: Capsule())
                .overlay(Capsule().stroke(selected ? Color.clear : BlockTheme.line, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    /// The chosen tab, kept inside what the plan has (a new answer can shrink it); the first tab when the chosen one is gone.
    private var effectiveTab: Tab {
        let model = card
        switch tab {
        case .all: return model.days.count > 1 ? .all : (model.days.isEmpty && hasBudgetTab ? .budget : .day(0))
        case .day(let i): return model.days.contains { $0.index == i } ? tab : (model.days.count > 1 ? .all : .day(0))
        case .budget: return hasBudgetTab ? .budget : (model.days.count > 1 ? .all : .day(0))
        }
    }

    // MARK: Timeline

    @ViewBuilder private func content(_ model: PlanCardModel) -> some View {
        switch effectiveTab {
        case .budget:
            budget
        case .all:
            VStack(alignment: .leading, spacing: Spacing.sm) {
                ForEach(model.days) { day in dayView(day, model: model) }
            }
        case .day(let i):
            if let day = model.days.first(where: { $0.index == i }) { dayView(day, model: model) }
        }
    }

    private func dayView(_ day: PlanCardModel.Day, model: PlanCardModel) -> some View {
        // Stops are numbered through the whole plan, so «Tất cả» and one day agree on the number of a stop.
        let before = model.days.prefix(while: { $0.index != day.index }).reduce(0) { $0 + $1.stops.count }
        return VStack(alignment: .leading, spacing: Spacing.xs) {
            Text(verbatim: dayHeader(day).uppercased()).font(.system(size: 12, weight: .heavy)).tracking(0.4).foregroundStyle(BlockTheme.gold)
                .fixedSize(horizontal: false, vertical: true)
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(day.stops.enumerated()), id: \.element.id) { i, stop in
                    stopRow(stop, number: before + i + 1, last: i == day.stops.count - 1)
                }
            }
        }
    }

    private func dayHeader(_ day: PlanCardModel.Day) -> String {
        let label = day.label.isEmpty ? String(format: NSLocalizedString("chat.plan.dayFallback", comment: ""), day.number) : day.label
        guard let title = day.title, !title.isEmpty, !label.localizedCaseInsensitiveContains(title) else { return label }
        return label + " — " + title
    }

    private func photo(for stop: PlanCardModel.Stop) -> URL? {
        stop.photoUrl ?? stopImages[SubjectImages.key(stop.name)]
    }

    private func stopRow(_ stop: PlanCardModel.Stop, number: Int, last: Bool) -> some View {
        let picture = photo(for: stop)
        return HStack(alignment: .top, spacing: Spacing.xs) {
            VStack(spacing: 0) {
                Text("\(number)").font(.system(size: 12, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 26, height: 26).background(BlockTheme.blue, in: Circle())
                if !last { Rectangle().fill(BlockTheme.line).frame(width: 2).frame(maxHeight: .infinity) }
            }
            .frame(width: 26)
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        if !stop.time.isEmpty {
                            Text(verbatim: stop.time).font(.caption.weight(.bold)).foregroundStyle(BlockTheme.sky)
                        }
                        Text(verbatim: stop.emoji + " " + stop.name).font(.subheadline.weight(.bold)).foregroundStyle(BlockTheme.text)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 4)
                    if let price = stop.price {
                        Text(verbatim: price).font(.caption.weight(.bold)).foregroundStyle(BlockTheme.gold).multilineTextAlignment(.trailing)
                    }
                }
                if let picture { StopPicture(url: picture) }
                if let d = stop.description {
                    Text(verbatim: d).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
                }
                if let address = stop.address {
                    Text(verbatim: address).font(.caption).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
                }
                stopButtons(stop)
            }
            .padding(.bottom, last ? 0 : Spacing.sm)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private func stopButtons(_ stop: PlanCardModel.Stop) -> some View {
        ChatFlowLayout(spacing: 6) {
            if let url = stop.mapsLink { smallButton(BlockTheme.isEnglish ? "Map" : "Bản đồ", "map") { UIApplication.shared.open(url) } }
            if let url = stop.bookingLink { smallButton(BlockTheme.isEnglish ? "Book" : "Đặt chỗ", "calendar", gold: true) { UIApplication.shared.open(url) } }
            smallButton(BlockTheme.isEnglish ? "Details" : "Xem hồ sơ", "info.circle") { stopDetail = stop }
        }
    }

    private func smallButton(_ title: String, _ symbol: String, gold: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 4) {
                Image(systemName: symbol).font(.system(size: 11, weight: .semibold))
                Text(verbatim: title).font(.caption.weight(.semibold)).lineLimit(1)
            }
            .foregroundStyle(gold ? BlockTheme.onGold : BlockTheme.text)
            .padding(.horizontal, 10).padding(.vertical, 6)
            .background(gold ? BlockTheme.gold : BlockTheme.inner, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(gold ? Color.clear : BlockTheme.line, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    // MARK: Budget

    /// The server's cost lines in its order, and its own total; nothing is added up here.
    private var budget: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text(BlockTheme.isEnglish ? "ITEM" : "HẠNG MỤC").font(.system(size: 11, weight: .heavy)).foregroundStyle(BlockTheme.muted)
                Spacer()
                Text(BlockTheme.isEnglish ? "COST" : "CHI PHÍ").font(.system(size: 11, weight: .heavy)).foregroundStyle(BlockTheme.muted)
            }
            .padding(.bottom, 6)
            ForEach(Array(costs.enumerated()), id: \.offset) { _, line in
                Divider().overlay(BlockTheme.line)
                HStack(alignment: .top, spacing: 8) {
                    Text(verbatim: line.key).font(.footnote).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 8)
                    Text(verbatim: line.value).font(.footnote.weight(.semibold)).foregroundStyle(BlockTheme.gold).multilineTextAlignment(.trailing)
                }
                .padding(.vertical, 8)
            }
            if let total = PlanCardModel.costTotal(plan) {
                Divider().overlay(BlockTheme.line)
                HStack {
                    Text(BlockTheme.isEnglish ? "Estimated total" : "Tổng ước tính").font(.footnote.weight(.bold)).foregroundStyle(BlockTheme.text)
                    Spacer(minLength: 8)
                    Text(verbatim: total).font(.footnote.weight(.bold)).foregroundStyle(BlockTheme.gold).multilineTextAlignment(.trailing)
                }
                .padding(.top, 8)
            }
        }
        .padding(Spacing.sm).frame(maxWidth: .infinity, alignment: .leading).blockInner()
    }

    // MARK: Stays, dishes

    @ViewBuilder private var staysSection: some View {
        if let stays = plan.stays, !stays.isEmpty {
            listCard(title: BlockTheme.isEnglish ? "SUGGESTED STAYS" : "CHỖ Ở GỢI Ý") {
                ForEach(Array(stays.enumerated()), id: \.offset) { _, stay in
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(verbatim: stay.name).font(.subheadline.weight(.bold)).foregroundStyle(BlockTheme.text)
                                .fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 6)
                            if let price = stay.price { Text(verbatim: price).font(.caption.weight(.bold)).foregroundStyle(BlockTheme.gold) }
                        }
                        if let why = stay.why { Text(verbatim: why).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true) }
                        if let address = stay.address { Text(verbatim: address).font(.caption).foregroundStyle(BlockTheme.muted) }
                        if let url = PlanCardContent.link(stay.bookingLink) {
                            smallButton(NSLocalizedString("chat.plan.bookStay", comment: ""), "arrow.up.right.square", gold: true) { UIApplication.shared.open(url) }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder private var dishesSection: some View {
        if let dishes = plan.dishes, !dishes.isEmpty {
            listCard(title: BlockTheme.isEnglish ? "DISHES TO TRY" : "MÓN NÊN THỬ") {
                ForEach(Array(dishes.enumerated()), id: \.offset) { _, d in
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(verbatim: d.dish).font(.subheadline.weight(.bold)).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 6)
                            if let price = d.price { Text(verbatim: price).font(.caption.weight(.bold)).foregroundStyle(BlockTheme.gold) }
                        }
                        if let line = TripDishLine.text(venue: d.venue, note: d.note) {
                            Text(verbatim: line).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
                        }
                        if let address = d.address { Text(verbatim: address).font(.caption).foregroundStyle(BlockTheme.muted) }
                    }
                }
            }
        }
    }

    private func listCard<C: View>(title: String, @ViewBuilder _ rows: () -> C) -> some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(verbatim: title).font(.system(size: 11, weight: .heavy)).tracking(0.8).foregroundStyle(BlockTheme.sky)
            rows()
        }
        .padding(Spacing.sm).blockCard()
    }

    // MARK: Footer: tips and PDF

    private var footer: some View {
        VStack(alignment: .leading, spacing: 6) {
            if !tips.isEmpty {
                Button { showTips = true } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "lightbulb.fill").foregroundStyle(BlockTheme.gold)
                        Text(String(format: BlockTheme.isEnglish ? "See all tips (%d)" : "Xem tất cả mẹo (%d)", tips.count))
                            .font(.footnote.weight(.semibold)).foregroundStyle(BlockTheme.text)
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(BlockTheme.muted)
                    }
                    .padding(Spacing.sm).blockCard(radius: BlockTheme.buttonRadius)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("itinerary-tips")
            }
            Button { startPdfExport() } label: {
                HStack(spacing: 6) {
                    if pdfPreparing { ProgressView().controlSize(.small) } else { Image(systemName: "arrow.down.doc") }
                    Text(NSLocalizedString("chat.plan.pdf", comment: "")).font(.footnote.weight(.semibold))
                }
                .foregroundStyle(BlockTheme.text).frame(maxWidth: .infinity).padding(.vertical, 11)
                .background(BlockTheme.inner, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .disabled(pdfPreparing)
            .accessibilityIdentifier("plan-pdf")
            if let pdfNotice {
                Text(LocalizedStringKey(pdfNotice.key)).font(.footnote)
                    .foregroundStyle(pdfNotice == .failed ? Color.red : BlockTheme.muted)
            }
        }
    }

    private func startPdfExport() {
        guard !pdfPreparing else { return }
        pdfPreparing = true
        let plan = self.plan
        let labels = PlanPdf.labels(for: plan)
        let pictures = stopImages
        Task { @MainActor in
            let data = await Task.detached(priority: .userInitiated) { await PlanPdf.dataWithPictures(for: plan, labels: labels, stopImages: pictures) }.value
            pdfDocument = ReportFileDocument(data: data)
            pdfPreparing = false
            pdfExporting = true
        }
    }
}

/// A stop's own picture, under its name; if it cannot load nothing is left in its place.
private struct StopPicture: View {
    let url: URL

    var body: some View {
        AsyncImage(url: url) { phase in
            switch phase {
            case .success(let image):
                image.resizable().aspectRatio(contentMode: .fill).frame(maxWidth: .infinity).frame(height: 120).clipped()
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            case .failure:
                EmptyView()
            default:
                RoundedRectangle(cornerRadius: 12, style: .continuous).fill(BlockTheme.inner).frame(height: 120)
            }
        }
        .accessibilityHidden(true)
    }
}

/// The universal bottom sheet for one stop: its picture, time, words, address, price and the two links the plan wrote.
struct ItineraryStopSheet: View {
    let stop: PlanCardModel.Stop
    let photo: URL?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                HStack {
                    Spacer()
                    Button { dismiss() } label: { Image(systemName: "xmark.circle.fill").font(.title3).foregroundStyle(BlockTheme.muted) }
                        .buttonStyle(.plain)
                }
                if let photo { StopPicture(url: photo) }
                if !stop.time.isEmpty { Text(verbatim: stop.time).font(.subheadline.weight(.bold)).foregroundStyle(BlockTheme.sky) }
                Text(verbatim: stop.emoji + " " + stop.name).font(.title3.weight(.bold)).foregroundStyle(BlockTheme.text)
                    .fixedSize(horizontal: false, vertical: true)
                if let d = stop.description { Text(verbatim: d).font(.callout).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true) }
                if let address = stop.address { Label { Text(verbatim: address) } icon: { Image(systemName: "mappin.and.ellipse") }.font(.footnote).foregroundStyle(BlockTheme.muted) }
                if let price = stop.price { Text(verbatim: price).font(.subheadline.weight(.bold)).foregroundStyle(BlockTheme.gold) }
                HStack(spacing: Spacing.xs) {
                    if let url = stop.mapsLink { sheetButton(BlockTheme.isEnglish ? "Map" : "Bản đồ", "map", gold: false, url) }
                    if let url = stop.bookingLink { sheetButton(BlockTheme.isEnglish ? "Book" : "Đặt chỗ", "calendar", gold: true, url) }
                }
            }
            .padding(Spacing.md).frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(BlockTheme.card.ignoresSafeArea())
    }

    private func sheetButton(_ title: String, _ symbol: String, gold: Bool, _ url: URL) -> some View {
        Button { UIApplication.shared.open(url) } label: {
            HStack(spacing: 6) { Image(systemName: symbol); Text(verbatim: title).font(.footnote.weight(.bold)) }
                .foregroundStyle(gold ? BlockTheme.onGold : BlockTheme.text).frame(maxWidth: .infinity).padding(.vertical, 11)
                .background(gold ? BlockTheme.gold : BlockTheme.inner, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

/// «Xem tất cả mẹo»: the plan's own tips as written; a tip the plan tied to a place names it, a general one says so.
private struct TipsSheet: View {
    let tips: [(place: String?, text: String)]
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                HStack {
                    Text(NSLocalizedString("chat.plan.localTips", comment: "")).font(.title3.weight(.bold)).foregroundStyle(BlockTheme.text)
                    Spacer()
                    Button { dismiss() } label: { Image(systemName: "xmark.circle.fill").font(.title3).foregroundStyle(BlockTheme.muted) }
                        .buttonStyle(.plain)
                }
                ForEach(Array(tips.enumerated()), id: \.offset) { i, tip in
                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: String(format: "%02d", i + 1) + (tip.place.map { " • " + $0.uppercased() } ?? ""))
                            .font(.system(size: 11, weight: .heavy)).foregroundStyle(BlockTheme.sky)
                        Text(verbatim: tip.text).font(.footnote).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(Spacing.sm).frame(maxWidth: .infinity, alignment: .leading).blockInner()
                }
            }
            .padding(Spacing.md)
        }
        .background(BlockTheme.card.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }
}
