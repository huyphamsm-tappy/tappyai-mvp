import SwiftUI

/// Unified Response Renderer, step 3: draws an `AnswerModel` in order, one view per node. It adds no rule of its own: what to draw, where, and what
/// is hidden were all decided by `AnswerComposer`. The channels whose views live in the chat row (plan, places, media, pictures, partner tiles, the
/// sources line, the Pro note, the emergency card) are drawn by the `attachment` closure; everything else is drawn here with the same views the
/// old drawing used.
struct UnifiedAnswerView<Attachment: View>: View {
    let model: AnswerModel
    /// The booking links of the presentation frame, by block id (a booking card is only drawn with its link).
    var links: [String: PresentationBookingLink] = [:]
    var onSend: (String) -> Void = { _ in }
    /// An older answer: its options send nothing.
    var disabled = false
    var subjectImages: [String: URL] = [:]
    var galleryImages: [String: URL] = [:]
    var onReaderLink: (ReaderTarget) -> Void = { _ in }
    @ViewBuilder let attachment: (AttachmentRef) -> Attachment

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            ForEach(Array(model.visibleNodes.enumerated()), id: \.offset) { _, node in
                nodeView(node)
            }
        }
        .accessibilityIdentifier("unified-answer")
    }

    @ViewBuilder
    private func nodeView(_ node: AnswerNode) -> some View {
        switch node.content {
        case .prose(let ids):
            MarkdownBlocksView(blocks: blocks(for: ids), foldable: true)
                .readerLinks(onOpen: onReaderLink)
        case .presentation(let block):
            PresentationBlocksView(frame: PresentationFrame(blocks: [block], links: links), onSend: onSend, disabled: disabled,
                                   subjectImages: subjectImages, galleryImages: galleryImages)
        case .attachment(let ref):
            attachment(ref)
        case .neutral(let card):
            NeutralAnswerCard(card: card)
        }
    }

    private func blocks(for ids: [String]) -> [MarkdownBlock] {
        let byId = Dictionary(model.ranges.map { ($0.id, $0.block) }, uniquingKeysWith: { first, _ in first })
        return ids.compactMap { byId[$0] }
    }
}

/// A block the app does not know, with the safe words it carried: a title and plain lines. Never a field name, never JSON.
struct NeutralAnswerCard: View {
    let card: NeutralCard

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.xxs) {
            if let title = card.title {
                Text(title)
                    .font(TappyFont.footnote.weight(.semibold))
                    .foregroundStyle(ChatTheme.text)
            }
            ForEach(Array(card.lines.enumerated()), id: \.offset) { _, line in
                Text(line)
                    .font(TappyFont.footnote)
                    .foregroundStyle(TappyColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(Spacing.sm)
        .frame(maxWidth: .infinity, alignment: .leading)
        .answerSurface()
        .accessibilityIdentifier("unified-neutral-card")
    }
}
