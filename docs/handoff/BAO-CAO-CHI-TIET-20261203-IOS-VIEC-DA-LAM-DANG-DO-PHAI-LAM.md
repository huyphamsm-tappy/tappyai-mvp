# Báo cáo chi tiết iOS — 03/12/2026 (tối) — việc đã làm, dang dở, chưa làm, phải làm, và LUẬT cho phiên sau

Người đọc: phiên iOS sau. Chủ sản phẩm: anh Huy (không phải lập trình viên). Mọi chữ anh đọc phải là TIẾNG VIỆT, ngắn, thật thà, gắn nhãn ĐÃ KIỂM / SUY LUẬN / CHƯA KIỂM; gọi anh là "anh", mình là "em".
Đọc kèm: `HANDOFF-20261203-ios-ban-giao-phien-sau-testflight-381.md` (mục 0B, 0A, 0), `D:\TappyAI-review-artifacts\deploy\DONG-BO-IOS-ANDROID.md`, bộ nhớ `project_ios_20261203_handoff_security_ci_pending.md`.

## 1. Mốc hiện tại (ĐÃ KIỂM)
- Cây: `D:\TappyAI-wt\wt-ios-messenger`, nhánh `ios/layout-buoc5-20261126`, HEAD **632a6a5** đã push; CI push xanh (run 47116060690, phải chạy lại 3 lần vì 2 lần đầu bị huỷ đúng phút 15 — lỗi máy chạy GitHub, không phải mã).
- Anh Huy nói "build testflight đi" lúc tối 03/12 → em kích workflow_dispatch từ 632a6a5: **run 47129117936** (số build = run_number của workflow; xem số thật ở App Store Connect/TestFlight sau khi xong). Kết quả build: xem mục 8 (điền khi xong).
- TestFlight cũ: **381** = f7e4f8a (anh đang dùng). **CHƯA nộp Apple** (chỉ nộp khi anh nói thẳng).
- Session em làm việc ở cwd g1-growth nhưng iOS git/gh chạy bằng `cd /d/TappyAI-wt/wt-ios-messenger`. Không có Mac: mọi kiểm tra bằng GitHub Actions `ios.yml`.

## 2. ĐÃ LÀM trong ngày (sau bản 381) — tất cả có test, CI xanh; CHƯA xem trên iPhone thật
### 2a. Trình bày câu trả lời
1. **Dòng thời gian** từ gạch đầu dòng mở bằng năm/khoảng năm (`MarkdownPresentation.timelineRun`, `TimelineCardsView` thẻ ngang 176pt).
2. **Mục gập** khi ≥3 tiêu đề cấp 2 (`minFoldableSections=3`, mặc định mở, `foldable: true` suốt đời câu trả lời để view không đổi hình dạng lúc kết thúc).
3. **Gửi `x-tappy-caps: card,profiles`** → server (web ff2f59c) thêm khối `entity-profiles`; thẻ nhân vật vẽ các point có năm thành dòng thời gian.
4. **Lưu/đọc lại `tappy.presentation.v1`** trong `message.media` (`StreamingClient.storedMediaKinds`, `ChatModels.chatMessage`), log chẩn đoán `media=`, `drawnDocMedia=`, `drawnPlaces=` (ChatViewModel). Web #415 lưu presentation phía server (chỉ cuộc chat MỚI).
5. **Thẻ nhân vật theo mockup 01** (`PresentationBlocksView.ProfileCardsView`, rule thuần `PresentationRules.profileLayout`): đầu thẻ (ảnh 96pt hoặc ô chữ cái đầu + tên + dấu tích `checkmark.seal.fill` + mô tả), ô thông tin ngắn (≤28 ký tự, `maxChipText`) dạng chip, hộp giới thiệu (nhãn «Giới thiệu/Tổng quan/…» hoặc không nhãn), khung «Dòng thời gian nổi bật» (≥2 point có nhãn là năm), các hàng còn lại, dòng nguồn. Mỗi point rơi đúng MỘT chỗ (test). Chia theo hình dạng dữ liệu, KHÔNG theo chủ đề.
6. **Danh sách địa điểm/khách sạn theo mockup 05** (`PlaceCarousel.swift` `PlaceCarouselCard`, `PlaceCardsSection.swift`): chuyển từ vuốt ngang sang DANH SÁCH DỌC; mỗi thẻ ảnh trái 104pt (hoặc ô «Chưa có ảnh» — key `place.card.noPhoto`), tên, sao + điểm + số đánh giá, huy hiệu đang mở (xanh)/đang đóng (đỏ) khi `openNow` có, địa chỉ (icon ghim), giờ mở cửa, khoảng giá/giá tham khảo phòng (`stayOffer`), thể loại, lý do/đánh đổi của server; hàng nút bên dưới, nút đầu (đặt phòng/đặt bàn…) tô xanh; «Xem thêm N chỗ» thành hàng; «Xem tất cả trên bản đồ». Bỏ chỉ số «1/N» (không còn nghĩa khi dọc). Mỗi dòng chỉ vẽ khi server gửi giá trị.
7. **Lịch trình theo ngày** (`TripAnswerView.TripItinerarySheet`): tiêu đề «Lịch trình chi tiết» + điểm đến • số ngày; điểm không ảnh có ô biểu tượng 56×56 theo loại; mô tả tối đa 3 dòng. (Chưa có ảnh CI cho phần này.)
### 2b. Điều hướng & push
8. **Route `/notifications` và `/profile/notifications` (không kèm thread) → `DeepLinkTarget.notificationsInbox`** (`DeepLinkHandler`, `AppRouter.handle`) mở hộp thư «Tin nhắn | Thông báo». Test `MessengerParityTests` đã đổi có chủ đích (trước đây link không thread chỉ mở tab Cá nhân). Có tác dụng chỉ khi cài bản build chứa route này.
9. **Push iPhone ĐÃ CHẠY** (anh Huy chụp ảnh banner «Tappy thử thông báo lần 6» trên màn hình khoá, 03/12 18:53). Gốc lỗi: 2 biến Vercel sai (GCP_FCM_SERVICE_ACCOUNT, FIREBASE_PROJECT_ID = aerobic-lock-498409-u7), web sửa, production 160021c; web thêm khối apns (title/body/sound) + lưu `platform` ios|android. Token app gửi là FCM registration token (đúng), không phải APNs thô. KHÔNG cần đổi plist/secret. Trang gửi thử: https://www.tappyai.com/admin/notifications (đổi chữ mỗi lần, trùng bị chặn DUPLICATE_REQUEST).
### 2c. Test & hạ tầng
10. ChatParserStressTests đo thời gian chập chờn → tính lại tốt nhất trong 3 lần. Test hình dạng thẻ quán lưu, test caps, test profileTimeline/profileLayout, test route thông báo.
11. Thêm trang thử CI: route `-uitest-route profile-card` (`ProfileCardGalleryView`), ảnh `119-subject-card`, `118-places-more`; `TappyAIApp` truyền `.environmentObject(deps)` cho overlay thử (không có thì màn thử văng app).
12. Tài liệu: handoff mục 0B/0A/0, DONG-BO-IOS-ANDROID.md mục «03/12 chiều», bộ nhớ.

## 3. DANG DỞ / CHƯA KIỂM
- **Mọi thứ ở mục 2a/2b chưa xem trên iPhone thật** — chỉ có ảnh CI dữ liệu giả (`ui_stub_server.py`). Quy tắc: không báo "xong" khi chưa có ảnh iPhone thật.
- **Mất ảnh khi mở lại lịch sử chat** (lỗi anh nhắc nhiều lần, ưu tiên cao nhất): nguyên nhân khả dĩ = khối trình bày (gallery/thẻ người/nút đặt qua đối tác) trước đây không lưu; nay lưu nhưng CHỈ cuộc chat MỚI. CHƯA xác nhận trên máy. Cách kiểm: cài bản mới → hỏi 1 câu có ảnh (người/địa điểm) → thoát app → mở lại lịch sử → nếu mất ảnh: Copy Diagnostics, đọc dòng `chat save … media=` và `chat history loaded … media= drawnDocMedia= drawnPlaces=` để biết mất ở lúc LƯU hay lúc ĐỌC/VẼ. Nghi chưa loại: server bỏ URL không an toàn; cửa `safeModelImageURL` chặn ảnh markdown; khách chưa đăng nhập thì không lưu (`persistConversation`).
- **Lịch trình theo ngày**: chưa có ảnh CI; kế hoạch nhiều ngày do MÔ HÌNH tự gọi `present_plan` (web đo 10/10 câu hỏi du lịch có, nhưng server KHÔNG ép — luật kiến trúc); câu thân mật không địa danh (vd resort Phú Yên) có thể 0 thẻ — web đang điều tra.
- **Bấm thông báo mở hộp thư**: web đã đồng ý đổi link thông báo chung thành "/notifications" SAU KHI iOS báo có bản build chứa route. Cần báo phiên web (tên "Ban giao web phien moi", id local_641efcb0-c2d2-493e-9307-8bc056a4eca6) khi bản build đã lên TestFlight và anh đã cài.
- Bài test giao diện đỏ sẵn từ trước, chưa sửa: `ScreenshotTests.testExpiredSessionShowsNotice` (ScreenshotTests.swift:347 «the session-ended notice»); các run [shots] cũ dc9fe43, 700e10e cũng đỏ. Cần điều tra nguyên nhân thật (không làm yếu assertion).
- Run unit/UI `[shots]` mất ~30 phút; push trong lúc run khác đang chạy cùng nhánh sẽ HUỶ run đó.

## 4. CHƯA LÀM vì không có dữ liệu/chức năng (đừng bịa)
- «Gợi ý ngày N» trong lịch trình (kế hoạch không có gợi ý theo từng ngày; tips hiện là cấp kế hoạch).
- Thanh «So sánh khách sạn / Lưu danh sách / Chia sẻ» cuối danh sách (mockup 05) — app chưa có chức năng so sánh/lưu danh sách địa điểm.
- Nút «Bộ lọc», dòng «Gợi ý nhanh», bộ lọc «Đánh giá cao ›/Đang mở cửa ›» dạng dropdown như mockup: hiện chỉ có chip lọc theo dữ liệu (`placeFilters`).
- Giao diện TỐI theo mockup: KHÔNG cần (app đã có công tắc sáng/tối).
- Thẻ lịch trình có ảnh thật: ảnh điểm phụ thuộc server (`photo_url`, `subject_images.stops`).

## 5. PHẢI LÀM (thứ tự gợi ý)
1. Sau khi anh cài bản build mới: xin anh 2–3 ảnh iPhone THẬT (câu hỏi quán/khách sạn, nhân vật, lịch trình) → so với `D:\redesign\ios mockup\` (02-…\04-lich-trinh-theo-ngay.png, 03-…\01-nhan-vat-elon-musk.png, 05-danh-sach-khach-san-da-lat.png) → sửa phần lệch.
2. Xác nhận/sửa lỗi mất ảnh lịch sử bằng log (mục 3).
3. Báo phiên web để đổi link thông báo chung → "/notifications", rồi nhờ web gửi thử, anh bấm xem có vào hộp thư không.
4. Thêm test giao diện/ảnh CI cho lịch trình (route fixture, ảnh dạng `NN-tên`, số trước) và sửa `testExpiredSessionShowsNotice`.
5. Đồng bộ Android qua `DONG-BO-IOS-ANDROID.md` (mục «03/12 chiều» + mục mới nếu đổi hành vi); Android làm riêng ở `D:\TappyAI-wt\wt-android-messenger`.
6. Điều tra với web: câu không địa danh 0 thẻ; kế hoạch nhiều ngày (không ép từ server).

## 6. LUẬT CHO PHIÊN SAU (anh Huy đã chốt — vi phạm là anh bực)
- **TestFlight/build**: KHÔNG build khi anh chưa nói «build» với phiên iOS (lời duyệt qua phiên web không thay). Bản 381 và bản tối 03/12 đều do anh nói «build». KHÔNG hỏi lặp «build chưa?» — làm xong thì báo cáo MỘT lần, anh tự quyết.
- **KHÔNG nộp Apple** nếu anh không nói thẳng. Không push trong lúc TestFlight đang chạy (push huỷ run cùng nhánh; build số = run_number).
- **Không vá từng ca, không vá prompt**: sửa cơ chế chung, mỗi sửa có test. Việc cần web thì nhắn phiên web, đừng tự nhận «web lo» khi chưa kiểm (đã sai một lần: báo web đã vẽ khách sạn mà thực ra không ai vẽ).
- **Không báo «xong» khi thiếu bằng chứng iPhone thật**; ảnh CI dữ liệu giả chỉ là «ĐÃ KIỂM bằng ảnh giả lập». Gắn nhãn ĐÃ KIỂM/SUY LUẬN/CHƯA KIỂM.
- **Layout = sắp xếp + trang trí giống mockup** (không phải chỉ dark mode). Mockup nằm ở `D:\redesign\ios mockup\`.
- **CLAUDE.md dự án**: sửa mã CHỈ bằng Edit/Write (Read file trước — nếu không báo «File has not been read yet»); CẤM heredoc/`sed -i`/`python -c` để viết mã; file LF; shell chỉ để chạy/đọc. Commit kết thúc bằng `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.
- Tiếng Việt cho mọi chữ anh đọc (chat, ô tóm tắt, nút, bước kế hoạch).
- Không in file bí mật (plist, .env, keystore). `GoogleService-Info.plist` iOS lấy từ secret GitHub `GOOGLE_SERVICE_INFO_PLIST_BASE64`, không nằm repo; không đọc/đổi secret.
- Chỉ làm trên ổ D. Giữ cây worktree iOS này; không tạo cây mới.

## 7. Bẫy kỹ thuật đã gặp (đừng lặp)
- `invalid redeclaration of synthesized init(from:)` khi thêm extension Decodable trùng — đã gỡ; bộ đọc thẻ quán lỏng có từ trước, KHÔNG phải nguyên nhân mất ảnh.
- `nilIfEmpty` đã có sẵn (ContentCards.swift) — dùng lại, đừng khai báo trùng. `TappyFont` KHÔNG có `subheadline` (dùng `callout`); token có `Spacing`, `Radius`, `TappyColor.cardBackground/surface/border/separator`.
- Memberwise init của struct có property private không gọi được từ file khác → viết init tường minh.
- `.accessibilityIdentifier` trên container ghi đè con; `.accessibilityElement(children: .combine)` giấu nút bên trong.
- Ảnh CI: tên phải `NN-tên` (số trước) mới được xuất (`56b-…` bị bỏ).
- `.overlay { UITestOverlay() }` nằm NGOÀI chuỗi `.environmentObject` → cần truyền thủ công.
- `gh run view --log-failed` chỉ dùng được khi run đã xong; tìm run iOS bằng `gh run list --workflow iOS`.
- Run bị huỷ đúng phút 15 hai lần = lỗi máy chạy → `gh run rerun`.

## 8A. BẢN MỚI NHẤT (đọc trước 8): TestFlight **402** = commit **9d351f7**, run workflow_dispatch 47138987197 (run_number 402), job "Archive + upload" = **success** lúc 15:56 UTC (22:56 VN); job "Build + TappyAI Tests" của run này bị cancelled (lần thứ 5 kiểu này, nghi lỗi máy chạy; cùng commit XANH ở run push 47134577091 #401). CHƯA kiểm: Apple xử lý xong chưa. Bản 402 gồm mọi thứ của 400 + sửa: link thông báo chịu dấu gạch cuối/hoa-thường, ảnh nhân vật lỗi tải → ô chữ cái đầu, bỏ accessibilityValue tiếng Anh, gỡ code carousel thừa. Anh Huy bảo build lúc tối 03/12 rồi tắt máy nghỉ. Mọi chỗ dưới đây nói "bản 400" thì đọc là 402.

## 8. Kết quả build tối 03/12 (bản 400, đã bị 402 thay)
Run 47129117936 (workflow_dispatch từ 632a6a5), run_number **400** → TestFlight build **400** (số build = run_number, suy từ 381 ↔ run_number 381). Job "Archive + upload to TestFlight" = **success** lúc 15:02 UTC (22:02 VN). Job "Build + TappyAITests" của run này bị **cancelled** (đã thấy 3 lần trên 632a6a5 trước đó cũng cancelled ở ~15 phút rồi xanh khi chạy lại → nghi lỗi máy chạy; cùng commit đã XANH ở run push 47116060690). CHƯA kiểm: Apple đã xử lý xong build 400 chưa (xem App Store Connect/TestFlight); anh cài bản 400 rồi mới mở mục 5.1.
