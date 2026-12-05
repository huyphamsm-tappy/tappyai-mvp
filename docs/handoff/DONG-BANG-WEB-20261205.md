# Đóng băng bản web và bàn giao cho phiên sau, 5/12/2026

Người viết: phiên WEB/backend (Claude). Người giao việc: anh Huy. Mọi chữ anh Huy đọc phải bằng tiếng Việt.

## 1. Mốc đóng băng

- Nhánh: `main`. Production đang chạy đúng commit đầu `main` tại lúc đóng băng (Vercel, môi trường Production). Mốc cuối trước khi dọn: `94b7bb9` (PR #433). Commit đầu `main` sau PR dọn dẹp ghi ở tag.
- Tag đóng băng: `web-freeze-20261205` (đặt trên đầu `main` sau khi PR dọn dẹp `chore/web-freeze-cleanup-20261205` merge). Các mốc cũ: `web-freeze-20261126`, `web-freeze-20261125`, `web-freeze-20261123`, `web-freeze-20261121`.
- **Luật sau đóng băng:** chỉ sửa khi (a) lỗi bảo mật, (b) lỗi làm hỏng sản phẩm đang chạy, (c) anh Huy duyệt rõ từng việc. Không thêm tính năng, không đổi giao diện, không nâng thư viện lớn. Nâng Next để dành cho Phase 10 (xem mục 6).
- Test canh cũ vẫn có hiệu lực: `architectureFreeze.test.ts` (một bộ não), `controllerRules.test.ts`. Test đỏ = kiến trúc đã đổi, không sửa test cho qua, cần Owner duyệt.

## 2. Việc đã xong trong phiên này (tất cả đã merge, production đã lên)

| PR | Nội dung |
|---|---|
| #424, #425, #426 | Gói bảo mật: chống chiếm tài khoản Zalo, nonce OAuth Calendar, chuyển hướng onboarding, giới hạn tìm kiếm theo tài khoản; thu hẹp nguồn ảnh Next (`remotePatterns` + `OPTIMIZABLE_IMAGE_HOSTS`), `/api/health` cache 5 giây; TTS: khách ẩn danh bị từ chối (403 `account_required`), mỗi tài khoản tối đa 100 lượt/ngày (`TTS_DAILY_CALLS`, bộ giới hạn dùng chung) |
| #427 | `/api/reviews` dùng giới hạn ngày dùng chung (`publicDailyRateLimit`); link ảnh ký chỉ cho thư mục của chính chủ (`attachSignedUrls(messages, ownerId)`); bảng `costRoutes/registry.ts` khai báo đúng |
| #428 | Nhật ký `tappyai_cards_error` với `reason: 'orphan_header'` khi tiêu đề in đậm khớp từ với quán trả về nhưng không khớp thẻ nào (chỉ tên quán, không đổi hiển thị) |
| #429 | `@upstash/redis` 1.38.1 lên 1.41.1 (bản vá bảo mật Upstash; Tappy chỉ dùng thư viện này) |
| #432 | Apple: giao dịch Production đăng ký lần đầu bắt buộc có `appAccountToken` khớp tài khoản (`missingAccountBinding` trong `transactionPolicy.ts`); không áp cho khôi phục/gia hạn/giao dịch tài khoản đã giữ/Sandbox |
| #433 | CI `merge-guard.yml`: nhánh đích mặc định `main` thay vì `rc/web-uat` (nhánh đó tụt 1641 commit nên báo nhầm "stranded") |

Kiểm trên web thật (www.tappyai.com, Chrome của anh Huy đã đăng nhập): khách sạn nút "Đặt qua Agoda", vé xe nút "Đặt qua Vexere", mua sắm nút "Tìm trên Lazada". Đã xóa các cuộc trò chuyện thử em tạo (câu cháo đêm, và câu Đà Lạt/xe khách/tai nghe).

Tình trạng kiểm trước đóng băng (trên `main` tại `94b7bb9`): `tsc --noEmit` sạch; `npx vitest run` toàn bộ 2038/2039 file qua (30708 test), 2 test của `controllerRules.test.ts` đỏ trong lượt chạy đầy tải nhưng chạy lại riêng thì 17/17 qua (nghi do tải/thời gian, CI trên `main` xanh); `eslint` 0 lỗi, 60 cảnh báo (xem mục 5).

## 3. Dọn dẹp đã làm

- Gỡ 3 cây làm việc cũ (`wt-audit`, `wt-sec`, `wt-sec2`) và các nhánh cục bộ đã merge không thuộc `backup/`, `ios/`, `android/`, `one-life`, `release`, `rc`, `integration`. Giữ nguyên toàn bộ `backup/*` (có cả bản sao lưu các mốc đóng băng kiến trúc) và 10 cây One Life của anh Huy.
- Chuyển 9 tệp báo cáo cũ ở thư mục gốc (tháng 6-7/2026, không nơi nào tham chiếu) vào `docs/archive/root-reports-2026-06-07/`: `ACQUISITION_FIELDS_ROOT_CAUSE_ANALYSIS.md`, `ADMIN_I18N_DEPLOYMENT_VERIFICATION.md`, `ADMIN_I18N_IMPLEMENTATION_REPORT.md`, `Authentication_Localization_Verification.md`, `Localization_Implementation_Report.md`, `PHASE_REVIEW.md`, `Production_GoLive_Report.md`, `TASKS.md`, `test-prompts.mjs`. Giữ lại `SETUP.md`, `AUTH_SETUP.md`, `Authentication_Implementation_Report.md`, `supabase-schema.sql` vì còn tham chiếu.
- **Đã xóa 133 nhánh trên GitHub** (anh Huy duyệt: "nếu không mất gì thì xóa"). Mỗi nhánh được kiểm lại ngay trước khi xóa: tip chưa đổi, đã là tổ tiên của `main` (không mất commit nào), không có PR mở. Còn 271 nhánh từ xa. Danh sách tên và SHA để khôi phục khi cần (`git push origin <sha>:refs/heads/<tên>`): `docs/handoff/DANH-SACH-NHANH-DA-MERGE-CO-THE-XOA-20261205.txt`. Đã loại `ios/*`, `android/*`, `release/*`, `rc/*`, `backup/*`, `integration/*`, nhánh có PR mở, nhánh đang có cây làm việc.

## 4. PR đang mở (đừng tự merge nếu không có lệnh)

- #362 `next` 14.2.35 lên 15.5.29 (Dependabot): chính là việc nâng Next ở Phase 10 Phần 4. Chưa đụng.
- #430 `dompurify` 3.4.17 lên 3.5.1 (chỉ khóa phụ thuộc, vá lỗ hổng mức cao gián tiếp). #431 gom 20 bản vá nhỏ. #376, #377, #378 là GitHub Actions. #321, #324, #325 là nhóm nâng gói. Xem từng cái, chạy lại phần CI đỏ do hết bộ nhớ, và chỉ merge khi anh Huy duyệt.
- #410 `chore/indexnow-key-deploy` và #278 `fix/iap-mismatch-diagnostic-2026-11-02`: cũ (hơn 30 ngày), #278 chỉ thêm log chẩn đoán Apple. Nên hỏi anh Huy rồi đóng.

## 5. Việc còn mở (đều không chặn gì)

1. **Nâng Next (và `zod` 4, `ai` 7, `@ai-sdk/*` 4)** = Phase 10 Phần 4, file `D:\TappyAI-review-artifacts\deploy\PHASE-10-GOI-SUA-BAO-CAO-NGHIEN-CUU-20261127.md` (thực tế ở `D:\TAPPY PROJECT\TappyAI-review-artifacts\deploy\`). Anh Huy dặn "để sau, sản phẩm cần ổn định". Mục CI "Dependency vulnerabilities (report only)" sẽ đỏ cho tới khi làm (13 lỗ hổng: 1 nghiêm trọng, 11 cao, 1 vừa); mục này không nằm trong 4 kiểm tra bắt buộc.
2. **Lỗi thẻ quán** (quán được tư vấn trong chữ nhưng không có thẻ): xảy ra thỉnh thoảng, không tái hiện được. Việc cần làm khi gặp lại: đọc log Vercel tìm `tappyai_cards_error` với `reason: "orphan_header"` hoặc `"pick_unmatched"` (và dòng `tappyai_cards`), xem tiêu đề nào trượt hàng nào, rồi sửa trong `src/lib/ai/streamEnrichment.ts` (`cardFold`, `findPlaceOffset`). Sửa theo kiến trúc chung, không vá từng câu hỏi.
3. **Thử ảnh Supabase qua bộ tối ưu của Next**: chưa kiểm được vì web thật không có ảnh công khai nào nằm trên Supabase. Rủi ro thấp (ảnh công khai nằm ở Google Storage). Lỗi 400 của Vercel không phân biệt "host bị chặn" và "ảnh không tồn tại".
4. **ESLint 60 cảnh báo** (phần lớn dùng `<img>` thay `next/image`; vài chỗ thiếu dependency của hook: `useCallback`/`useEffect`). Đã cố ý không sửa vì đang đóng băng; sửa deps hook có thể gây vòng lặp render.
5. **Nhãn "sắp đóng" trên thẻ quán**: tùy chọn, chưa làm.
6. **Dọn thư mục**: `D:\TAPPY PROJECT\TappyAI-wt` còn các cây scratch/uat (`scratch`, `scratch-unwind`, `uat-local`, `_archive`, `wt-iap-backend`, `wtagent-uat`…). Chưa xóa; hỏi anh Huy rồi mới dọn. TUYỆT ĐỐI giữ 10 cây One Life.
7. **Các nhánh iOS chưa vào `main`** làm mục CI "stranded branches" còn đỏ (`ios/consolidated-20261122`, `ios/layout-buoc*`…): thuộc phiên iOS.

## 6. Bẫy đã gặp (đọc trước khi làm)

- **`npm ci` làm rỗng thư mục dùng chung.** Nhiều cây làm việc dùng chung `node_modules` qua junction. Chạy `npm ci` trong một cây sẽ xóa sạch nội dung của cây mà junction trỏ tới (em đã lỡ làm rỗng `wt-integration/node_modules` và phải cài lại, 543 mục, `--ignore-scripts`). Trước khi `npm ci`: kiểm `dir /AL` xem có junction không; gỡ junction bằng `cmd /c rmdir <đường dẫn>` (không phải `rm -r`).
- **CI hết bộ nhớ:** "Types, lint, SQL grants" và "Production build" thỉnh thoảng chết với `JavaScript heap out of memory`. Chạy lại phần đỏ: `gh run rerun <runId> --failed`. Cục bộ: `NODE_OPTIONS=--max-old-space-size=6144 npx tsc --noEmit -p .`.
- **4 kiểm tra bắt buộc** để merge vào `main`: Test suite, Types/lint/SQL grants, Production build, Secret scan (mỗi cái chạy ở cả push và pull_request). Mục "Dependency vulnerabilities" và "stranded branches" chỉ báo cáo.
- **Giới hạn lượt gọi:** bộ dùng chung `publicRateLimit`/`publicDailyRateLimit` (Upstash, khóa ngày theo giờ VN) khác `rateLimit` theo từng instance. Test `limiterContract` đếm số lần gọi kho (`storeCallsPerAdmitted`). Route tốn tiền phải khai trong `src/lib/security/costRoutes/registry.ts` (test đối chiếu thật với mã nguồn).
- **Đường dẫn:** mọi thứ Tappy đã gom về `D:\TAPPY PROJECT`; đường dẫn cũ (`D:\Claude\Projects\TappyAI`, `D:\TappyAI-wt`, `D:\TappyAI-review-artifacts`) là junction trỏ vào đó; cây git đăng ký đường cũ nên vẫn chạy. Cây web tích hợp: `D:\TappyAI-wt\wt-integration`. Chỉ làm trên ổ D.
- **Sửa mã chỉ bằng Edit/Write**, không heredoc, không `sed -i`, không `python -c` (xem `CLAUDE.md`). Tệp LF.
- **Windows:** `git checkout` sang nhánh khác trong một cây làm thay đổi tệp đang mở ở phiên khác; dùng `git -C <đường dẫn tuyệt đối>`.
- **Chrome của anh Huy đã đăng nhập tappyai.com**; trình duyệt tích hợp thì không. Không bao giờ nhập mật khẩu; không tự động hóa phiên bán hàng thật. Xóa cuộc trò chuyện thử sau khi kiểm (fetch `DELETE /api/conversations?id=...` trong phiên đã đăng nhập, sau khi xác nhận đúng cuộc).

## 7. Quyết định của anh Huy cần nhớ

- Nút đặt phòng/vé ưu tiên Agoda và Vexere; mua sắm ưu tiên Lazada; chỉ đổi sàn khác khi các sàn đó không có (đã cài sẵn trong mã: `partnerLinkSet.ts`, `synthesisView.ts`, `planPartnerLinks.ts`, `systemLinkRow.ts`).
- Cấm dùng hay dẫn nguồn từ sản phẩm AI khác (AIHAY là đối thủ).
- Chức năng web xong trước, mobile theo web sau; anh chỉ UAT sản phẩm cuối; làm tiếp từng lát không hỏi lại trừ việc quan trọng; không giảm chất lượng câu trả lời.
- Việc bảo mật cứ làm hết (anh nói "cứ bảo mật là làm hết"), nhưng nâng Next thì để sau.

## 8. Prompt dán vào phiên web mới

```
Bạn là phiên WEB/backend của TappyAI, làm việc cho anh Huy. Mọi chữ anh đọc phải bằng tiếng Việt.

Bản web đã ĐÓNG BĂNG ngày 5/12/2026 (tag web-freeze-20261205 trên main). Đọc theo thứ tự:
1) D:\TAPPY PROJECT\TappyAI-review-artifacts\deploy\BAN-GIAO-WEB-PHIEN-MOI-20261205-DONG-BANG.md (bản sao của docs/handoff/DONG-BANG-WEB-20261205.md trong repo)
2) CLAUDE.md của repo (sửa mã chỉ bằng Edit/Write, tệp LF) và memory của dự án (MEMORY.md)
3) D:\TAPPY PROJECT\TappyAI-review-artifacts\deploy\PHASE-10-GOI-SUA-BAO-CAO-NGHIEN-CUU-20261127.md (Phần 4 = nâng Next)

Luật: chỉ sửa bản web khi (a) lỗi bảo mật, (b) lỗi làm hỏng sản phẩm đang chạy, (c) anh Huy duyệt rõ từng việc. KHÔNG nâng Next/zod/ai-sdk, KHÔNG thêm tính năng, KHÔNG xóa nhánh trên GitHub, KHÔNG dọn thư mục scratch, KHÔNG đụng 10 cây One Life nếu anh chưa nói rõ. Mỗi PR chỉ merge khi 4 kiểm tra bắt buộc xanh (Test suite, Types/lint/SQL grants, Production build, Secret scan); nếu Types hoặc Production build chết vì hết bộ nhớ thì chạy lại: gh run rerun <runId> --failed.

Việc đầu tiên: hỏi anh Huy muốn làm gì trong mục 5 của bản bàn giao (Phase 10/nâng Next, lỗi thẻ quán khi gặp lại, xóa 133 nhánh đã merge, đóng PR cũ #410/#278, xem các PR Dependabot). Chưa làm gì khi chưa được giao.
```
