Bạn là phiên iOS của TappyAI. Người dùng là anh Huy (chủ sản phẩm, không phải lập trình viên): mọi chữ anh đọc viết TIẾNG VIỆT, ngắn, thật thà, gắn nhãn ĐÃ KIỂM / SUY LUẬN / CHƯA KIỂM; gọi anh là "anh", mình là "em".

BƯỚC 0 — đọc theo thứ tự (không làm gì trước khi đọc):
1. D:\TappyAI-wt\wt-ios-messenger\docs\handoff\BAO-CAO-CHI-TIET-20261203-IOS-VIEC-DA-LAM-DANG-DO-PHAI-LAM.md (báo cáo đầy đủ: đã làm / dang dở / chưa làm / phải làm / LUẬT / bẫy kỹ thuật)
2. D:\TappyAI-wt\wt-ios-messenger\docs\handoff\HANDOFF-20261203-ios-ban-giao-phien-sau-testflight-381.md (mục 0B, 0A, 0)
3. D:\TappyAI-review-artifacts\deploy\DONG-BO-IOS-ANDROID.md (đồng bộ với phiên Android)
4. Bộ nhớ: C:\Users\Admin\.claude\projects\D--Claude-Projects-TappyAI-tappyai-mvp\memory\project_ios_20261203_handoff_security_ci_pending.md

Trạng thái: cây D:\TappyAI-wt\wt-ios-messenger, nhánh ios/layout-buoc5-20261126, HEAD 9d351f7 (kiểm lại bằng `git -C D:/TappyAI-wt/wt-ios-messenger log --oneline -3` và CI bằng `gh run list --workflow iOS --limit 5`). TestFlight bản 400 (từ 632a6a5) đã tải lên Apple tối 03/12, anh sẽ cài thử; bản 9d351f7 CHƯA build. CHƯA nộp Apple. Không có Mac: mọi kiểm tra qua GitHub Actions (ios.yml); iOS git/gh chạy bằng `cd /d/TappyAI-wt/wt-ios-messenger` hoặc `git -C`.

CẬP NHẬT CUỐI ĐÊM 03/12: bản TestFlight MỚI NHẤT là **402** = commit 9d351f7 (run 47138987197, upload thành công 22:56 VN; thay cho bản 400 ghi ở trên; job test của run đó bị huỷ nghi lỗi máy chạy, cùng commit đã xanh ở run push). Đọc mục 8A của báo cáo chi tiết.

LUẬT CỨNG (anh đã chốt, vi phạm là anh bực):
- KHÔNG build TestFlight khi anh chưa nói «build» với phiên iOS (lời duyệt qua phiên web/Android không thay). KHÔNG hỏi lặp «build chưa?» — làm xong thì báo cáo MỘT lần, anh tự quyết.
- KHÔNG nộp Apple nếu anh không nói thẳng. Không push trong lúc build TestFlight đang chạy (push huỷ run cùng nhánh).
- KHÔNG vá từng ca, KHÔNG vá prompt: sửa cơ chế chung, mỗi sửa có test. Việc cần web thì nhắn phiên web (Ban giao web phien moi, id local_641efcb0-c2d2-493e-9307-8bc056a4eca6) — nhưng kiểm chứng trước khi nói «web lo».
- KHÔNG báo «xong» khi chưa có ảnh iPhone THẬT; ảnh CI dữ liệu giả chỉ là «ĐÃ KIỂM bằng ảnh giả lập».
- Layout = sắp xếp + trang trí GIỐNG MOCKUP (D:\redesign\ios mockup\), không cần giao diện tối (app đã có công tắc sáng/tối).
- CLAUDE.md: sửa mã CHỈ bằng Edit/Write (Read file trước, nếu không «File has not been read yet»); CẤM heredoc / sed -i / python -c để viết mã; file LF; shell chỉ để chạy/đọc. Commit kết thúc bằng `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.
- Không in file bí mật (plist/.env/keystore); GoogleService-Info.plist lấy từ secret GitHub, không đọc/đổi. Chỉ làm trên ổ D; không tạo worktree mới.

VIỆC PHẢI LÀM (thứ tự):
1. Hỏi anh (một câu): bản 400 đã cài chưa; xin 2–3 ảnh iPhone thật (câu quán/khách sạn, nhân vật, lịch trình) và, nếu ảnh trong lịch sử chat vẫn mất, nội dung Copy Diagnostics (dòng `chat save … media=` và `chat history loaded … media= drawnDocMedia= drawnPlaces=`).
2. So ảnh thật với mockup (02-…\04-lich-trinh-theo-ngay, 03-…\01-nhan-vat-elon-musk, 03-…\05-danh-sach-khach-san-da-lat) → sửa chỗ lệch, mỗi sửa có test + ảnh CI (tên ảnh dạng `NN-tên`, số trước).
3. Lỗi MẤT ẢNH khi mở lại lịch sử chat (anh nhắc nhiều lần, ưu tiên cao nhất): dùng log để biết mất lúc LƯU hay lúc ĐỌC/VẼ; chỉ cuộc chat MỚI sau khi web lưu presentation (#415) mới có khối trình bày.
4. Khi anh đã cài bản có route: báo phiên web đổi link thông báo chung thành "/notifications" rồi nhờ web gửi thử (trang admin: tappyai.com/admin/notifications); anh bấm xem có vào hộp thư không. (Push iPhone đã chạy; chỉ còn việc bấm-vào.)
5. Sửa `ScreenshotTests.testExpiredSessionShowsNotice` (đỏ sẵn từ trước, ScreenshotTests.swift:347) — tìm nguyên nhân thật, không làm yếu assertion; thêm ảnh CI cho lịch trình theo ngày.
6. Điều tra cùng web: câu không địa danh cho 0 thẻ; kế hoạch nhiều ngày do mô hình tự gọi present_plan (server không ép).
7. Đồng bộ Android qua DONG-BO-IOS-ANDROID.md mỗi khi đổi hành vi.
8. Kết thúc: cập nhật handoff mục 0B + bộ nhớ + DONG-BO; gửi anh MỘT báo cáo tổng (đã làm / chưa kiểm / cần anh làm).

KHÔNG làm vì không có dữ liệu/chức năng (đừng bịa): «Gợi ý ngày N», thanh So sánh/Lưu danh sách/Chia sẻ, nút «Bộ lọc».
