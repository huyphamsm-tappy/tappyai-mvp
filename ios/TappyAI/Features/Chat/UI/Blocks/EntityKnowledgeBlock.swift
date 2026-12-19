import SwiftUI

/// EntityKnowledgeBlock (mockup v206 knowledge card): a person, a company or a thing, drawn once.
///
/// A square picture, the name with its tick, the one-line description, the labelled facts, the sources and «Xem hồ sơ» (the universal sheet).
/// Everything comes from the model's `profiles` points and the server's Wikipedia entity of the same name; a part with no data is not drawn.
struct EntityKnowledgeBlock: View {
    let entries: [AnswerBlockAssembly.EntityEntry]
    /// Pictures the server found for a subject, by `SubjectImages.key(name)`.
    var subjectImages: [String: URL] = [:]
    /// The section's eyebrow, the title the model gave its subject cards (mono capitals in sky blue, as the web and the mockup write a section).
    var title: String? = nil

    @EnvironmentObject private var deps: AppDependencies
    @State private var wikiImages: [String: URL] = [:]
    @State private var sheetEntry: AnswerBlockAssembly.EntityEntry?

    private func picture(_ entry: AnswerBlockAssembly.EntityEntry) -> URL? {
        if let own = entry.image.flatMap({ URL(string: $0) }) { return own }
        let key = SubjectImages.key(entry.name)
        return wikiImages[key] ?? subjectImages[key]
    }

    private func loadWikiImages() async {
        let names = entries.filter { $0.image == nil }.map(\.name).filter { !$0.isEmpty }
        guard !names.isEmpty else { return }
        let endpoint = Endpoint(path: "/api/entity-profile", method: .get,
                                query: names.prefix(6).map { URLQueryItem(name: "t", value: $0) }, requiresAuth: false, timeout: 8)
        guard let data = try? await deps.api.send(endpoint) else { return }
        wikiImages = EntityFacts.profileImages(data)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            if let title, !title.isEmpty { SectionEyebrow(text: title) }
            ForEach(entries) { card($0) }
        }
        .task(id: entries.map(\.name)) { await loadWikiImages() }
        .sheet(item: $sheetEntry) { entry in
            EntityProfileSheet(entry: entry, picture: picture(entry))
                .presentationDetents([.medium, .large])
        }
        .accessibilityIdentifier("entity-knowledge-block")
    }

    private func card(_ entry: AnswerBlockAssembly.EntityEntry) -> some View {
        let layout = PresentationRules.profileLayout(entry.points)
        return VStack(alignment: .leading, spacing: Spacing.sm) {
            HStack(alignment: .top, spacing: Spacing.sm) {
                EntityPicture(url: picture(entry), name: entry.name, size: 64)
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 5) {
                        Text(verbatim: entry.name).font(.system(size: 18, weight: .bold)).foregroundStyle(BlockTheme.text)
                            .fixedSize(horizontal: false, vertical: true)
                        Image(systemName: "checkmark.seal.fill").font(.footnote).foregroundStyle(BlockTheme.sky).accessibilityHidden(true)
                    }
                    if let subtitle = entry.subtitle, !subtitle.isEmpty {
                        Text(verbatim: subtitle).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
                    } else if let summary = entry.summary, entry.points.isEmpty {
                        Text(verbatim: summary).font(.footnote).foregroundStyle(BlockTheme.muted).lineLimit(5)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            if !entry.points.isEmpty { factsBox(layout, entry) }
            if !entry.sources.isEmpty {
                Text((BlockTheme.isEnglish ? "Source: " : "Nguồn: ") + entry.sources.joined(separator: ", "))
                    .font(.caption2).foregroundStyle(BlockTheme.muted)
            }
            Button { sheetEntry = entry } label: {
                HStack(spacing: 6) {
                    Image(systemName: "person.crop.rectangle").font(.system(size: 13, weight: .semibold))
                    Text(BlockTheme.isEnglish ? "View profile" : "Xem hồ sơ").font(.footnote.weight(.semibold))
                }
                .foregroundStyle(BlockTheme.text)
                .frame(maxWidth: .infinity).padding(.vertical, 10)
                .background(BlockTheme.inner, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("entity-view-profile")
        }
        .padding(Spacing.sm)
        .blockCard()
        .accessibilityIdentifier("entity-card")
    }

    /// The facts as label / value rows in the dark inner box; a dated run of points as a small timeline inside the same box.
    private func factsBox(_ layout: PresentationRules.ProfileLayout, _ entry: AnswerBlockAssembly.EntityEntry) -> some View {
        let rows = layout.intro + layout.chips + layout.rows
        return VStack(alignment: .leading, spacing: 8) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, point in
                EntityFactRow(point: point)
            }
            if let timeline = layout.timeline {
                ForEach(Array(timeline.enumerated()), id: \.offset) { _, step in
                    HStack(alignment: .top, spacing: 8) {
                        Text(verbatim: step.label).font(.caption.weight(.bold)).foregroundStyle(BlockTheme.sky).frame(width: 64, alignment: .leading)
                        Text(verbatim: step.text).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
        }
        .padding(Spacing.sm)
        .frame(maxWidth: .infinity, alignment: .leading)
        .blockInner()
    }
}

private struct EntityFactRow: View {
    let point: PresentationBlock.ProfilePoint

    var body: some View {
        if let lead = point.lead, !lead.isEmpty {
            HStack(alignment: .top, spacing: 8) {
                Text(verbatim: lead).font(.footnote.weight(.semibold)).foregroundStyle(BlockTheme.muted).frame(width: 92, alignment: .leading)
                Text(verbatim: point.text).font(.footnote).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        } else {
            Text(verbatim: point.text).font(.footnote).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// A subject's picture, or its initial on a quiet tile: never an invented picture.
struct EntityPicture: View {
    let url: URL?
    let name: String
    var size: CGFloat = 64

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        Group {
            if let url {
                AsyncImage(url: url) { phase in
                    switch phase {
                    // The whole picture on a white tile, like the web (`object-contain`): a product shot on a white ground (a phone, a
                    // case) was cropped to its dark middle by a fill, so a real picture looked like a black square (owner UAT 06/12).
                    case .success(let image): image.resizable().scaledToFit().padding(2)
                    case .failure: initial
                    default: BlockTheme.inner
                    }
                }
                .frame(width: size, height: size)
                .background(Color.white)
            } else {
                initial
            }
        }
        .frame(width: size, height: size).clipped().clipShape(shape)
        .accessibilityHidden(true)
    }

    private var initial: some View {
        ZStack {
            LinearGradient(colors: [BlockTheme.blue, BlockTheme.sky], startPoint: .topLeading, endPoint: .bottomTrailing)
            Text(verbatim: String(name.trimmingCharacters(in: .whitespaces).prefix(1)).uppercased())
                .font(.system(size: size * 0.42, weight: .bold)).foregroundStyle(.white)
        }
    }
}

/// The universal bottom sheet's profile page: the full description, every fact and the page it comes from.
struct EntityProfileSheet: View {
    let entry: AnswerBlockAssembly.EntityEntry
    let picture: URL?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                HStack(alignment: .top, spacing: Spacing.sm) {
                    EntityPicture(url: picture, name: entry.name, size: 72)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: entry.name).font(.title3.weight(.bold)).foregroundStyle(BlockTheme.text)
                        if let subtitle = entry.subtitle, !subtitle.isEmpty {
                            Text(verbatim: subtitle).font(.footnote).foregroundStyle(BlockTheme.muted)
                        }
                    }
                    Spacer(minLength: 0)
                    Button { dismiss() } label: {
                        Image(systemName: "xmark.circle.fill").font(.title3).foregroundStyle(BlockTheme.muted)
                    }
                    .buttonStyle(.plain)
                }
                if let summary = entry.summary, !summary.isEmpty {
                    Text(verbatim: summary).font(.callout).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true)
                }
                if !entry.points.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(Array(entry.points.enumerated()), id: \.offset) { _, point in EntityFactRow(point: point) }
                    }
                    .padding(Spacing.sm).frame(maxWidth: .infinity, alignment: .leading).blockInner()
                }
                if let href = entry.href, let url = safeWebURL(href) {
                    Button { UIApplication.shared.open(url) } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "arrow.up.right.square")
                            Text(BlockTheme.isEnglish ? "Open Wikipedia" : "Mở Wikipedia").font(.footnote.weight(.semibold))
                        }
                        .foregroundStyle(BlockTheme.onGold).frame(maxWidth: .infinity).padding(.vertical, 12)
                        .background(BlockTheme.gold, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
                if !entry.sources.isEmpty {
                    Text((BlockTheme.isEnglish ? "Source: " : "Nguồn: ") + entry.sources.joined(separator: ", "))
                        .font(.caption2).foregroundStyle(BlockTheme.muted)
                }
            }
            .padding(Spacing.md)
        }
        .background(BlockTheme.card.ignoresSafeArea())
    }
}
