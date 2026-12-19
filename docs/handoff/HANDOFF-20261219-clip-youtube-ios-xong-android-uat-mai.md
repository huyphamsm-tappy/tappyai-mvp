# Bàn giao 19/12 — clip YouTube + khung hình clip (iOS xong, Android UAT mai)

## Trạng thái
- **iOS** (nhánh `ios/analytics-20261215`, HEAD `ecda1dd`): Huy đã thử, "được rồi". Bản 1.1.10 trên TestFlight. Bản cuối (bỏ lớp tối dưới chân clip) đang chờ máy build GitHub (run 50351716809); nếu bị hủy vì chờ máy, chạy lại: `gh workflow run ios.yml --ref ios/analytics-20261215 -f backend=production` (một lần, sau khi không còn run nào đang chạy).
- **Android** (nhánh `feat/android-repost-20261215`, HEAD `ee32145`): 1.1.8 (vc23) dựng xong, ký xong, test phần clip qua. Tệp: `D:\TappyAI-review-artifacts\play-upload\TappyAI-android-release-1.1.8-vc23.aab`. **Chưa thử trên máy thật.** Huy cắm điện thoại Android mai để UAT.
- Android 1.1.7 (vc22) vẫn đang chờ Google duyệt. Huy chưa chọn: rút 1.1.7 nộp 1.1.8, hay đợi 1.1.7 xong.
- **Web**: PR #486 đã merge (`82a7fc4`), production đã chạy bản này.

## Nguyên nhân gốc clip YouTube đen trên iOS
`YouTubeEmbedView.allowsMainFrameNavigation` chặn chính trang player (base URL tappyai.com). Đã cho phép host `www.tappyai.com`, có test.

## Đã làm trong ngày
- Thanh điều khiển dùng chung `ClipPlaybackBar` cho clip YouTube (dừng/phát, tua, loa, volume); không còn nút riêng.
- Clip vuông/ngang (TikTok/Facebook đăng lại) hiện nguyên khung trên nền mờ (ngưỡng rộng/cao > 0,62), cả iOS và Android (`ClipFit`).
- Bỏ lớp tối (gradient) dưới chân mọi clip; thanh điều khiển nâng 14 pt/dp.
- YouTube: dừng khi lướt sang bài không có player, khi mở màn đăng bài, khi clip YouTube khác bắt đầu; tự bật tiếng khi đang phát; Shorts phủ kín trang; nhắc `playVideo` khi autoplay đứng.
- Dòng "Watch on YouTube" chỉ hiện khi clip không phát được.

## Việc còn lại / cần Huy
1. UAT Android 1.1.8 trên máy thật: clip YouTube (phát, tiếng, dừng, tua), clip vuông/ngang (nền mờ), thanh điều khiển, thoát app rồi quay lại có kẹt tiếng không.
2. Chọn cách nộp Android (xem trên).
3. iOS: sau khi bản cuối lên TestFlight, nộp Apple (KHÔNG bấm Release; Huy tự phát hành). Cập nhật What's New nhắc clip YouTube.
4. Thanh volume YouTube trên iPhone có thể không đổi to nhỏ (iOS có thể bỏ qua lệnh chỉnh âm lượng của player web) — chưa kiểm chứng.
5. Clip cây đàn (`KP-6oXnEXQ4`) là video ảnh tĩnh kèm nhạc: đứng im là đúng.
6. GA4: kiểm sự kiện tùy chỉnh trong Realtime; chưa làm `sign_up`, `purchase`.
7. Dọn nhánh thử `ios/probe-yt-20261218` (remote + local) khi không cần nữa.
8. Facebook story: Huy tự gửi tệp clip để thử đăng; em không dùng tài khoản của Huy để tải.
