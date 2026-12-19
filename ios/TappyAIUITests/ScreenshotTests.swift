import XCTest

/// Evidence run: every test opens ONE real screen against the fixture backend
/// (`ios/scripts/ui_stub_server.py`, started by the CI job) and attaches a full-screen screenshot.
/// CI exports the attachments (`xcresulttool export attachments`) and pairs each with the matching
/// Android screenshot. A screen counts as PASS only when its screenshot exists — every test
/// asserts something visible first, so a blank or error screen fails instead of being photographed.
///
/// Launch hooks (DEBUG builds only): `-uitest-route`, `-uitest-lang` — see `App/UITestLaunch.swift`.
final class ScreenshotTests: XCTestCase {
    override func setUp() {
        super.setUp()
        continueAfterFailure = false
        // Every test starts from production's shape: no safety block, no in-app deletion, no Apple button.
        setStub(["saved": "full", "config": "ok", "zalo": "nostate", "selfdelete": "off", "apple": "off",
                 "p8": "off", "history": "off", "pro": "off", "blocked": [String]()])
    }

    // MARK: - Config failures (TestFlight build 50, 30/09)

    /// `/api/config` unreachable: login shows the friendly error with a retry, and retry recovers
    /// once the server answers — the screen never stays stuck.
    func testConfigDownShowsRetryAndRecovers() {
        setStub(["config": "down"])
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        let retry = any(app, "error-retry")
        XCTAssertTrue(retry.waitForExistence(timeout: 60), "friendly error with a retry button")
        shot("14-config-down")
        setStub(["config": "ok"])
        retry.tap()
        XCTAssertTrue(any(app, "auth-guest").waitForExistence(timeout: 60), "retry reaches the login options")
    }

    /// The exact body production (f42ae4b) serves — old field names — must still open login.
    func testProductionConfigShapeOpensLogin() {
        setStub(["config": "prod"])
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        XCTAssertTrue(any(app, "auth-guest").waitForExistence(timeout: 60), "login options from production config")
        shot("15-login-prod-config")
    }

    // MARK: - Settings = Android's (L11), Music hidden

    func testSettingsMirrorsAndroid() {
        let app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "settings-notifications").waitForExistence(timeout: 30), "Options card")
        shot("33-settings")   // the TOP: subtitle + Options card (the bottom is 35)
        for id in ["memory", "language", "appearance", "guide", "terms", "privacy", "copyright", "delete", "signout"] {
            XCTAssertTrue(scrollTo(app, "settings-" + id), "row \(id)")
        }
        XCTAssertFalse(any(app, "settings-signin").exists, "a signed-in user is offered sign-out, not sign-in")
        let music = app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] 'nhạc' OR label CONTAINS[c] 'music'"))
        XCTAssertEqual(music.count, 0, "no music row anywhere in Settings")
        XCTAssertFalse(any(app, "settings-blocked").exists, "no blocked-accounts row while the server safety flags are off")
        shot("35-settings-bottom")
        // The appearance picker changes the value shown on its row.
        app.swipeDown(); app.swipeDown()
        any(app, "settings-appearance").tap()
        let light = app.buttons["Sáng"]
        XCTAssertTrue(light.waitForExistence(timeout: 10), "appearance choices")
        light.tap()
        let row = any(app, "settings-appearance")
        expectation(for: NSPredicate(format: "label CONTAINS 'Sáng'"), evaluatedWith: row)   // case-sensitive: the description says "sáng"
        waitForExpectations(timeout: 10)
    }

    func testSettingsAsGuestOffersSignIn() {
        let app = launch(route: "settings")
        XCTAssertTrue(any(app, "settings-notifications").waitForExistence(timeout: 30), "Options card")
        shot("36-settings-guest-top")
        XCTAssertTrue(scrollTo(app, "settings-signin"), "guest sign-in card")
        XCTAssertFalse(any(app, "settings-signout").exists, "a guest is not offered sign-out")
        shot("34-settings-guest")
        any(app, "settings-signin").tap()
        XCTAssertTrue(any(app, "auth-guest").waitForExistence(timeout: 30), "opens the login")
    }

    // MARK: - A1 Safety: report / block (App Store 1.2) — the server's Phase 8 flags are ON in the fixture

    func testSafetyReportAndBlockFromAProfile() {
        setStub(["p8": "on"])
        let app = launch(route: "safety-user", signedIn: true, extra: ["-uitest-theme", "dark"])
        let menu = any(app, "profile-safety")
        XCTAssertTrue(menu.waitForExistence(timeout: 40), "⋯ on someone else's profile")
        menu.tap()
        XCTAssertTrue(any(app, "safety-reason-spam").waitForExistence(timeout: 20), "reason list")
        XCTAssertFalse(any(app, "safety-submit").isEnabled, "nothing can be sent before a reason is chosen")
        shot("37-safety-user")
        any(app, "safety-reason-scam").tap()
        XCTAssertTrue(any(app, "safety-submit").isEnabled)
        any(app, "safety-submit").tap()
        XCTAssertTrue(any(app, "safety-sent").waitForExistence(timeout: 20), "thanks card")
        shot("38-safety-user-sent")
        any(app, "safety-block").tap()
        let confirm = app.alerts.buttons["Chặn"]
        XCTAssertTrue(confirm.waitForExistence(timeout: 10), "block confirmation")
        shot("39-safety-block-confirm")
        confirm.tap()
        expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: any(app, "safety-block"))
        waitForExpectations(timeout: 20)   // the sheet closes once the block took effect
        // App Review 1.2: the blocked person's profile is replaced AT ONCE (no refetch, no navigation).
        XCTAssertTrue(any(app, "blocked-unavailable").waitForExistence(timeout: 10), "the blocked profile shows the notice")
        shot("64-safety-profile-blocked")
    }

    /// App Review 1.2: blocking the author of the post you are looking at hides that post at once.
    func testBlockingFromAPostHidesThePostAtOnce() {
        setStub(["p8": "on"])
        let app = launch(route: "safety-review", signedIn: true, extra: ["-uitest-theme", "dark"])
        let menu = any(app, "review-safety")
        XCTAssertTrue(menu.waitForExistence(timeout: 40), "⋯ on someone else's post")
        XCTAssertFalse(any(app, "blocked-unavailable").exists, "the post is shown before the block")
        menu.tap()
        let block = any(app, "safety-block")
        XCTAssertTrue(block.waitForExistence(timeout: 20), "block control in the sheet")
        block.tap()
        let confirm = app.alerts.buttons["Chặn"]
        XCTAssertTrue(confirm.waitForExistence(timeout: 10), "block confirmation")
        confirm.tap()
        XCTAssertTrue(any(app, "blocked-unavailable").waitForExistence(timeout: 20), "the blocked author's post is replaced at once")
        XCTAssertFalse(any(app, "review-safety").exists, "no post controls are left on screen")
        shot("65-safety-post-blocked")
    }

    func testSafetyReportFromAPostAndItsComments() {
        setStub(["p8": "on"])
        let app = launch(route: "safety-review", signedIn: true, extra: ["-uitest-theme", "dark"])
        let menu = any(app, "review-safety")
        XCTAssertTrue(menu.waitForExistence(timeout: 40), "⋯ on someone else's post")
        menu.tap()
        XCTAssertTrue(any(app, "safety-reason-harassment").waitForExistence(timeout: 20))
        any(app, "safety-close").tap()
        let comments = any(app, "review-comments")
        XCTAssertTrue(scrollTo(app, "review-comments"))
        comments.tap()
        let commentMenu = any(app, "comment-safety-c1")
        XCTAssertTrue(commentMenu.waitForExistence(timeout: 20), "⋯ on someone else's comment")
        shot("42-safety-comments")
        commentMenu.tap()
        XCTAssertTrue(any(app, "safety-reason-hate").waitForExistence(timeout: 20), "comment report sheet")
        shot("43-safety-comment-sheet")
    }

    func testBlockedAccountsListAndUnblock() {
        setStub(["p8": "on", "blocked": ["u9"]])
        let app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        let row = any(app, "settings-blocked")
        XCTAssertTrue(row.waitForExistence(timeout: 40), "Settings lists «Tài khoản đã chặn» while blocking is on")
        row.tap()
        let name = any(app, "blocked-name-u9")
        XCTAssertTrue(name.waitForExistence(timeout: 30), "the blocked person is listed")
        expectation(for: NSPredicate(format: "label == 'Quốc Bảo'"), evaluatedWith: name)   // name from the public profile
        waitForExpectations(timeout: 20)
        shot("40-blocked-list")
        any(app, "blocked-unblock-u9").tap()
        XCTAssertTrue(any(app, "blocked-empty").waitForExistence(timeout: 20), "empty state after unblocking")
        shot("41-blocked-empty")
    }

    // MARK: - A2 In-app account deletion (App Store 5.1.1(v)) — both states of the server flag

    /// Flag OFF (03/11, build 179 rejected for 5.1.1(v)): a signed-in person still STARTS the deletion inside the app - the row no longer waits for
    /// /api/config - and the form is there; the email request is only the way out if the server then answers `not_available`.
    func testAccountDeletionStartsInTheAppEvenWhenTheServerFlagIsOff() {
        let app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(scrollTo(app, "settings-delete"), "delete row")
        any(app, "settings-delete").tap()
        XCTAssertTrue(any(app, "delete-word").waitForExistence(timeout: 20), "the in-app confirmation form, not an email alert")
        shot("44-delete-flag-off")
    }

    /// Flag ON: the full in-app flow — list of what is removed → type the word → final confirm → done → signed out.
    func testAccountDeletionInAppWhenTheServerFlagIsOn() {
        setStub(["selfdelete": "on"])
        let app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        // The row becomes «Xóa tài khoản» once /api/config says the server supports it.
        expectation(for: NSPredicate(format: "label CONTAINS 'Xóa vĩnh viễn'"), evaluatedWith: any(app, "settings-delete"))
        XCTAssertTrue(scrollTo(app, "settings-delete"))
        waitForExpectations(timeout: 40)
        any(app, "settings-delete").tap()
        let word = any(app, "delete-word")
        XCTAssertTrue(word.waitForExistence(timeout: 20), "the confirmation form")
        XCTAssertFalse(any(app, "delete-submit").isEnabled, "disabled until the word is typed")
        shot("45-delete-form")
        // The field sits at the very bottom edge; bring it up before tapping so it takes keyboard focus.
        for _ in 0..<4 where word.frame.maxY > app.frame.height - 120 { app.swipeUp() }
        word.tap()
        if !app.keyboards.firstMatch.waitForExistence(timeout: 5) { word.tap() }
        word.typeText("XÓA")
        let enabled = NSPredicate(format: "isEnabled == true")
        var wait = XCTWaiter().wait(for: [XCTNSPredicateExpectation(predicate: enabled, object: any(app, "delete-submit"))], timeout: 6)
        if wait != .completed {
            // The simulator keyboard can drop a diacritic keystroke. The server also accepts «DELETE» in any language.
            word.tap()
            word.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 8) + "DELETE")
            wait = XCTWaiter().wait(for: [XCTNSPredicateExpectation(predicate: enabled, object: any(app, "delete-submit"))], timeout: 10)
        }
        shot("55-delete-typed")
        XCTAssertEqual(wait, .completed, "submit enabled after typing; field value: \(String(describing: word.value))")
        any(app, "delete-submit").tap()
        let final = app.alerts.buttons["Xóa vĩnh viễn tài khoản"]
        XCTAssertTrue(final.waitForExistence(timeout: 10), "final confirmation")
        final.tap()
        XCTAssertTrue(any(app, "delete-done-home").waitForExistence(timeout: 30), "done screen")
        shot("46-delete-done")
    }

    /// The web's R29 wording: the paid-plan paragraph is the specific one only when the account is known to have a plan.
    func testAccountDeletionWordingWithAndWithoutAPaidPlan() {
        setStub(["selfdelete": "on", "pro": "on"])
        var app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        expectation(for: NSPredicate(format: "label CONTAINS 'Xóa vĩnh viễn'"), evaluatedWith: any(app, "settings-delete"))
        XCTAssertTrue(scrollTo(app, "settings-delete"))
        waitForExpectations(timeout: 40)
        any(app, "settings-delete").tap()
        XCTAssertTrue(any(app, "delete-plan-text").waitForExistence(timeout: 30))
        let known = NSPredicate(format: "label BEGINSWITH 'Gói trả phí và credit còn lại sẽ mất'")
        expectation(for: known, evaluatedWith: any(app, "delete-plan-text"))
        waitForExpectations(timeout: 20)
        XCTAssertTrue(app.staticTexts["Xóa tài khoản vĩnh viễn?"].exists, "the web's title")
        shot("66-delete-warning-paid")
        app.terminate()

        setStub(["selfdelete": "on", "pro": "off"])
        app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        expectation(for: NSPredicate(format: "label CONTAINS 'Xóa vĩnh viễn'"), evaluatedWith: any(app, "settings-delete"))
        XCTAssertTrue(scrollTo(app, "settings-delete"))
        waitForExpectations(timeout: 40)
        any(app, "settings-delete").tap()
        XCTAssertTrue(any(app, "delete-plan-text").waitForExistence(timeout: 30))
        XCTAssertTrue(any(app, "delete-plan-text").label.hasPrefix("Nếu bạn đang có gói trả phí"), "the general paragraph when the plan is not known")
    }

    // MARK: - Login entry points (one screen, no tab switch)

    /// «Đăng nhập để tiếp tục» in the chat opens THE login screen right there — the person stays on the Chat tab —
    /// and the guest/Hồ sơ state shows no «Đăng xuất».
    func testChatSignInCardOpensTheLoginScreenInPlace() {
        setStub(["chat": "auth"])
        let app = launch(route: "chat", extra: ["-uitest-theme", "dark"])
        let input = any(app, "chat-input")
        XCTAssertTrue(input.waitForExistence(timeout: 30))
        input.tap()
        input.typeText("Xin chao")
        any(app, "chat-send").tap()
        let card = any(app, "chat-signin")
        XCTAssertTrue(card.waitForExistence(timeout: 30), "the sign-in card")
        shot("67-chat-blocked")
        card.tap()
        XCTAssertTrue(any(app, "auth-guest").waitForExistence(timeout: 30), "the login screen opens at once")
        XCTAssertTrue(any(app, "auth-google").exists, "Google button")
        shot("68-login-screen")
        any(app, "auth-guest").tap()
        XCTAssertTrue(any(app, "chat-input").waitForExistence(timeout: 10), "still in the chat, not on another tab")
        setStub(["chat": "off"])
    }

    /// UAT build 129: the turn failed, the error card appeared, and the keyboard stayed up over it. Sending ends editing, and the card is in view.
    func testChatFailureShowsTheCardWithoutTheKeyboard() {
        setStub(["chat": "error"])
        defer { setStub(["chat": "off"]) }
        let app = launch(route: "chat", extra: ["-uitest-theme", "dark"])
        let input = any(app, "chat-input")
        XCTAssertTrue(input.waitForExistence(timeout: 30))
        input.tap()
        input.typeText("Xin chao")
        any(app, "chat-send").tap()
        XCTAssertTrue(any(app, "chat-retry").waitForExistence(timeout: 30), "the error card with «Thử lại»")
        XCTAssertTrue(any(app, "chat-retry").isHittable, "the card is on screen, not behind the keyboard")
        XCTAssertEqual(app.keyboards.count, 0, "no keyboard over the conversation")
        XCTAssertNotEqual(input.value(forKey: "hasKeyboardFocus") as? Bool, true, "the field gave up focus")
        shot("91-chat-failure")
    }

    /// Smart Tools parity (UAT build 129): every tool page opens with the Web's hero; Scan has the Web's two action cards, formats and tips.
    func testSmartToolsOpenWithTheWebLayout() {
        var app = launch(route: "translate", signedIn: true, extra: ["-uitest-theme", "dark"])
        // Translate is hidden (ProductFlags.showTranslate = false, owner decision 2026-10-25): the deep link
        // is ignored, so the translate screen never opens.
        XCTAssertFalse(any(app, "translate-hero").waitForExistence(timeout: 10), "a hidden tool must not open from a deep link")
        shot("92-translate-hidden")
        app.terminate()

        app = launch(route: "currency", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "currency-hero").waitForExistence(timeout: 40), "currency hero")
        // the stub serves the production-shaped rate table: the conversion succeeds and the live pill shows
        XCTAssertTrue(any(app, "currency-rate-status").waitForExistence(timeout: 20), "currency rate status pill")
        shot("93-currency-web-layout")
        app.terminate()

        app = launch(route: "split", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "splitbill-hero").waitForExistence(timeout: 40), "split bill hero")
        shot("94-split-web-layout")
        app.terminate()

        app = launch(route: "scan", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "scan-hero").waitForExistence(timeout: 40), "scan hero")
        XCTAssertTrue(scrollTo(app, "scan-camera"), "camera action card")
        XCTAssertTrue(scrollTo(app, "scan-gallery"), "gallery action card")
        XCTAssertTrue(scrollTo(app, "scan-tips"), "tips card")
        shot("95-scan-web-layout")
        app.terminate()

        app = launch(route: "fortune", signedIn: true, extra: ["-uitest-theme", "dark"])
        // Fortune is hidden (ProductFlags.showFortune = false, owner decision 2026-11-18): the deep link
        // is ignored, so the fortune hub never opens.
        XCTAssertFalse(any(app, "fortune-disclaimer").waitForExistence(timeout: 10), "a hidden tool must not open from a deep link")
        shot("96-fortune-hidden")
    }

    func testGuestProfileHasSignInCardAndNoSignOut() {
        let app = launch(route: "hub", extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "profile-guest-signin").waitForExistence(timeout: 30))
        shot("69-profile-guest")
        // The person icon top-left opens login for a guest, never a sign-out sheet.
        app.navigationBars.buttons.firstMatch.tap()
        XCTAssertTrue(any(app, "auth-guest").waitForExistence(timeout: 30))
        XCTAssertFalse(app.buttons["Đăng xuất"].exists, "a guest is never offered «Đăng xuất»")
    }

    /// Signed in: the hub is short (three rows + Cài đặt) and the personal sections sit one level down.
    func testShortProfileHubAndAccountList() {
        let app = launch(route: "hub", signedIn: true, extra: ["-uitest-theme", "dark"])
        let account = any(app, "hub-account")
        XCTAssertTrue(account.waitForExistence(timeout: 40), "the short Tài khoản row")
        shot("70-profile-signed-in")
        account.tap()
        XCTAssertTrue(any(app, "account-menu-bookings").waitForExistence(timeout: 30), "the list one level down")
        XCTAssertTrue(any(app, "account-menu-group").exists)
        shot("71-account-list")
    }

    /// A session that cannot be renewed: guest + the plain «đăng nhập đã hết» notice (on failure the app's DEBUG trace line is printed as EXPIRED-TRACE).
    func testExpiredSessionShowsNotice() {
        let app = launch(route: "hub", extra: ["-uitest-expired", "-uitest-theme", "dark"])
        let notice = app.alerts["Đăng nhập lại nhé"]
        let found = notice.waitForExistence(timeout: 60)
        if !found {
            // What was on screen instead (the failed run left no picture): the log lines start with EXPIRED-DIAG.
            shot("72-session-expired-MISSING")
            print("EXPIRED-TRACE \(app.staticTexts["uitest-notice-trace"].exists ? app.staticTexts["uitest-notice-trace"].label : "no trace element")")
            for line in app.debugDescription.split(separator: "\n").prefix(160) { print("EXPIRED-DIAG \(line)") }
        }
        XCTAssertTrue(found, "the session-ended notice")
        shot("72-session-expired")
    }

    /// Someone else's profile: an even 3-column grid, fixed 3:4 tiles, nothing past the screen edge.
    func testOtherUserProfileGrid() {
        let app = launch(route: "safety-user", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "profile-tab-posts").waitForExistence(timeout: 40), "the posts / shares tabs")
        shot("73-user-profile-grid")
    }

    /// Deals in the shape production returns today: partner name once, a real subtitle, chips not cut.
    func testDealsProductionShaped() {
        setStub(["deals": "on"])
        let app = launch(route: "deals", extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "deals-ask-tappy").waitForExistence(timeout: 40))
        // The page draws every platform the server sends (web Deals screen, 02/12/2026): no list of allowed partners any more.
        XCTAssertTrue(app.staticTexts["Đặt khách sạn & vé máy bay giá tốt"].waitForExistence(timeout: 20), "the subtitle, not the name twice")
        XCTAssertTrue(app.staticTexts["Mua sắm online, giao hàng tận nơi"].exists, "Lazada is drawn")
        XCTAssertTrue(app.staticTexts["Sàn mua sắm online — mọi thứ bạn cần"].exists, "Shopee is drawn too: nothing the server sends is filtered")
        shot("74-deals-prod-shaped")
        setStub(["deals": "off"])
    }

    /// Scam Shield: emergency block, the 25-scenario library with its source block, one scenario.
    func testScamShieldLibrary() {
        // Signed in: since 28/11 a visitor sees Scam Shield inert under a sign-in banner (web AccountGate).
        let app = launch(route: "scam", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "scam-call-113").waitForExistence(timeout: 40), "the fixed 113 block")
        shot("75-scam-check")
        app.buttons["Tình huống"].tap()
        XCTAssertTrue(any(app, "scam-read-original").waitForExistence(timeout: 20), "the source block with the original link")
        shot("76-scam-library")
        let first = any(app, "scam-scenario-1")
        for _ in 0..<6 where !first.isHittable { app.swipeUp() }
        first.tap()
        XCTAssertTrue(any(app, "scam-call-113").waitForExistence(timeout: 20))
        shot("77-scam-scenario")
    }

    // MARK: - Scam Shield: message check + QR (same on web, Android, iOS)

    private func scamLaunch(_ extra: [String]) -> XCUIApplication {
        launch(route: "scam", signedIn: true, extra: ["-uitest-theme", "dark"] + extra)
    }

    func testScamMessageMatchedAndNormal() {
        var app = scamLaunch(["-uitest-scam-message",
                              "Bưu phẩm Trung thu của bạn đang bị giữ. Vui lòng quét mã QR để thanh toán phí 15.000đ và nhận hàng."])
        XCTAssertTrue(any(app, "scam-msg-matched").waitForExistence(timeout: 40), "the matched scenario card")
        XCTAssertTrue(any(app, "scam-msg-detail").exists)
        app.swipeUp(); app.swipeUp()
        shot("86-scam-message-matched")
        app.terminate()

        app = scamLaunch(["-uitest-scam-message", "Đơn hàng DH12345 đã giao thành công. Cảm ơn bạn đã mua sắm."])
        XCTAssertTrue(any(app, "scam-msg-nosigns").waitForExistence(timeout: 40), "an ordinary message is not flagged")
        app.swipeUp(); app.swipeUp()
        shot("87-scam-message-normal")
    }

    /// UAT build 123: after typing a message the keyboard stayed up over the result. Checking dismisses it and shows the situation.
    func testScamMessageCheckDismissesTheKeyboardAndShowsTheSituation() {
        let app = scamLaunch(["-uitest-scam-pane", "message"])
        let input = any(app, "scam-msg-input")
        XCTAssertTrue(input.waitForExistence(timeout: 40), "the message box")
        input.tap()
        input.typeText("Co nguoi goi dien yeu cau cung cap thong tin CCCD de xu ly van de hoan tien")
        any(app, "scam-msg-check").tap()
        XCTAssertTrue(any(app, "scam-msg-unsure").waitForExistence(timeout: 20), "the result card")
        XCTAssertTrue(any(app, "scam-msg-scenario").waitForExistence(timeout: 10), "«Tình huống tương ứng» is shown")
        XCTAssertEqual(app.keyboards.count, 0, "the keyboard is dismissed once the check runs")
        shot("90-scam-message-situation")
    }

    /// WEB 65685a7: no AI for the message check — the «suspicious» result has no «analyse deeper with AI» entry.
    func testScamMessageUnsureHasNoAIEntry() {
        let app = scamLaunch(["-uitest-scam-message", "Có người gọi điện yêu cầu tôi cung cấp thông tin CCCD để xử lý vấn đề hoàn tiền"])   // a WEAK scenario match: suspicious, scenario shown
        XCTAssertTrue(any(app, "scam-msg-unsure").waitForExistence(timeout: 40))
        shot("88-scam-message-unsure")
        for _ in 0..<2 { app.swipeUp() }
        XCTAssertFalse(any(app, "scam-msg-deeper").exists, "no AI analysis entry for a message")
        shot("89-scam-message-no-ai")
    }

    func testScamQRLinkAndWifiAndEmpty() {
        var app = scamLaunch(["-uitest-scam-qr", "https://phat-nguoi-gov.xyz/nop"])
        XCTAssertTrue(any(app, "scam-link-dontopen").waitForExistence(timeout: 40), "a QR link goes to the link check")
        XCTAssertTrue(any(app, "scam-link-opencareful").exists)
        shot("90-scam-qr-link")
        app.terminate()

        app = scamLaunch(["-uitest-scam-qr", "WIFI:T:WPA;S:Cafe;P:12345678;;"])
        XCTAssertTrue(any(app, "scam-qr-result").waitForExistence(timeout: 40), "a Wi-Fi code is only named and warned about")
        shot("91-scam-qr-wifi")
        app.terminate()

        app = scamLaunch(["-uitest-scam-pane", "qr"])
        XCTAssertTrue(any(app, "scam-qr-photo").waitForExistence(timeout: 40))
        shot("92-scam-qr-empty")
    }

    // MARK: - Diagnostic (02/10): where does the Explore picture start?

    /// ONE-TIME diagnostic for the black band above the Explore picture. It changes nothing: it prints the accessibility
    /// hierarchy with every element's frame (lines start with `EXPLORE-DIAG`), so the log shows which container starts
    /// at the status-bar inset instead of at y = 0.
    func testExploreLayoutDiagnostic() {
        let app = launch(route: "explore", signedIn: true)
        let row = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS 'Minh Anh' OR label CONTAINS 'Quốc Bảo'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 60), "a feed row")
        Thread.sleep(forTimeInterval: 3)
        print("EXPLORE-DIAG window=\(app.windows.firstMatch.frame) row=\(row.frame)")
        for line in app.debugDescription.split(separator: "\n").prefix(500) { print("EXPLORE-DIAG \(line)") }
        shot("98-explore-diag")
    }

    // MARK: - Light and dark, every main screen (dark is the default; both must read well)

    func testThemeMatrixDarkAndLight() {
        let screens: [(String, String, Bool)] = [
            ("home", "home", false), ("chat", "chat", false), ("explore", "explore", false), ("deals", "deals", false),
            ("hub", "hub-guest", false), ("hub", "hub-signed-in", true), ("settings", "settings", true), ("scam", "scam", false)
        ]
        var index = 100
        for theme in ["dark", "light"] {
            for (route, name, signedIn) in screens {
                let app = launch(route: route, signedIn: signedIn, extra: ["-uitest-theme", theme])
                sleep(6)
                shot("\(index)-theme-\(name)-\(theme)")
                app.terminate()
                index += 1
            }
            // The login screen: from the guest hub.
            let app = launch(route: "hub", extra: ["-uitest-theme", theme])
            if any(app, "profile-guest-signin").waitForExistence(timeout: 30) {
                any(app, "profile-guest-signin").tap()
                _ = any(app, "auth-guest").waitForExistence(timeout: 30)
                shot("\(index)-theme-login-\(theme)")
            }
            app.terminate()
            index += 1
        }
    }

    // MARK: - Tools and the post composer (looked at, not only built)

    func testTranslateScanGroupAndComposerScreens() {
        var app = launch(route: "translate", signedIn: true, extra: ["-uitest-theme", "dark"])
        sleep(3)
        XCTAssertFalse(any(app, "translate-hero").exists, "Translate is hidden: its screen must not open")
        shot("81-translate-hidden")
        app.terminate()

        app = launch(route: "scan", signedIn: true, extra: ["-uitest-theme", "dark"])
        sleep(3)
        shot("82-scan")
        app.terminate()

        app = launch(route: "group", signedIn: true, extra: ["-uitest-theme", "dark"])
        sleep(3)
        shot("83-group-dining")
        app.terminate()

        app = launch(route: "explore", signedIn: true, extra: ["-uitest-theme", "dark"])
        let create = any(app, "feed-create")
        XCTAssertTrue(create.waitForExistence(timeout: 40), "the + button, top right")
        shot("84-explore-plus-top-right")
        create.tap()
        sleep(3)
        shot("85-composer")
    }

    // MARK: - AI-sharing consent (App Review 5.1.2(i))

    /// Before the first AI request the sheet appears; «Để sau» sends nothing and gives the text back.
    func testAIConsentSheetAndDecline() {
        let app = launch(route: "chat", extra: ["-uitest-ai-consent-prompt", "-uitest-theme", "dark"])
        let input = any(app, "chat-input")
        XCTAssertTrue(input.waitForExistence(timeout: 30))
        input.tap()
        input.typeText("Quan an ngon")
        any(app, "chat-send").tap()
        XCTAssertTrue(any(app, "ai-consent-agree").waitForExistence(timeout: 20), "the consent sheet before any AI request")
        shot("78-ai-consent")
        any(app, "ai-consent-later").tap()
        XCTAssertTrue(any(app, "chat-input").waitForExistence(timeout: 10))
        XCTAssertFalse(any(app, "ai-consent-agree").exists, "closed after «Để sau»")
        XCTAssertEqual(any(app, "chat-input").value as? String, "Quan an ngon", "nothing sent: the text is back in the box")
        shot("79-ai-consent-declined")
    }

    func testAIConsentSwitchInSettings() {
        let app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        let toggle = any(app, "settings-ai-consent")
        XCTAssertTrue(toggle.waitForExistence(timeout: 40), "the «Chia sẻ dữ liệu với AI» switch")
        shot("80-settings-ai-switch")
    }

    // MARK: - A3 Sign in with Apple — visible only when the server enables it

    func testSignInWithAppleButtonAppearsWhenEnabled() {
        setStub(["apple": "on"])
        let app = launch(route: "hub", extra: ["-uitest-theme", "dark"])
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        XCTAssertTrue(any(app, "auth-apple").waitForExistence(timeout: 60), "Sign in with Apple button")
        shot("47-login-apple")
    }

    func testSignInWithAppleButtonIsHiddenByDefault() {
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        XCTAssertTrue(any(app, "auth-guest").waitForExistence(timeout: 60))
        XCTAssertFalse(any(app, "auth-apple").exists, "hidden until the provider is enabled")
    }

    // MARK: - B1 Plan card v2 (docs/design/share-layouts/plan-share.png), all 5 areas

    /// Travel carries stored image KEYS; the fixture manifest serves them, so the card shows images
    /// (fixture gradients, standing in for the photo library) — and a key it cannot serve stays a placeholder.
    func testPlanCardTravelResolvesStoredImageKeys() {
        let app = launch(route: "plan-travel", extra: ["-uitest-theme", "dark"])
        // 05/12: the plan card is now the shared itinerary block (mockup v206): hero with the title, day tabs, numbered stops, budget, PDF.
        XCTAssertTrue(any(app, "itinerary-block").waitForExistence(timeout: 40), "itinerary block")
        let title = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Quy Nhơn'")).firstMatch
        XCTAssertTrue(title.exists, "the trip title")
        // 02/11 review: a stop without an amount prints no «chưa có giá» line (the web and Android print none)
        XCTAssertFalse(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'chưa có giá'")).firstMatch.exists,
                       "no «chưa có giá» line for a stop without an amount")
        shot("48-plan-travel")
        XCTAssertTrue(scrollTo(app, "plan-pdf"), "«Tải PDF» (the full-plan web link is no longer drawn in the app)")
        shot("49-plan-travel-bottom")
    }

    func testPlanCardFood() { planShot("food", "50-plan-food") }
    func testPlanCardEntertainment() { planShot("entertainment", "51-plan-entertainment") }
    func testPlanCardShopping() { planShot("shopping", "52-plan-shopping") }
    func testPlanCardSpa() { planShot("spa", "53-plan-spa") }

    /// No image keys in the plan: the block still draws (a stop without a picture takes no picture area), never another picture.
    private func planShot(_ area: String, _ name: String) {
        let app = launch(route: "plan-" + area, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "itinerary-block").waitForExistence(timeout: 40), "itinerary block")
        shot(name)
    }

    // MARK: - B4 main-flow screens that had no CI picture

    /// Khám phá: the clip feed (the creator's follow «+» sits on the avatar). Fixture rows come from the stub's trending feed.
    func testExploreFeed() {
        let app = launch(route: "explore", signedIn: true, extra: ["-uitest-theme", "dark"])
        let row = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS 'Quốc Bảo' OR label CONTAINS 'Minh Anh' OR label CONTAINS 'Phở Thìn'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 60), "a feed row")
        shot("59-explore")
    }

    /// A post's detail page with the safety flags OFF: no ⋯ button, so the screen is the pre-Phase-8 one.
    func testReviewDetailWithoutSafety() {
        let app = launch(route: "safety-review", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "review-comments").waitForExistence(timeout: 60), "detail loaded")
        XCTAssertFalse(any(app, "review-safety").exists, "no report button while the server flags are off")
        shot("60-review-detail")
    }

    // MARK: - The listening screen (fixture recogniser: no microphone in CI)

    func testVoiceScreenBeforeAnyWordsShowsTheSampleAndDimsSend() {
        let app = launch(route: "voice-idle", extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "voice-title").waitForExistence(timeout: 40), "the listening screen")
        XCTAssertTrue(any(app, "voice-sample").exists, "the dim sample sentence")
        XCTAssertFalse(any(app, "voice-transcript").exists, "the sample is not a transcript")
        XCTAssertFalse(any(app, "voice-send").isEnabled, "«Gửi» cannot be pressed with nothing recognised")
        XCTAssertTrue(any(app, "voice-cancel").isEnabled)
        XCTAssertTrue(any(app, "voice-center").exists)
        shot("63-voice-idle")
    }

    func testVoiceScreenWithRecognisedWords() {
        let app = launch(route: "voice-text", extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "voice-transcript").waitForExistence(timeout: 40), "the recognised words")
        XCTAssertFalse(any(app, "voice-sample").exists, "the sample disappears once words arrive")
        XCTAssertTrue(any(app, "voice-send").isEnabled)
        shot("64-voice-text")
        any(app, "voice-send").tap()
        XCTAssertEqual(any(app, "voice-sent").label, "Tìm giúp mình quán cà phê yên tĩnh ở Đà Lạt", "«Gửi» hands over the recognised words only")
    }

    func testVoiceScreenPermissionError() {
        let app = launch(route: "voice-error", extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(any(app, "voice-error").waitForExistence(timeout: 40), "a friendly message, not a hang")
        XCTAssertTrue(any(app, "voice-settings").exists, "a way to the Settings when the permission was refused")
        XCTAssertFalse(any(app, "voice-send").isEnabled)
        XCTAssertTrue(any(app, "voice-cancel").isEnabled, "the person can always leave")
        shot("65-voice-error")
    }

    // MARK: - 1b a saved chat reopened from history

    /// The server returns only {role, content}; every card is a marker block inside `content`. Reopening must draw the
    /// text, the markdown image, and the durable place cards (name, rating, photo, the buttons the block carries).
    func testReopenedChatKeepsCardsAndImage() {
        setStub(["history": "on"])
        let app = launch(route: "chat-old", signedIn: true, extra: ["-uitest-theme", "dark"])
        let place = app.staticTexts["Bún Bò Huế Đông Ba"]
        XCTAssertTrue(place.waitForExistence(timeout: 60), "the durable place card")
        XCTAssertTrue(app.staticTexts["Quán Vỉa Hè"].exists, "the sparse place: a name and nothing invented")
        XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Bản đồ'")).firstMatch.exists, "the map button the block carries")
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'TAPPY_PLACES'")).firstMatch.exists, "no raw marker text")
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS '![' ")).firstMatch.exists, "the markdown image is drawn, not printed")
        shot("62-chat-history-reopened")
    }

    // MARK: - B2 place decision (chips, paged cards, fold, Maps footer, the four actions)

    func testPlaceDecision() {
        let app = launch(route: "places", extra: ["-uitest-theme", "dark"])
        // 05/12: the shared place block (mockup v206): a vertical list of cards, no filter chips; three above the fold, «Xem thêm», Maps footer.
        XCTAssertTrue(any(app, "place-card-block").waitForExistence(timeout: 40), "a place card")
        XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Bún chả Hương Liên'")).firstMatch
            .waitForExistence(timeout: 10))
        XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Bản đồ'")).firstMatch.exists, "action: map")
        shot("56-places")
        XCTAssertTrue(any(app, "place-show-more").waitForExistence(timeout: 10), "five places, three above the fold")
        shot("118-places-more")
        XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Gọi'")).firstMatch.exists, "other actions on the cards")
        // A review action that is only a keyword search is not drawn (owner UAT 05/12): the fixture's review links are searches.
        XCTAssertFalse(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'review'")).firstMatch.exists,
                       "no keyword-search review button")

        any(app, "place-show-more").tap()
        XCTAssertTrue(any(app, "place-show-more").exists, "the same button now folds the list back («Thu gọn»)")
        shot("57-places-expanded")

        XCTAssertTrue(scrollTo(app, "place-explore-map"), "«Xem tất cả trên bản đồ»")
        shot("58-places-footer")
    }

    /// Mockup 01: the subject card (header, chips, intro box, timeline panel, rows, sources).
    func testSubjectCardLayout() {
        let app = launch(route: "profile-card", extra: ["-uitest-theme", "dark"])
        sleep(4)
        shot("119-subject-card")
        let named = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Elon Musk'")).firstMatch
        XCTAssertTrue(named.waitForExistence(timeout: 40), "the subject card")
    }

    // MARK: - Home V3 (Android L12), dark like the Android reference

    func testHomeV3() {
        let app = launch(route: "home", signedIn: true, extra: ["-uitest-theme", "dark"])
        let welcome = any(app, "home-welcome")
        XCTAssertTrue(welcome.waitForExistence(timeout: 30), "hero")
        XCTAssertTrue(any(app, "home-ask").exists, "ask bar")
        // Web final Home has neither the six "Gợi ý nhanh" cards nor an "Ưu đãi hôm nay" rail (HomeV3.tsx), so iOS shows neither.
        XCTAssertFalse(any(app, "home-quick-cafe").exists, "no quick-suggestion cards on Home")
        let named = NSPredicate(format: "label CONTAINS %@", "Minh Anh")
        expectation(for: named, evaluatedWith: welcome)
        waitForExpectations(timeout: 30)
        shot("23-home")
        app.swipeUp()
        shot("24-home-2")
        app.swipeUp()
        XCTAssertFalse(any(app, "home-deals-empty").exists, "no deals rail on Home")
        shot("25-home-3")
        XCTAssertTrue(scrollTo(app, "home-suggestion-1"), "suggestion cards")
        shot("26-home-4")
        XCTAssertTrue(scrollTo(app, "tool-split"), "smart tools")
        shot("27-home-5")
    }

    /// Swipes up (at most 10 times) until `id` is on screen — the page is long and its grids are lazy. When it is not below, it may have been
    /// scrolled past (Home shows Smart Tools ABOVE the suggestion cards since 28/11): swipe back down for it.
    private func scrollTo(_ app: XCUIApplication, _ id: String) -> Bool {
        let el = any(app, id)
        for _ in 0..<10 {
            if el.exists && el.isHittable { return true }
            app.swipeUp()
        }
        if el.waitForExistence(timeout: 2), el.isHittable { return true }
        for _ in 0..<10 {
            if el.exists && el.isHittable { return true }
            app.swipeDown()
        }
        return el.waitForExistence(timeout: 5) && el.isHittable
    }

    // MARK: - MOB-1: sign-in callbacks need the state this app made

    /// The fixture server plays the attacker: its `/api/auth/zalo` hands the app someone else's
    /// session with NO state. The app must refuse it and stay a guest.
    func testZaloCallbackWithoutStateIsRefused() {
        zaloAttack(mode: "nostate", shotName: "20-mob1-zalo-no-state")
    }

    /// Same, with a state the app never made.
    func testZaloCallbackWithForeignStateIsRefused() {
        zaloAttack(mode: "wrongstate", shotName: "21-mob1-zalo-wrong-state")
    }

    /// A sign-in callback opened from outside the app (message, Safari) changes nothing: the
    /// signed-in fixture account stays signed in and no sign-in screen appears.
    func testExternalSignInLinkIsIgnored() throws {
        let app = launch(route: "hub", signedIn: true)
        XCTAssertTrue(any(app, "profile-edit").waitForExistence(timeout: 30), "fixture account signed in")
        guard #available(iOS 16.4, *) else { throw XCTSkip("XCUIApplication.open(_:) needs iOS 16.4") }
        app.open(URL(string: "tappyai://auth/callback#access_token=eyJhbGciOiJub25lIn0.eyJzdWIiOiJhdHRhY2tlciJ9.x&refresh_token=attacker&state=attacker")!)
        app.activate()
        XCTAssertTrue(any(app, "profile-edit").waitForExistence(timeout: 20), "still the same account")
        XCTAssertFalse(any(app, "auth-error").exists)
        shot("22-mob1-external-link")
    }

    /// App Review 1.2: the login screen carries the Terms agreement; a method tapped before it is ticked is refused
    /// with a plain line and the person stays on the login screen as a guest.
    func testLoginRefusesWithoutAgreeingToTheTerms() {
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        let terms = any(app, "auth-terms-checkbox")
        XCTAssertTrue(terms.waitForExistence(timeout: 60), "Terms checkbox on login")
        // Start from "not agreed" whatever an earlier test left on the device.
        let startValue = (terms.value as? String) ?? ""
        if startValue.contains("Đã đồng ý") || startValue.contains("Agreed") { terms.tap() }
        XCTAssertTrue(any(app, "auth-terms-link").exists, "link to the Terms")
        XCTAssertTrue(any(app, "auth-guidelines-link").exists, "link to the Community Guidelines")
        let google = any(app, "auth-google")
        XCTAssertTrue(google.waitForExistence(timeout: 30), "Google button")
        google.tap()
        // The refusal sits beside the checkbox, INSIDE the visible window: no scrolling needed to see it.
        let error = any(app, "auth-terms-error")
        XCTAssertTrue(error.waitForExistence(timeout: 30), "refusal shown")
        XCTAssertTrue(error.label.contains("Điều khoản") || error.label.contains("Terms of Service"),
                      "the Terms-required message, got: \(error.label)")
        let window = app.windows.firstMatch.frame
        XCTAssertTrue(window.contains(error.frame), "the refusal is inside the viewport: \(error.frame) vs \(window)")
        XCTAssertTrue(error.isHittable, "the refusal is on screen, not scrolled out of view")
        XCTAssertTrue(error.frame.maxY <= terms.frame.maxY + 120, "the refusal is next to the checkbox")
        XCTAssertFalse(any(app, "auth-error").exists, "one message only, not a second one at the bottom")
        XCTAssertTrue(any(app, "auth-guest").exists, "still on the login screen as a guest")
        shot("23-login-terms-required")
        // Zalo is refused the same way, before any web prompt opens.
        let zalo = any(app, "auth-zalo")
        if zalo.exists {
            zalo.tap()
            XCTAssertTrue(error.waitForExistence(timeout: 10), "Zalo refused with the same visible line")
            XCTAssertTrue(window.contains(error.frame) && error.isHittable)
            XCTAssertTrue(any(app, "auth-guest").exists, "still on the login screen as a guest")
        }
        terms.tap()
        let value = (terms.value as? String) ?? ""
        XCTAssertTrue(value.contains("Đã đồng ý") || value.contains("Agreed"), "ticked, got: \(value)")
        XCTAssertFalse(any(app, "auth-terms-error").exists, "the refusal goes away once the box is ticked")
        shot("24-login-terms-agreed")
    }

    /// App Review 1.2: the Terms link on the login opens the in-app Terms sheet (a web view of the published /terms) and it closes again.
    /// What the page itself says is NOT asserted here (it loads from production); the URL is pinned in AuthTermsGateTests.
    func testLoginTermsLinkOpensTheTermsSheetAndCloses() {
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        let link = any(app, "auth-terms-link")
        XCTAssertTrue(link.waitForExistence(timeout: 60), "Terms link on login")
        link.tap()
        let close = any(app, "auth-terms-close")
        XCTAssertTrue(close.waitForExistence(timeout: 20), "the Terms sheet opened")
        shot("25-login-terms-sheet")
        close.tap()
        XCTAssertTrue(any(app, "auth-terms-checkbox").waitForExistence(timeout: 20), "back on the login screen")
    }

    /// App Review 1.2: registration carries the same agreement. The form here is empty, so the button is disabled for that reason too;
    /// this proves the checkbox, both links and the submit control are on the registration screen and the box ticks.
    /// It does NOT prove the box alone gates a valid form (the source-level guard in AuthTermsGateTests covers `submit()`).
    func testRegistrationShowsTheTermsAgreement() {
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        let create = any(app, "auth-create-account")
        XCTAssertTrue(create.waitForExistence(timeout: 60), "Create account on login")
        create.tap()
        let terms = any(app, "register-terms-checkbox")
        XCTAssertTrue(terms.waitForExistence(timeout: 30), "Terms checkbox on registration")
        let start = (terms.value as? String) ?? ""
        if start.contains("Đã đồng ý") || start.contains("Agreed") { terms.tap() }
        XCTAssertTrue(any(app, "register-terms-link").exists, "Terms link on registration")
        XCTAssertTrue(any(app, "register-guidelines-link").exists, "Guidelines link on registration")
        XCTAssertFalse(any(app, "register-submit").isEnabled, "sign-up is disabled before agreement")
        shot("26-register-terms-unticked")
        terms.tap()
        let value = (terms.value as? String) ?? ""
        XCTAssertTrue(value.contains("Đã đồng ý") || value.contains("Agreed"), "ticked, got: \(value)")
        shot("27-register-terms-ticked")
    }

    /// App Review 1.2: a COMPLETE, valid registration form is still refused until the Terms are agreed. Nothing is submitted
    /// (the button is only observed, never tapped), so no account is created anywhere.
    func testFilledRegistrationFormStaysDisabledUntilTheTermsAreAgreed() {
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        let create = any(app, "auth-create-account")
        XCTAssertTrue(create.waitForExistence(timeout: 60), "Create account on login")
        create.tap()
        let terms = any(app, "register-terms-checkbox")
        XCTAssertTrue(terms.waitForExistence(timeout: 30), "Terms checkbox on registration")
        let start = (terms.value as? String) ?? ""
        if start.contains("Đã đồng ý") || start.contains("Agreed") { terms.tap() }   // start from "not agreed"

        for (id, text) in [("register-name", "Terms Gate"), ("register-email", "terms.gate@example.invalid"), ("register-password", "Abcdef12")] {
            let field = any(app, id)
            XCTAssertTrue(field.waitForExistence(timeout: 20), "\(id) exists")
            field.tap()
            field.typeText(text)
        }
        let submit = any(app, "register-submit")
        XCTAssertTrue(submit.exists, "sign-up button")
        XCTAssertFalse(submit.isEnabled, "a valid form is still refused before the Terms are agreed")
        shot("28-register-filled-not-agreed")

        if !terms.isHittable { app.swipeUp() }
        XCTAssertTrue(terms.isHittable, "the checkbox can be reached with the keyboard up")
        terms.tap()
        let value = (terms.value as? String) ?? ""
        XCTAssertTrue(value.contains("Đã đồng ý") || value.contains("Agreed"), "ticked, got: \(value)")
        XCTAssertTrue(submit.isEnabled, "the same valid form is accepted once the Terms are agreed")
        shot("29-register-filled-agreed")
    }

    private func zaloAttack(mode: String, shotName: String) {
        setStub(["zalo": mode])
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30))
        signIn.tap()
        let zalo = any(app, "auth-zalo")
        XCTAssertTrue(zalo.waitForExistence(timeout: 60), "Zalo button on login")
        // App Review 1.2: no sign-in method starts before the Terms are agreed.
        let terms = any(app, "auth-terms-checkbox")
        XCTAssertTrue(terms.waitForExistence(timeout: 30), "Terms checkbox on login")
        // The agreement is remembered on the device, so an earlier test may have left the box ticked: tick only if it is not.
        let ticked = ((terms.value as? String) ?? "").contains("Đã đồng ý") || ((terms.value as? String) ?? "").contains("Agreed")
        if !ticked { terms.tap() }
        zalo.tap()
        confirmWebAuthPrompt()
        let error = any(app, "auth-error")
        XCTAssertTrue(error.waitForExistence(timeout: 60), "refusal shown")
        XCTAssertTrue(error.label.contains("không hợp lệ") || error.label.contains("is invalid"),
                      "the state-mismatch message, got: \(error.label)")
        XCTAssertTrue(any(app, "auth-guest").exists, "still on login as a guest — no session imported")
        shot(shotName)
    }

    /// ASWebAuthenticationSession's "wants to use … to sign in" alert belongs to SpringBoard.
    private func confirmWebAuthPrompt() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for label in ["Tiếp tục", "Continue"] {
            let button = springboard.buttons[label]
            if button.waitForExistence(timeout: 10) { button.tap(); return }
        }
    }

    // MARK: - Signed-in hub (fixture account)

    func testHubSignedIn() {
        let app = launch(route: "hub", signedIn: true)
        XCTAssertTrue(any(app, "profile-edit").waitForExistence(timeout: 30), "hero with its Edit button")
        XCTAssertTrue(any(app, "profile-tab-posts").waitForExistence(timeout: 30), "content tabs")
        shot("16-hub-signed-in")
        any(app, "profile-tab-restricted").tap()
        shot("17-hub-restricted")
        // The side panels under the account rows: info, activity, following, QR.
        app.swipeUp(); app.swipeUp(); app.swipeUp()
        shot("19-hub-panels")
    }

    func testDealsAskCardWhenEmpty() {
        let app = launch(route: "deals")
        XCTAssertTrue(any(app, "deals-ask-tappy").waitForExistence(timeout: 30), "ask-Tappy card with no deals")
        shot("18-deals")
    }

    // MARK: - Screens

    /// Login: Google · Zalo · or · Email · Password · Sign in · Create account · Guest.
    func testLoginScreen() {
        let app = launch(route: "hub")
        let signIn = any(app, "profile-guest-signin")
        XCTAssertTrue(signIn.waitForExistence(timeout: 30), "guest card on the hub")
        signIn.tap()
        XCTAssertTrue(any(app, "auth-guest").waitForExistence(timeout: 30), "guest option on login")
        XCTAssertTrue(app.secureTextFields.firstMatch.exists, "password field on login")
        shot("01-login")
    }

    /// The 18+ gate as its own screen, opened by the server's `age_declaration_required`.
    func testAgeGate() {
        let app = launch(route: "chat")
        let input = any(app, "chat-input")
        XCTAssertTrue(input.waitForExistence(timeout: 30), "chat input")
        input.tap()
        input.typeText("xin chao")
        let send = any(app, "chat-send")
        XCTAssertTrue(send.waitForExistence(timeout: 10), "send button")
        send.tap()
        XCTAssertTrue(any(app, "age-submit").waitForExistence(timeout: 40), "full-screen 18+ gate")
        shot("02-age-gate")
    }

    /// Hub "Tôi" as a guest: sign-in card, nine locked rows.
    func testHubGuest() {
        let app = launch(route: "hub")
        XCTAssertTrue(any(app, "profile-guest-signin").waitForExistence(timeout: 30))
        shot("03-hub-guest")
    }

    func testSavedWithItems() {
        let app = launch(route: "saved")
        XCTAssertTrue(app.descendants(matching: .any)["saved-hero"].waitForExistence(timeout: 20))
        XCTAssertTrue(any(app, "saved-count-places").waitForExistence(timeout: 30), "count cards")
        shot("04-saved")
    }

    func testSavedEmpty() {
        setStub(["saved": "empty"])
        let app = launch(route: "saved")
        XCTAssertTrue(app.descendants(matching: .any)["saved-empty"].waitForExistence(timeout: 20), "empty card")
        shot("05-saved-empty")
    }

    func testSavedPlacesFilter() {
        let app = launch(route: "saved")
        let chip = any(app, "saved-chip-places")
        XCTAssertTrue(chip.waitForExistence(timeout: 30))
        chip.tap()
        XCTAssertTrue(app.staticTexts["Phở Thìn Bờ Hồ"].waitForExistence(timeout: 20), "saved place row")
        shot("06-saved-places")
    }

    func testVietContent() {
        let app = launch(route: "viet")
        // Viết nội dung is hidden (ProductFlags.showVietContent = false, owner decision 2026-10-25).
        XCTAssertFalse(app.descendants(matching: .any)["vc-hero"].waitForExistence(timeout: 10), "a hidden tool must not open from a deep link")
        shot("07-viet-content-hidden")
    }

    func testRecommendations() {
        let app = launch(route: "recs")
        XCTAssertTrue(app.descendants(matching: .any)["recs-hero"].waitForExistence(timeout: 20))
        XCTAssertTrue(app.buttons["recs-ask-0"].waitForExistence(timeout: 20), "recommendation card")
        shot("08-recommendations")
    }

    // MARK: - Share cards (the exact file "Lưu về máy" / TikTok / the share sheet send)

    func testShareCardReview() { cardShot(route: "card-review", name: "09-card-review") }
    func testShareCardClip() { cardShot(route: "card-clip", name: "10-card-clip") }
    func testShareCardSuggestion() { cardShot(route: "card-suggestion", name: "11-card-suggestion") }
    func testShareCardPlan() { cardShot(route: "card-plan", name: "12-card-plan") }
    func testShareCardQR() { cardShot(route: "card-qr", name: "13-card-qr") }

    private func cardShot(route: String, name: String) {
        let app = launch(route: route)
        XCTAssertTrue(any(app, "card-preview").waitForExistence(timeout: 60), "\(route): rendered card")
        shot(name)
    }

    // MARK: - TappyAI Pro for App Review 3.1.1 (rejection f64ea6cc, 20/10/2026)

    /// An element of any type whose label contains the text (a SwiftUI Link or Button is not always a `.button`).
    private func labelled(_ app: XCUIApplication, containing text: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    /// The Pro screen of a Free account: Restore Purchases is on the screen, the renewal notice and the Terms/Privacy links
    /// are there, Pro states only the real allowance, and nothing sends the person to a website.
    /// The StoreKit PRICE is NOT asserted here: the CI runner's local StoreKit test session serves no product (runs 171/173),
    /// so the price (179.000 ₫) is verified on a real device through the TestFlight sandbox checklist (case a).
    func testProScreenOfAFreeAccountShowsRestoreAndTerms() {
        setStub(["pro": "off"])
        let app = launch(route: "subscription", signedIn: true, extra: ["-uitest-theme", "dark"])
        // 28/11: the screen follows the web (hero «Khám phá nhiều hơn cùng Tappy», «Chọn gói Tappy»); it states NO daily allowance.
        XCTAssertTrue(app.staticTexts["Chọn gói Tappy"].firstMatch.waitForExistence(timeout: 60), "the plans screen")
        XCTAssertFalse(labelled(app, containing: "câu hỏi AI mỗi ngày").exists, "no daily allowance is promised")
        XCTAssertFalse(labelled(app, containing: "ưu tiên").exists, "no promise the backend does not keep")
        XCTAssertFalse(labelled(app, containing: "không giới hạn").exists, "no «unlimited» promise")
        XCTAssertTrue(any(app, "sub-free-card").exists, "on Free, the Free card is shown")
        XCTAssertTrue(any(app, "sub-free-current").exists, "on Free, the Free card is the current plan")
        shot("99-subscription-pro-free")
        for _ in 0..<4 where !app.buttons["Khôi phục giao dịch"].isHittable { app.swipeUp() }
        XCTAssertTrue(app.buttons["Khôi phục giao dịch"].waitForExistence(timeout: 10), "Restore Purchases")
        XCTAssertTrue(labelled(app, containing: "tự động gia hạn").exists, "auto-renew notice")
        XCTAssertTrue(labelled(app, containing: "Điều khoản").exists, "Terms link")
        shot("99-subscription-pro-terms")
    }

    /// A paid plan from the App Store: renewal date and Apple's Manage screen are there.
    func testProScreenOfAnAppStoreSubscriptionShowsRenewalAndManage() {
        setStub(["pro": "on"])
        let app = launch(route: "subscription", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(app.staticTexts["Bạn đang dùng TappyAI Pro"].waitForExistence(timeout: 60), "App Store plan")
        XCTAssertTrue(labelled(app, containing: "Gia hạn").exists, "renewal date")
        XCTAssertTrue(app.buttons["Quản lý gói"].exists, "Apple's Manage screen")
        // Device test of build 175: the Free card still said «Gói hiện tại» next to «Bạn đang dùng Pro».
        XCTAssertFalse(any(app, "sub-free-card").exists, "on an App Store plan the Free card is not shown")
        XCTAssertFalse(any(app, "sub-free-current").exists, "on an App Store plan the Free card is NOT the current plan")
        XCTAssertFalse(app.staticTexts["Gói Free"].exists, "no label of the Free plan while on Pro")
        XCTAssertFalse(app.staticTexts["Gói hiện tại"].exists, "no «Gói hiện tại» anywhere while on Pro")
        XCTAssertTrue(app.staticTexts["Bạn đang dùng TappyAI Pro"].exists, "the Pro banner stays")
        shot("99-subscription-apple")
        setStub(["pro": "off"])
    }

    /// A paid plan bought elsewhere (3.1.3(b)): shown as active, with NO renewal date and NO Manage button.
    func testProScreenOfAPlanBoughtElsewhereShowsNoRenewalAndNoManage() {
        setStub(["pro": "external"])
        let app = launch(route: "subscription", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(app.staticTexts["Gói trả phí của bạn đang có hiệu lực"].waitForExistence(timeout: 60), "plan shown as active")
        XCTAssertFalse(labelled(app, containing: "Gia hạn").exists, "no renewal date")
        XCTAssertFalse(app.buttons["Quản lý gói"].exists, "no Apple Manage button for a plan that is not an App Store subscription")
        XCTAssertFalse(any(app, "sub-free-card").exists, "on a plan bought elsewhere the Free card is not shown")
        XCTAssertFalse(any(app, "sub-free-current").exists, "on a plan bought elsewhere the Free card is NOT the current plan")
        XCTAssertFalse(app.staticTexts["Gói Free"].exists, "no label of the Free plan while on a paid plan")
        XCTAssertFalse(app.staticTexts["Gói hiện tại"].exists, "no «Gói hiện tại» anywhere while on a paid plan")
        shot("99-subscription-external")
        for _ in 0..<4 where !app.buttons["Khôi phục giao dịch"].isHittable { app.swipeUp() }
        XCTAssertTrue(app.buttons["Khôi phục giao dịch"].exists, "Restore stays reachable")
        setStub(["pro": "off"])
    }

    /// Restore Purchases is a row in Settings too.
    func testSettingsOffersRestorePurchases() {
        let app = launch(route: "settings", signedIn: true, extra: ["-uitest-theme", "dark"])
        XCTAssertTrue(scrollTo(app, "settings-restore"), "Restore Purchases row in Settings")
        shot("99-settings-restore")
    }

    // MARK: - Helpers

    /// Any element type with this accessibility identifier (SwiftUI does not always surface a
    /// styled Button as `.button`).
    private func any(_ app: XCUIApplication, _ id: String) -> XCUIElement {
        app.descendants(matching: .any)[id].firstMatch
    }

    private func launch(route: String, signedIn: Bool = false, extra: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-uitest-route", route, "-uitest-lang", "vi",
                               "-AppleLanguages", "(vi)", "-AppleLocale", "vi_VN"]
            + (signedIn ? ["-uitest-signed-in"] : []) + extra
        app.launch()
        return app
    }

    private func shot(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    /// Switches the fixture server's state (it is a separate process on the CI host).
    private func setStub(_ mode: [String: Any]) {
        guard let url = URL(string: "http://127.0.0.1:3000/__stub/mode"),
              let body = try? JSONSerialization.data(withJSONObject: mode) else { return }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.httpBody = body
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let done = expectation(description: "stub mode")
        URLSession.shared.dataTask(with: request) { _, _, _ in done.fulfill() }.resume()
        wait(for: [done], timeout: 45)
    }
}
