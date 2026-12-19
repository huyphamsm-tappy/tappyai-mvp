import SwiftUI

/// Draws the blocks the model declared with the answer (web `PresentationBlocks.tsx`, layout slice 3, 14/11/2026): a comparison table, one card per
/// named subject, tap-to-send questions and a booking handoff. VIEW ONLY: the words are the model's plain text, a booking is a link the server's
/// partner layer produced for the tool result it points at, and this view never builds an address.
struct PresentationBlocksView: View {
    let frame: PresentationFrame
    /// Sends a tapped option as the person's next message.
    var onSend: (String) -> Void = { _ in }
    /// An older answer: its options send nothing.
    var disabled = false
    /// Pictures the server found for the subjects, by `SubjectImages.key(name)` (a card without one has no picture).
    var subjectImages: [String: URL] = [:]
    /// Pictures the server found for a declared gallery, by `SubjectImages.key(caption)`.
    var galleryImages: [String: URL] = [:]

    @State private var sent: String?

    private var locked: Bool { disabled || sent != nil }

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            ForEach(frame.blocks) { block in
                switch block {
                case .compare(_, let title, let columns, let rows, let pick):
                    CompareTableView(title: title, columns: columns, rows: rows, pick: pick)
                case .profiles(_, let title, let items):
                    ProfileCardsView(title: title, items: items, images: subjectImages)
                case .gallery(_, let title, let items):
                    GalleryBlockView(title: title, items: items, images: galleryImages)
                case .ask(_, let questions):
                    askView(questions)
                case .booking(let id, let kind, let title, let detail, _, _):
                    if let link = frame.links[id] { BookingCardView(kind: kind, title: title, detail: detail, link: link) }
                }
            }
        }
        .accessibilityIdentifier("chat-presentation")
    }

    private func askView(_ questions: [PresentationBlock.AskQuestion]) -> some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            ForEach(Array(questions.enumerated()), id: \.offset) { _, q in
                VStack(alignment: .leading, spacing: 6) {
                    Text(q.text).font(TappyFont.callout.weight(.medium)).foregroundStyle(TappyColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    ChatFlowLayout(spacing: Spacing.xs) {
                        ForEach(q.options, id: \.self) { option in
                            Button {
                                guard !locked else { return }
                                sent = option
                                onSend(option)
                            } label: {
                                Text(option)
                                    .font(TappyFont.caption.weight(.medium))
                                    .foregroundStyle(TappyColor.textPrimary)
                                    .padding(.horizontal, Spacing.sm).padding(.vertical, 6)
                                    .background(sent == option ? TappyColor.primary.opacity(0.2) : TappyColor.surface, in: Capsule())
                                    .overlay(Capsule().stroke(TappyColor.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                            .disabled(locked)
                            .opacity(locked && sent != option ? 0.6 : 1)
                            .minimumTapTarget()
                            .accessibilityIdentifier("present-ask-option")
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Comparison table

private struct CompareTableView: View {
    let title: String?
    let columns: [String]
    let rows: [PresentationBlock.CompareRow]
    let pick: Int?

    private let labelWidth: CGFloat = 96
    private let cellWidth: CGFloat = 138

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let title, !title.isEmpty { SectionEyebrow(text: title) }
            if columns.count <= 3 { fitted } else { scrolling }
        }
        .accessibilityIdentifier("present-compare")
    }

    /// Up to three options: the table fits the column (the same card as a fitted markdown table), nothing is cut off or scrolled sideways.
    private var fitted: some View {
        Grid(alignment: .topLeading, horizontalSpacing: 10, verticalSpacing: 0) {
            GridRow {
                Color.clear.frame(width: 1, height: 1)
                ForEach(Array(columns.enumerated()), id: \.offset) { i, column in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(column).font(.footnote.weight(.bold)).foregroundStyle(BlockTheme.text)
                            .fixedSize(horizontal: false, vertical: true)
                        if pick == i {
                            Text("chat.present.pick").font(.system(size: 11, weight: .semibold)).foregroundStyle(BlockTheme.green)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.vertical, 8)
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                Divider().overlay(BlockTheme.line).gridCellUnsizedAxes(.horizontal)
                GridRow {
                    Text(row.label).font(.caption.weight(.semibold)).foregroundStyle(BlockTheme.sky)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(width: 78, alignment: .leading)
                    ForEach(Array(row.cells.enumerated()), id: \.offset) { i, cell in
                        Text(cell).font(.footnote).foregroundStyle(BlockTheme.text)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(.vertical, 8)
            }
        }
        .padding(.horizontal, Spacing.sm)
        .padding(.vertical, 4)
        .blockCard()
    }

    private var scrolling: some View {
        VStack(alignment: .leading, spacing: 6) {
            ScrollView(.horizontal, showsIndicators: false) {
                VStack(alignment: .leading, spacing: 0) {
                    HStack(alignment: .bottom, spacing: 0) {
                        Color.clear.frame(width: labelWidth, height: 1)
                        ForEach(Array(columns.enumerated()), id: \.offset) { i, column in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(column).font(TappyFont.footnote.weight(.semibold)).foregroundStyle(TappyColor.textPrimary)
                                    .fixedSize(horizontal: false, vertical: true)
                                if pick == i {
                                    Text("chat.present.pick").font(.system(size: 11, weight: .medium)).foregroundStyle(Color(hex: 0x059669))
                                }
                            }
                            .padding(8)
                            .frame(width: cellWidth, alignment: .leading)
                            .background(pick == i ? Color(hex: 0x059669, alpha: 0.12) : Color.clear)
                        }
                    }
                    ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                        Divider().overlay(TappyColor.separator)
                        HStack(alignment: .top, spacing: 0) {
                            Text(row.label).font(TappyFont.caption.weight(.medium)).foregroundStyle(TappyColor.textSecondary)
                                .padding(8).frame(width: labelWidth, alignment: .leading)
                            ForEach(Array(row.cells.enumerated()), id: \.offset) { i, cell in
                                Text(cell).font(TappyFont.footnote).foregroundStyle(TappyColor.textPrimary)
                                    .fixedSize(horizontal: false, vertical: true)
                                    .padding(8).frame(width: cellWidth, alignment: .leading)
                                    .background(pick == i ? Color(hex: 0x059669, alpha: 0.06) : Color.clear)
                            }
                        }
                    }
                }
            }
        }
        .padding(Spacing.xs)
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
        .accessibilityIdentifier("present-compare")
    }
}

// MARK: - Subject cards

struct ProfileCardsView: View {
    let title: String?
    let items: [PresentationBlock.ProfileItem]
    let images: [String: URL]
    @EnvironmentObject private var deps: AppDependencies
    /// Wikipedia's picture of each subject, asked once for the whole block (`/api/entity-profile`); empty until it answers or when none is found.
    @State private var wikiImages: [String: URL] = [:]

    init(title: String?, items: [PresentationBlock.ProfileItem], images: [String: URL]) {
        self.title = title
        self.items = items
        self.images = images
    }

    /// The picture order of the spec: Wikipedia's, then the server's subject picture, else none (the card then shows the initial tile).
    private func picture(for name: String) -> URL? {
        let key = SubjectImages.key(name)
        return wikiImages[key] ?? images[key]
    }

    private func loadWikiImages() async {
        guard !PresentationRules.profilesAsTable(items) else { return }
        let names = items.map(\.name).filter { !$0.isEmpty }
        guard !names.isEmpty else { return }
        let endpoint = Endpoint(path: "/api/entity-profile", method: .get,
                                query: names.prefix(6).map { URLQueryItem(name: "t", value: $0) }, requiresAuth: false, timeout: 8)
        guard let data = try? await deps.api.send(endpoint) else { return }
        wikiImages = EntityFacts.profileImages(data)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            if let title, !title.isEmpty { SectionEyebrow(text: title) }
            if PresentationRules.profilesAsTable(items) {
                // Three or more subjects with one point each: a two-column table (subject | point), as web draws it.
                profileTable
            } else {
                ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                    card(item)
                }
            }
        }
        .accessibilityIdentifier("present-profiles")
        .task(id: items.map(\.name)) { await loadWikiImages() }
    }

    private var profileTable: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(items.enumerated()), id: \.offset) { i, item in
                if i > 0 { Divider().overlay(TappyColor.separator) }
                HStack(alignment: .top, spacing: Spacing.sm) {
                    Text(item.name).font(TappyFont.footnote.weight(.semibold)).foregroundStyle(TappyColor.textPrimary)
                        .frame(width: 110, alignment: .leading).fixedSize(horizontal: false, vertical: true)
                    if let point = item.points.first {
                        Text(verbatim: (point.lead.map { $0 + ": " } ?? "") + point.text)
                            .font(TappyFont.footnote).foregroundStyle(TappyColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(Spacing.xs)
            }
        }
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
        .accessibilityIdentifier("present-profile-table")
    }

    /// One subject: the picture 104 pt on the left when the server found one (none when it did not), the name and the rest on the right.
    private func card(_ item: PresentationBlock.ProfileItem) -> some View {
        let layout = PresentationRules.profileLayout(item.points)
        return VStack(alignment: .leading, spacing: Spacing.sm) {
            // Header: the picture, the name with its tick, the one-line description.
            HStack(alignment: .top, spacing: Spacing.sm) {
                profilePicture(for: item.name)
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(item.name).font(TappyFont.title).foregroundStyle(TappyColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)
                        Image(systemName: "checkmark.seal.fill").font(.callout).foregroundStyle(TappyColor.primary)
                            .accessibilityHidden(true)
                    }
                    if let subtitle = item.subtitle {
                        Text(subtitle).font(TappyFont.callout).foregroundStyle(TappyColor.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            // Short labelled facts as chips («Nơi sinh · Pretoria»).
            if !layout.chips.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: Spacing.xs) {
                        ForEach(Array(layout.chips.enumerated()), id: \.offset) { _, chip in
                            VStack(alignment: .leading, spacing: 2) {
                                if let lead = chip.lead { Text(verbatim: lead).font(.caption2).foregroundStyle(TappyColor.textSecondary) }
                                Text(verbatim: chip.text).font(TappyFont.footnote.weight(.semibold)).foregroundStyle(TappyColor.textPrimary)
                            }
                            .padding(.horizontal, Spacing.sm).padding(.vertical, 8)
                            .background(TappyColor.cardBackground, in: RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: Radius.md, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
                        }
                    }
                }
                .accessibilityIdentifier("present-profile-chips")
            }
            // The intro in a box of its own.
            if !layout.intro.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(layout.intro.enumerated()), id: \.offset) { _, point in
                        Text(verbatim: point.text).font(TappyFont.footnote).foregroundStyle(TappyColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(Spacing.sm)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(TappyColor.cardBackground, in: RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: Radius.md, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
            }
            // The timeline panel.
            if let timeline = layout.timeline {
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    HStack(spacing: 6) {
                        Image(systemName: "clock").foregroundStyle(TappyColor.primary).accessibilityHidden(true)
                        Text(NSLocalizedString("chat.present.timeline", comment: "")).font(TappyFont.bodyEmphasis).foregroundStyle(TappyColor.textPrimary)
                    }
                    TimelineCardsView(entries: timeline)
                }
                .padding(Spacing.sm)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(TappyColor.cardBackground, in: RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: Radius.md, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
            }
            // Every other point as a row.
            if !layout.rows.isEmpty {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(layout.rows.enumerated()), id: \.offset) { index, point in
                        if index > 0 { Divider().overlay(TappyColor.separator) }
                        VStack(alignment: .leading, spacing: 2) {
                            if let lead = point.lead { Text(verbatim: lead).font(TappyFont.footnote.weight(.semibold)).foregroundStyle(TappyColor.textPrimary) }
                            Text(verbatim: point.text).font(TappyFont.footnote).foregroundStyle(TappyColor.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.vertical, Spacing.xs)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(.horizontal, Spacing.sm)
                .background(TappyColor.cardBackground, in: RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: Radius.md, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
            }
            // Sources as a labelled row of names.
            if !item.sources.isEmpty {
                HStack(spacing: 6) {
                    Image(systemName: "link").foregroundStyle(TappyColor.primary).accessibilityHidden(true)
                    Text(String(format: NSLocalizedString("chat.present.sources", comment: ""), item.sources.joined(separator: ", ")))
                        .font(.caption).foregroundStyle(TappyColor.textSecondary)
                }
            }
        }
        .padding(Spacing.sm)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(TappyColor.surface, in: RoundedRectangle(cornerRadius: Radius.lg, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Radius.lg, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("present-profile-card")
    }

    /// The subject's picture 96 pt (Wikipedia's, else the server's), or its initial on a quiet tile — never an invented picture.
    @ViewBuilder
    private func profilePicture(for name: String) -> some View {
        if let url = picture(for: name) {
            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let image):
                    image.resizable().scaledToFill()
                        .frame(width: 96, height: 96).clipped()
                        .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                case .failure:
                    initialTile(name)   // a picture that cannot load: the initial, not a grey block that stays forever
                default:
                    Rectangle().fill(TappyColor.textSecondary.opacity(0.15))
                        .frame(width: 96, height: 96)
                        .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                }
            }
            .accessibilityHidden(true)
        } else {
            initialTile(name)
        }
    }

    @ViewBuilder
    private func initialTile(_ name: String) -> some View {
        if let initial = name.trimmingCharacters(in: .whitespaces).first {
            Text(verbatim: String(initial).uppercased())
                .font(.system(size: 34, weight: .bold)).foregroundStyle(.white)
                .frame(width: 96, height: 96)
                .background(LinearGradient(colors: [TappyColor.primary, Color(red: 99/255, green: 102/255, blue: 241/255)],
                                           startPoint: .topLeading, endPoint: .bottomTrailing),
                            in: RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                .accessibilityHidden(true)
        }
    }
}

// MARK: - Gallery

/// Two or three pictures of what the answer is about. A shot is drawn only when the server found its picture (web: a gallery with no picture
/// draws nothing, the card never carries an address of its own).
private struct GalleryBlockView: View {
    let title: String?
    let items: [PresentationBlock.GalleryItem]
    let images: [String: URL]

    private var shots: [(caption: String, url: URL)] {
        items.compactMap { item in images[SubjectImages.key(item.caption)].map { (item.caption, $0) } }
    }

    var body: some View {
        // Layout by how many pictures were found (spec §3.3): one wide picture, two side by side, or three as one large and two small.
        let layout = PresentationRules.galleryLayout(pictures: shots.count)
        if layout != .none {
            VStack(alignment: .leading, spacing: 6) {
                // No title over the pictures: the web and the mockup draw the tiles straight after the opening paragraph (the model's gallery title
                // was a stray subject name in bold that read as a heading of nothing).
                // One picture fills the width; several are a swipeable row, each ~78% of the width so the next one peeks in from the right
                // (that peek is what tells the person to swipe). The row is a real horizontal scroll: nothing overflows the screen.
                if shots.count == 1 {
                    shotView(shots[0], height: 150)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(alignment: .top, spacing: Spacing.xs) {
                            ForEach(Array(shots.enumerated()), id: \.offset) { _, shot in
                                shotView(shot, height: 112).frame(width: 168)
                            }
                        }
                    }
                }
            }
            .accessibilityIdentifier("present-gallery")
        }
    }

    /// Mockup v206 gallery tile: the picture with a dark gradient at the foot and the caption written on it, a hairline around.
    private func shotView(_ shot: (caption: String, url: URL), height: CGFloat) -> some View {
        ZStack(alignment: .bottomLeading) {
            AsyncImage(url: shot.url) { phase in
                if let image = phase.image { image.resizable().scaledToFill() } else { Rectangle().fill(TappyColor.textSecondary.opacity(0.15)) }
            }
            .frame(maxWidth: .infinity).frame(height: height).clipped()
            LinearGradient(colors: [Color.black.opacity(0.85), Color.black.opacity(0)], startPoint: .bottom, endPoint: .center)
            Text(shot.caption).font(.system(size: 11)).foregroundStyle(Color.white.opacity(0.92))
                .lineLimit(2).multilineTextAlignment(.leading)
                .padding(.horizontal, 8).padding(.bottom, 6)
        }
        .frame(height: height)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(Text(verbatim: shot.caption))
    }
}

// MARK: - Booking handoff

private struct BookingCardView: View {
    let kind: PresentationBlock.BookingKind
    let title: String
    let detail: String?
    let link: PresentationBookingLink

    var body: some View {
        HStack(spacing: Spacing.sm) {
            Image(systemName: Self.symbol(kind))
                .font(.system(size: 18)).foregroundStyle(Color(hex: 0xD97706))
                .frame(width: 40, height: 40)
                .background(Color(hex: 0xF59E0B, alpha: 0.15), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(TappyFont.callout.weight(.semibold)).foregroundStyle(TappyColor.textPrimary).lineLimit(2)
                if let detail { Text(detail).font(TappyFont.caption).foregroundStyle(TappyColor.textSecondary).lineLimit(2) }
                if link.handoff == "merchant_login" {
                    Text("chat.present.login").font(.system(size: 11)).foregroundStyle(Color(hex: 0xB45309))
                }
                if link.handoff == "app" {
                    Text("chat.present.app").font(.system(size: 11)).foregroundStyle(Color(hex: 0xB45309))
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Link(destination: link.url) {
                HStack(spacing: 4) {
                    Text(String(format: NSLocalizedString("chat.present.book", comment: ""), link.label))
                        .font(.system(size: 12, weight: .bold))
                    Image(systemName: "arrow.up.right.square").font(.system(size: 12))
                }
                .foregroundStyle(Color.black)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(Color(hex: 0xFBBF24), in: Capsule())
            }
            .accessibilityIdentifier("present-booking-link")
        }
        .padding(Spacing.sm)
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(TappyColor.border, lineWidth: 1))
        .accessibilityIdentifier("present-booking")
    }

    static func symbol(_ kind: PresentationBlock.BookingKind) -> String {
        switch kind {
        case .flight: return "airplane"
        case .hotel: return "bed.double.fill"
        case .transport: return "bus.fill"
        case .ticket: return "ticket.fill"
        case .activity: return "sparkles"
        case .product: return "bag.fill"
        }
    }
}
