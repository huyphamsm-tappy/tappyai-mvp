# Bàn giao iOS cho phiên sau — 03/12/2026 (TestFlight 381 vừa build)

## 0B. CẬP NHẬT TỐI 03/12 (mới hơn 0A) — HEAD 632a6a5, CI xanh (run 47116060690, chạy lại lần 3 vì 2 lần đầu bị huỷ ở phút 15, lỗi máy chạy)
Làm thêm sau cab4114 (CHƯA build, CHƯA nộp Apple, CHƯA xem trên iPhone thật; ảnh CI dữ liệu giả đã xem): (1) thẻ nhân vật theo mockup 01 — ảnh/ô chữ cái, tên + dấu tích, ô thông tin ngắn, hộp giới thiệu, khung "Dòng thời gian nổi bật", hàng, nguồn (`PresentationRules.profileLayout` + test); (2) danh sách địa điểm/khách sạn dọc theo mockup 05 — ảnh trái hoặc ô "Chưa có ảnh", sao+điểm, huy hiệu đang mở/đóng, địa chỉ, giờ, giá, nút (nút đặt tô xanh), "Xem thêm N chỗ", "Xem tất cả trên bản đồ"; (3) lịch trình theo ngày: tiêu đề + điểm đến/số ngày, ô biểu tượng theo loại điểm (CHƯA có ảnh CI cho phần này); (4) route `/notifications` và `/profile/notifications` → hộp thư thông báo (`DeepLinkTarget.notificationsInbox`, test; bài test cũ "→ tab profile" đã đổi có chủ đích). KHÔNG làm vì không có dữ liệu/chức năng: "Gợi ý ngày", thanh So sánh/Lưu/Chia sẻ, "Bộ lọc". Test giao diện còn đỏ sẵn từ trước: `testExpiredSessionShowsNotice` (các run [shots] cũ dc9fe43, 700e10e cũng đỏ). Bẫy CI: tên ảnh chụp phải dạng `NN-tên` (số trước) mới được xuất; identifier trên container ghi đè con. Push iPhone: ĐÃ CHẠY (banner hiện, gốc lỗi 2 biến Vercel, web sửa) — bấm thông báo mở hộp thư cần bản build có route mới; web chờ iOS báo để đổi link thành "/notifications".

## 0A. TRẠNG THÁI CUỐI NGÀY 03/12 (đọc sau 0B; đọc trước mục 0)
HEAD **cab4114** (đã push, CI iOS xanh); TestFlight mới nhất vẫn **381 = f7e4f8a**; bản sau 381 CHƯA build (anh Huy sẽ quyết sau khi nhận báo cáo). CHƯA nộp Apple.
Sau 381 đã làm (tất cả có test, CI xanh, CHƯA xem trên iPhone thật): dòng thời gian từ gạch đầu dòng mở bằng năm; mục gập mở khi ≥3 tiêu đề cấp 2 (mặc định mở, `foldable: true` suốt đời câu trả lời để không đổi hình dạng view lúc kết thúc); gửi `x-tappy-caps: card,profiles` + thẻ người vẽ các point có năm thành dòng thời gian; lưu/đọc lại `tappy.presentation.v1` trong `message.media`; log `media=` lúc lưu/mở lại; test đo tốc độ parser ổn định (tính lại 3 lần); test hình dạng thẻ quán lưu.
Sự thật đã xác nhận với phiên web (chạy thật production): mọi cờ CONSULT_* BẬT; câu Cao Bằng/Elon server chỉ gửi gallery + subject_images + [TAPPY_MEDIA]; web ff2f59c (14:18 VN) sửa domain khách sạn (travel) + thêm khối profiles khi có cap `profiles`; web #415 lưu presentation; kế hoạch nhiều ngày KHÔNG server dựng (luật kiến trúc) — chưa có; câu thân mật không địa danh (resort Phú Yên) vẫn có thể 0 thẻ — web điều tra. Bản sửa "bộ đọc thẻ quán" của em là SAI (đã gỡ; bộ đọc lỏng có từ trước, test hình dạng stored xanh).
Mất ảnh lịch sử: nguyên nhân khả dĩ = khối trình bày (gallery/thẻ người/nút đặt qua đối tác) trước đây KHÔNG lưu (nay lưu, chỉ cuộc MỚI); CHƯA xác nhận trên máy. Cần bản mới + cuộc chat mới + Copy Diagnostics (`media=`).
Push iPhone: server (web fcm.ts) chỉ Android, thiếu khối apns; gửi thử tới anh Huy FCM failed=1; notification_subscriptions UNIQUE(user_id,provider) nên iPhone/Android đè token nhau; anh Huy cần cho TappyAI quyền thông báo trên iPhone rồi bật lại công tắc trong app; web đề nghị thêm cột platform + khối apns (chờ anh duyệt).
Chưa làm / chờ: thẻ lịch trình theo ngày (chờ web present_plan), danh sách khách sạn có giá đầy đủ như mockup (dữ liệu web), xem mockup trên iPhone thật.

## 0. ĐỌC TRƯỚC — hai việc anh Huy đang bực (03/12, sau khi thử bản 381 trên iPhone)
1. **Layout/bố cục chưa giống mockup (`D:\redesign\ios mockup\`).** Anh thử 381: "chưa giống được 1 chút". THẬT: từ tối 02/12 đến 03/12 chỉ làm bảo mật (cửa link/ảnh), nhãn, chip, sửa phiên khách đè tài khoản, chính sách ảnh/clip, câu từ chối kiểm duyệt. KHÔNG làm lại layout theo mockup. 5 bước layout (26–27/11) chỉ được kiểm bằng ảnh CI dùng dữ liệu giả của `ui_stub_server.py`, CHƯA từng kiểm trên iPhone với câu trả lời thật. SUY LUẬN: production có thể không phát khối cấu trúc (CONSULT_PRESENT_BLOCKS mặc định TẮT trong mã) nên iPhone chỉ vẽ chữ. Việc cần làm: lấy 2–3 ảnh iPhone bản 381 (câu hỏi quán ăn/lịch trình/so sánh) + so với mockup + nút phải theo ĐÚNG dữ liệu công cụ trả (actions/reasons/blocks); chỗ server không gửi khối thì dựng từ markdown/chữ. Mỗi sửa có test, không vá từng ca.
2. **Mất ảnh khi thoát app rồi mở lại lịch sử chat.** Mã đã đọc (03/12): iOS có lưu `storedMedia` (doc_media, subject_images, places) gửi lại mỗi lần lưu, đọc lại qua `Conversation.ConversationMessage.chatMessage`, và web `PUT/GET /api/conversations` giữ `media` (kiểm lại URL https). Test có trong `ChatHistoryPicturesTests`. Mã ĐỌC ĐÚNG trên giấy nhưng KHÔNG có bằng chứng trên máy thật. Chưa tìm ra nguyên nhân. Cần: anh tái hiện rồi Copy Diagnostics (dòng `chat save ... pictureRefs=` và `chat history loaded ... pictures= withLink=`), hoặc kiểm DB. Nghi ngờ chưa kiểm: server bỏ URL không an toàn; ảnh trong chữ trả lời (markdown) bị cửa `safeModelImageURL` chặn khi vẽ lại; khách (chưa đăng nhập) thì không lưu (`persistConversation` chỉ chạy khi đã đăng nhập).
   **CẬP NHẬT (phiên web đọc Vercel Production, ĐÃ KIỂM):** CONSULT_PRESENT_BLOCKS=1, PERSON_MODEL=1, ONE_BRAIN_MEDIA=1, PLAN_V2=1 đều BẬT. Nhưng khối `tappy.presentation.v1` do MÔ HÌNH tự khai qua công cụ `present_blocks` (declare.ts) — câu nào mô hình không gọi thì không có khối, iOS chỉ nhận chữ. Tên kind phía web (doc_media, places, presentation, subject_images, research, safety...) KHỚP với `DataStreamLineParser.frame(forAnnotation:)` trên giấy. Chưa rõ trên máy thật: (a) mô hình có gọi present_blocks không, (b) khối có tới iPhone nhưng parse rơi. Cách kiểm: Copy Diagnostics ngay sau một câu so sánh/lịch trình trên 381 (có đếm frame) hoặc ảnh chụp.
   ĐÃ KIỂM (mã): mọi ảnh gửi lên từ iOS đều được vẽ lại thành JPEG thật và khai `image/jpeg` (thư viện, camera, Files) — khớp kiểm byte `ATTACHMENT_BYTE_CHECK=1` mới của web.
3. Phiên mới trước đó báo "bản 381" bằng thông tin 27/11 vì bàn giao này không có mục 0. Đừng tin HANDOFF 27/11 về trạng thái layout.

Người dùng: anh Huy (chủ sản phẩm, không phải lập trình viên). Mọi chữ anh đọc: TIẾNG VIỆT, ngắn, thật thà, gắn nhãn ĐÃ KIỂM / SUY LUẬN / CHƯA KIỂM. Gọi anh là "anh", mình là "em".

## 1. Trạng thái một câu
Cây `D:\TappyAI-wt\wt-ios-messenger`, nhánh `ios/layout-buoc5-20261126`, HEAD **f7e4f8a** (đã push, CI push xanh hoàn toàn, run 47025973796). Anh Huy bảo "build đi" lúc 03/12: workflow_dispatch **run 47027942961 = TestFlight build 381** (1.1.0) từ f7e4f8a. Lúc viết file này: job "Archive + upload" đã Export + upload lên App Store Connect thành công và đang "Wait for App Store Connect processing"; job "Build + TappyAITests" của chính run này báo **đỏ ở bước Test (TappyAITests)** (15 phút) — nguyên nhân CHƯA BIẾT (log chưa tải được khi run còn chạy), cùng commit f7e4f8a đã xanh ở run push. Nghi: test đo thời gian chập chờn (ChatParserStressTests từng đỏ 0,65s vs 0,5s). Việc đầu tiên: đọc log (`gh run view 47027942961 --log-failed`) và nói thật với anh.
**CHƯA nộp Apple. CHỈ nộp khi anh Huy nói thẳng.** Không push trong lúc TestFlight đang xử lý (push làm huỷ run cùng nhánh).

**CẬP NHẬT cuối phiên (ĐÃ KIỂM từ log):** run 47027942961 kết thúc: job "Archive + upload to TestFlight" = **success** (bản 381 đã tải lên và Apple xử lý xong), job "Build + TappyAITests" = failure vì **đúng một test đo thời gian**: `ChatParserStressTests.testNoPrefixOfARealisticBiographyIsSlowToParse` (ChatParserStressTests.swift:68), không phải lỗi mã. Đây là test chập chờn đã thấy trước đó; cùng commit f7e4f8a đã xanh ở run push 47025973796. Việc cần làm sau: làm test này ổn định (nới ngưỡng/đo trung vị, có lý do) — KHÔNG làm yếu assertion mà không có chứng minh; nói thật với anh.

## 2. Luật làm việc (anh dặn, còn hiệu lực)
- Không Mac: mọi kiểm tra qua GitHub Actions `ios.yml`. Chạy git/gh iOS bằng `cd /d/TappyAI-wt/wt-ios-messenger` (cwd phiên có thể là cây khác).
- Push thay đổi dưới `ios/` → build + test đơn vị. Test giao diện (chụp ảnh) chỉ chạy khi `workflow_dispatch` hoặc commit có `[shots]`. `workflow_dispatch` còn Archive + upload TestFlight (số bản = run_number của workflow). Commit rỗng KHÔNG kích CI; run bị kẹt "queued" thì đẩy một thay đổi thật nhỏ dưới `ios/`.
- Chỉ build TestFlight khi anh nói. Không nộp Apple khi anh chưa nói thẳng.
- Không vá từng case: sửa chung, mỗi sửa có test. "Làm xong hết rồi mới báo một lần" (anh ghét báo vụn). Không xin anh gửi lại ảnh anh đã gửi (ảnh nằm ở `C:\Users\Admin\.claude\uploads\20676b3d-da99-4eca-ae3d-724e6f271cce\`).
- CLAUDE.md: sửa mã CHỈ bằng Edit/Write (không heredoc/sed -i/python -c cho mã nguồn), file LF. Edit cần Read file trước.
- Mỗi lần chờ CI dùng vòng `until gh run view <id> --json status ...` chạy nền, đúng run id (tra bằng `gh run list --limit 8 --json databaseId,headSha,name`), không đoán run gần nhất.
- Đồng bộ với phiên Android (`local_1d9d11f7-f8b5-4705-807a-bf54d8de02bb`) và web (`local_641efcb0-c2d2-493e-9307-8bc056a4eca6`) qua `mcp__ccd_session_mgmt__send_message` (nạp bằng ToolSearch `select:` trước). Bảng đồng bộ: `D:\TappyAI-review-artifacts\deploy\DONG-BO-IOS-ANDROID.md` (mục "03/12 sáng" và "03/12 trưa" đã ghi).

## 3. Đã làm trong phiên 02–03/12 (tất cả đã push; CI xanh ở f7e4f8a)
1. Lý do xếp hạng dịch theo `attribute`+`params` (`Features/Chat/Model/ReasonText.swift`), cả văn bản chia sẻ (`Core/Share/SharePlacesView.swift`). Test `ReasonTextTests`.
2. Nút thẻ quán: chip 12pt + icon theo loại (`PlaceActionStyle`), nút maps tô màu; nhãn tìm review rút thành **"Link review"** (EN "Review link", khoá `place.action.reviewSearchOn`); clip TikTok/YouTube (attributed) giữ "Review trên %@". Ảnh CI: thẻ còn 2 hàng (trước 3).
3. Dấu "+" theo dõi trên avatar (`ReviewPostView`), đổi thành tick xanh khi server trả `following=true` (`followedAuthors` ở `ReviewsFeedViewModel` + `ReviewDetailViewModel`). Test `FollowTickTests`.
4. Mũi tên nhảy trong chat nhỏ 30pt, mờ, vùng bấm 44pt.
5. Bài bị từ chối hiện câu server (`invalid_media`).
6. **Bảo mật** (sau rà soát chỉ-đọc): `safeImageURL` (https + host công khai, có dấu chấm, cấm .lan/.home/.corp) cho MỌI ảnh app tự tải (AsyncImage, avatar, thẻ chia sẻ, ảnh PDF kế hoạch); `safeModelImageURL` cho ảnh markdown do AI viết (cấm fragment, ≤400 ký tự, query CHỈ trên gstatic/googleusercontent/ggpht/unsplash/wikimedia — cùng Android); link `sourceUrl`, link kế hoạch, link dịch vụ qua `safeWebURL`. Ảnh khối có cấu trúc (thẻ mua sắm, doc_media) đi `isSafeHttpsUrl`/`safeImageURL`, vẫn hiện ảnh có query. Test `SafeImageURLTests`.
7. **Lỗi thật đã sửa:** lúc khởi động `AuthRepository.reconcileOnLaunch` để phiên KHÁCH còn trong SDK đè phiên tài khoản và xoá thông báo hết phiên → nay dùng `adoptAnonymousSession` (không bao giờ đè tài khoản). Test giao diện `testExpiredSessionShowsNotice` hết đỏ. Test `GuestNeverOverridesAccountTests`.
8. Web 03/12 (phiên web nhờ): `Features/Reviews/Model/ReviewMediaPolicy.swift` — chỉ gửi ảnh bìa thuộc kho của mình hoặc poster YouTube (i.ytimg.com, img.youtube.com); YouTube nhận theo host; link thiếu `https://` được thêm; `/api/explore/process` không gửi ảnh ngoài kho. Test `ReviewMediaPolicyTests`.
9. Kiểm duyệt tự động của web (422 `content_blocked`, 429 `moderation_locked`, 503 `moderation_unavailable`): `Core/ErrorHandling/ServerSentence.swift` + `APIClient.mapHTTP` giữ câu server dưới dạng `.validation`; hiện ở bình luận (feed + chi tiết), tên nhóm/ảnh nhóm (`GroupErrorMessages`), hồ sơ (lưu, ảnh đại diện, ảnh bìa), tải ảnh bài, đăng bài. Test `ServerSentenceTests`.
10. Đã báo phiên Android + phiên web (đã trả lời đủ). iOS không gọi `/api/shared-results` (chia sẻ chống lừa đảo dùng `/api/scam-shield/share`, chỉ có 422 `not_shareable`, iOS hiện lỗi chung — chưa đổi).

## 4. Việc còn lại (theo thứ tự)
1. **Run 47027942961:** đọc log bước Test; nếu chỉ là test đo thời gian chập chờn → `gh run rerun --failed` hoặc nói thật với anh. Chờ "Wait for App Store Connect processing" xong, báo anh **bản 381 đã sẵn sàng trên TestFlight** (bản 1.1.0). Bản 381 chứa mọi thay đổi ở mục 3.
2. **Anh thử trên iPhone bản 381 rồi gửi ảnh/lỗi:** (a) hộp thông báo hết phiên; (b) hàng nút thẻ quán + nhãn "Link review"; (c) dấu "+"/tick theo dõi; (d) PDF báo cáo (iOS chưa từng xem PDF thật; nhãn loại báo cáo trên PDF còn chung chung vì iOS chưa có thông tin độ sâu); (e) **ảnh/thẻ mất khỏi lịch sử chat** — cần tài khoản Pro, bản mới, bấm Copy Diagnostics rồi gửi (chưa điều tra lại).
3. Chưa làm, rủi ro thấp: cổng link chỉ kiểm chuỗi (tên miền trỏ IP nội bộ vẫn lọt; ảnh app tải chỉ qua https nên mạng nhà không có chứng chỉ hợp lệ → rủi ro gần như không); token không gửi theo chuyển hướng khác host là SUY LUẬN theo tài liệu Apple (chưa kiểm); iOS hiện lỗi chung khi scam-share bị 422.
4. Cổng 18+ toàn app: iOS có, Android không → CHỜ ANH HUY chốt.
5. Cổng web "Regression Gate" từng đỏ vì máy CI hết bộ nhớ (`JavaScript heap out of memory`) — không phải lỗi iOS; không việc của phiên iOS.
6. Nộp Apple: chỉ khi anh nói thẳng.

## 5. Bẫy đã gặp
- Edit báo "File has not been read yet" → Read trước.
- `snake_case` làm mất `contentType`, escape dấu `/`, ids thông báo (xem handoff 02/12 `HANDOFF-20261202-ios-uat-sau-351-chua-nop-apple.md`).
- Chỉ log run xong mới tải được (`--log-failed` báo "still in progress" khi run còn chạy dù một job đã đỏ).
- Ảnh CI tải bằng `gh run download <id> -n ios-screenshots -D <thư mục>` (chỉ khi commit có `[shots]` hoặc dispatch). Git Bash `/tmp` ≠ đường dẫn Python Windows (`cygpath -m`).
- Thư mục scratch có venv pymupdf+pillow để render PDF (anh đã duyệt cài, không thuộc dự án).
- Test `ChatParserStressTests` đo thời gian có thể chập chờn trên CI (0,65s vs 0,5s).

## 6. File liên quan
- Bàn giao cũ: `docs/handoff/HANDOFF-20261202-ios-uat-sau-351-chua-nop-apple.md`.
- Bảng đồng bộ iOS/Android: `D:\TappyAI-review-artifacts\deploy\DONG-BO-IOS-ANDROID.md`.
- Mockup: `D:\redesign\ios mockup`.
- Code chính chạm trong phiên này: `Core/ErrorHandling/ServerSentence.swift`, `Core/Networking/APIClient.swift`, `Features/Chat/Model/SafeWebURL.swift`, `ReasonText.swift`, `Features/Reviews/Model/ReviewMediaPolicy.swift`, `Features/Auth/AuthRepository.swift`, `Features/Reviews/UI/*ViewModel.swift`, `Features/Chat/UI/PlaceCardView.swift`.

## 7. PROMPT khởi động phiên mới (dán nguyên văn)

```
Em là phiên iOS của TappyAI (anh Huy = chủ sản phẩm, không phải lập trình viên; mọi chữ anh đọc bằng TIẾNG VIỆT, ngắn, thật thà, gắn nhãn ĐÃ KIỂM / SUY LUẬN / CHƯA KIỂM). Đọc kỹ trước khi làm gì:
D:\TappyAI-wt\wt-ios-messenger\docs\handoff\HANDOFF-20261203-ios-ban-giao-phien-sau-testflight-381.md
(và MEMORY.md của dự án). Cây iOS: D:\TappyAI-wt\wt-ios-messenger, nhánh ios/layout-buoc5-20261126, HEAD f7e4f8a. Không có Mac: kiểm tra qua GitHub Actions ios.yml. Chạy git/gh iOS bằng cd /d/TappyAI-wt/wt-ios-messenger.
Luật: KHÔNG nộp Apple khi anh chưa nói thẳng; KHÔNG build TestFlight khi anh chưa bảo; không vá từng case; sửa mã CHỈ bằng Edit/Write (Read trước), file LF; làm xong hết rồi mới báo một lần.
Việc đầu tiên: (1) xem run TestFlight 47027942961 (bản 381, commit f7e4f8a): bước Test (TappyAITests) của chính run đó đỏ, cùng commit xanh ở run push — đọc log, nói thật nguyên nhân; chờ App Store Connect xử lý xong rồi báo anh bản 381 đã sẵn sàng. (2) Hỏi anh gửi ảnh/lỗi từ bản 381: hộp thông báo hết phiên, hàng nút thẻ quán + nhãn "Link review", dấu +/tick theo dõi, PDF báo cáo, và ảnh/thẻ mất khỏi lịch sử chat (cần Copy Diagnostics, tài khoản Pro). (3) Sửa những gì anh báo, mỗi sửa có test, đẩy, chờ CI xanh đúng run id. Đồng bộ mọi thay đổi với phiên Android (local_1d9d11f7-f8b5-4705-807a-bf54d8de02bb) qua DONG-BO-IOS-ANDROID.md và send_message.
```
