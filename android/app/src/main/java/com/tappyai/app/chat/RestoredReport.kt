package com.tappyai.app.chat

import com.tappyai.app.chat.data.ResearchStatus
import com.tappyai.app.history.StoredDocument

/**
 * A reply reopened from the history that the server marks `document: { kind: 'report' }` is drawn as the finished research card again
 * (title, "N sources", and the Markdown / PDF / Word / HTML download buttons) above its text, as the web does.
 *
 * What is NOT stored: the plan steps, the source LINK list and the charts of the live run (the web saves the report text only), so the card
 * has no step ticks and no links list, and the downloads carry the report text as it was saved (its own sources section included).
 */
internal object RestoredReport {
    const val KIND_REPORT = "report"

    /** The status of a finished card for a stored report, or null when the message is not a report (no document, another kind, or no text to show). Pure. */
    fun statusFor(document: StoredDocument?, content: String): ResearchStatus? {
        if (document == null || document.kind != KIND_REPORT || content.isBlank()) return null
        // 02/12 (Samsung): the server's sourceCount said 23 while the saved text listed none, so the card and the Sources tab disagreed. The count
        // is now what the text itself backs: its links, or the numbered lines of its sources section; the server's number is no longer shown.
        return ResearchStatus(
            title = document.title.trim(),
            phase = "done",
            steps = emptyList(),
            sources = com.tappyai.app.chat.report.ResearchReportModel.restoredSourceCount(content),
        )
    }
}
