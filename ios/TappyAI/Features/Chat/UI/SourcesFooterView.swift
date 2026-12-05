import SwiftUI

/// InlineSourcePill / «Nguồn · N» under a finished answer (mockup v206, web `SourcesFooter`): a pill with a stack of letter badges, one per site; a
/// tap opens the list of pages the answer used. Collapsed by default. Nothing is shown when the answer links to nothing.
struct SourcesFooterView: View {
    let sources: [AnswerSource]
    @State private var open = false

    var body: some View {
        if !sources.isEmpty {
            VStack(alignment: .leading, spacing: Spacing.xs) {
                Button { open.toggle() } label: {
                    HStack(spacing: 8) {
                        HStack(spacing: -6) {
                            ForEach(Array(AnswerSources.badgeLetters(sources).enumerated()), id: \.offset) { _, letter in
                                Text(letter).font(.system(size: 10, weight: .bold))
                                    .foregroundStyle(BlockTheme.text)
                                    .frame(width: 20, height: 20)
                                    .background(BlockTheme.inner, in: Circle())
                                    .overlay(Circle().stroke(BlockTheme.card, lineWidth: 2))
                            }
                        }
                        .accessibilityHidden(true)
                        Text(String(format: NSLocalizedString("chat.sources.title", comment: ""), sources.count))
                            .font(.system(size: 13, weight: .semibold)).foregroundStyle(BlockTheme.muted)
                        Image(systemName: open ? "chevron.up" : "chevron.down")
                            .font(.system(size: 10, weight: .semibold)).foregroundStyle(BlockTheme.muted)
                    }
                    .padding(.horizontal, 12).padding(.vertical, 6)
                    .background(BlockTheme.card, in: Capsule())
                    .overlay(Capsule().stroke(BlockTheme.line, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("answer-sources")
                if open {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(sources) { s in
                            (Text(LocalizedStringKey("[" + Self.escaped(s.label) + "](" + s.url.absoluteString + ")")) + Text(verbatim: " · " + s.host).foregroundColor(BlockTheme.muted))
                                .font(.system(size: 13))
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    .padding(Spacing.sm).frame(maxWidth: .infinity, alignment: .leading).blockCard(radius: BlockTheme.innerRadius)
                    .accessibilityIdentifier("answer-sources-list")
                }
            }
        }
    }

    /// A label goes into a markdown link, so its own brackets are escaped.
    static func escaped(_ label: String) -> String {
        label.replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "[", with: "\\[")
            .replacingOccurrences(of: "]", with: "\\]")
    }
}
