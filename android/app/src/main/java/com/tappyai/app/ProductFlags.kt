package com.tappyai.app

/**
 * Product visibility flags — the Android mirror of the web's `src/lib/config/product.ts`.
 *
 * 🚨 A FLAG THAT EXISTS ON ONE PLATFORM ONLY IS THE DEFECT, NOT THE FEATURE. The web file records
 * what `SHOW_SCAM_SHIELD` cost: it gated Android and was read by no web surface at all, so one
 * boolean meant two different products. Anything listed here is flipped on **every** platform in
 * the same change.
 *
 * Android has carried single-use copies of this idea before (`SHOW_PRO_UPGRADE` as a private
 * constant inside `ProfileScreen.kt`). Those stay where they are; this object exists for the flags
 * that more than one package has to agree on.
 */
internal object ProductFlags {
    /**
     * Music — HIDDEN ON EVERY PLATFORM, NOT DELETED.
     *
     * The catalogue served in production is Jamendo API hotlinks and that licensing question is
     * still open (`docs/uat/PHASE7-AUDIT.md` R5), so a user must not be able to reach Music through
     * normal product navigation.
     *
     * 🚨 ON ANDROID THERE IS NOTHING TO GATE (uat/unified, "Huong 2", 2026-09-24). This build took
     * phase7's Android, which had already REMOVED the Android music surface entirely — no
     * `com.tappyai.app.music` package, no registry entry, no composer sound picker, no feed sound
     * pill, no music routes. Music is ABSENT on Android (the strongest hide), and this constant is
     * kept only as the cross-platform MIRROR so the contract stays symmetric. (Web keeps its
     * `/music` LIBRARY behind the flag; Android does not carry it.)
     *
     * Mirrors web `SHOW_MUSIC` (also served as `flags.showMusic` by `GET /api/config`) and iOS
     * `ProductFlags.showMusic`. Flip all three together if Music is ever launched — on Android that
     * also means re-adding the music package, which was removed here.
     */
    const val SHOW_MUSIC = false

    /**
     * Dịch (Translate) — HIDDEN, NOT DELETED (owner decision 2026-10-25). The screen, its
     * ViewModel and `POST /api/translate` client stay in place; the Smart Tools entries, the Home
     * preview and the destination are gated off, and the repository sends nothing while this is
     * `false`. A stale route to the screen pops straight back.
     *
     * Compile-time constant like [SHOW_MUSIC], read from no server flag — same as web `SHOW_TRANSLATE`
     * (`src/lib/config/product.ts`) and iOS `ProductFlags.showTranslate`. Flip all three together.
     */
    const val SHOW_TRANSLATE = false

    /**
     * Viết nội dung (Captions) — HIDDEN, NOT DELETED (owner decision 2026-10-25). Same shape and
     * same decision as [SHOW_TRANSLATE]. Mirrors web `SHOW_VIET_CONTENT` and iOS
     * `ProductFlags.showVietContent`. Flip all three together.
     */
    const val SHOW_VIET_CONTENT = false

    /**
     * Coi bói (Fortune: Tử vi, Tarot, Cung hoàng đạo) — HIDDEN, NOT DELETED (owner decision
     * 2026-11-18). The hub, the three screens, their ViewModels and data stay in place; the Smart
     * Tools entry is gated off and a stale route to any fortune screen pops straight back.
     * Mirrors web `SHOW_FORTUNE` (served as `flags.showFortune`) and iOS `ProductFlags.showFortune`.
     * Flip all three together.
     */
    const val SHOW_FORTUNE = false

    /**
     * Quét (Scan: photo → text) — HIDDEN, NOT DELETED. Web `SHOW_SCAN = false`
     * (`src/lib/config/product.ts`, owner decision 2026-11-20). Same shape as [SHOW_TRANSLATE]: the
     * Smart Tools entry is gated off, a stale route pops back, and the repository sends nothing.
     * Flip with the web flag.
     */
    const val SHOW_SCAN = false

    /**
     * Tỷ giá (Currency) — HIDDEN, NOT DELETED. Web `SHOW_CURRENCY = false` (owner decision
     * 2026-11-20). Same shape as [SHOW_TRANSLATE]. Flip with the web flag.
     */
    const val SHOW_CURRENCY = false

    /**
     * "Gợi ý cho bạn" — the personalised-places PAGE (`RecommendationsRoute.Main`), not Home's
     * "Hỏi Tappy thử" prompt strip. HIDDEN, NOT DELETED. Web `SHOW_RECOMMENDATIONS = false` (the
     * `/recommendations` route answers 404; owner decision 2026-11-20). A stale route pops back and
     * the repository sends nothing. Flip with the web flag.
     */
    const val SHOW_RECOMMENDATIONS = false

    /**
     * Home's five "Gợi ý cho bạn / Hỏi Tappy thử" prompt cards — HIDDEN, NOT DELETED (owner 03/12: "bỏ"). Home goes
     * hero → ask bar → Smart Tools → recent chats. Flip to bring them back.
     */
    const val SHOW_HOME_SUGGESTIONS = false
}
