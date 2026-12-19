// Which saved messages are DOCUMENTS (a finished report) and which are chat messages (owner 30/11/2026, iOS UAT: "report shown as a document while chatting comes back as long text after reopening").
// The saved message holds the whole report; the web recognises it from its text (requestHistory.looksLikeReport) and draws it as a document with exports. A native client should not copy that heuristic:
// GET /api/conversations adds `document: { kind: 'report', title, sourceCount }` to such a message. The text is never changed, and a message that is not a document has no `document` field. Pure.
import { looksLikeReport } from '@/lib/chat/requestHistory'
import { sourceCountOf } from '@/lib/answerDoc/reportExport'

export interface DocumentMeta { kind: 'report'; title: string; sourceCount: number }

const clean = (s: string) => s.replace(/[*_`]/g, '').replace(/\s+/g, ' ').trim().slice(0, 160)

export function documentOf(m: { role?: unknown; content?: unknown }): DocumentMeta | null {
  if (m?.role !== 'assistant' || typeof m.content !== 'string' || !looksLikeReport(m.content)) return null
  const heading = /^ {0,3}#{1,2}[ \t]+(.+)$/m.exec(m.content)
  return { kind: 'report', title: clean(heading?.[1] ?? '') || 'Report', sourceCount: sourceCountOf(m.content, []) }
}

/** The same rows with `document` on each message that is one. Rows whose `messages` is not a list pass through. */
export function annotateDocuments<R extends { messages?: unknown }>(rows: R[]): R[] {
  return rows.map(r => {
    if (!Array.isArray(r.messages)) return r
    return { ...r, messages: r.messages.map(m => { const d = typeof m === 'object' && m !== null ? documentOf(m as { role?: unknown; content?: unknown }) : null; return d ? { ...(m as object), document: d } : m }) }
  })
}
