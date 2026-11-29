# Yêu cầu cho web: xác nhận mua Google Play (29/11/2026)

Gửi từ Android. Android đã có luồng mua Google Play, nhưng **không tự cấp quyền lợi**. Máy chủ web là bên duy nhất xác nhận và bật gói. Đến khi web có endpoint dưới đây và bật cờ, nút mua trên Android luôn tắt (vẫn hiện giá của Google Play nếu có). Tài liệu này là hợp đồng ĐỀ XUẤT; web có thể sửa, miễn báo lại cho Android.

Đã đối chiếu (chỉ đọc) phần iOS của web: `src/app/api/iap/apple/verify/route.ts`, `verify/nonRenewing.ts`, `notifications/route.ts`, `lib/apple-iap/transactionPolicy.ts`, `lib/plans/planConfig.ts`, `lib/payments/grantPlan.ts` (đã có kênh `android` trong `CHANNEL_SOURCE`).

## 1. Cờ trong GET /api/config

Thêm `flags.googlePlayPurchases` (boolean). Android đọc đúng khóa này; vắng hoặc `false` = nút mua tắt và không gửi gì lên endpoint. Chỉ bật khi endpoint đã chạy và đã thử xong.

## 2. POST /api/iap/google

- Xác thực: bearer của tài khoản đang đăng nhập (như `/api/iap/apple/verify`). Khách và phiên ẩn danh: 401.
- Body JSON: `{ "productId": string, "purchaseToken": string, "orderId": string | null }`
- Thành công (200): `{ "plan": "<mã gói web>", "isPro": true, "acknowledged": boolean }`
  - `acknowledged=true` nếu máy chủ đã acknowledge với Google; Android sẽ KHÔNG acknowledge nữa. `false` (hoặc vắng) thì Android tự acknowledge sau khi nhận 200.
  - 200 mà thiếu cả `plan` lẫn `isPro=true` thì Android coi là chưa xác nhận (không acknowledge, thử lại sau).
- Lỗi: 400 sản phẩm lạ / token không hợp lệ / token thuộc tài khoản khác (Android coi là từ chối, không acknowledge); 401 hết phiên, 404, 408, 429, 5xx (Android thử lại sau, không acknowledge); 409 token đã gắn với tài khoản khác (từ chối). Thông điệp lỗi dùng `serverMessage` như iOS.

### Xác minh phía máy chủ (không tin app)

1. Gọi Google Play Developer API (`purchases.subscriptionsv2.get` cho thuê bao; `purchases.products.get` cho gói 7 ngày) bằng tài khoản dịch vụ, với `packageName` của app (`com.tappyai.app`). Không có thông tin Google đã cấu hình ở production thì trả 503 (đóng, như iOS), không bao giờ tin dữ liệu do app gửi.
2. `productId` Google trả về phải khớp `productId` app gửi, và thuộc bảng ánh xạ ở mục 3.
3. Kiểm trạng thái: thuê bao phải đang hiệu lực (`SUBSCRIPTION_STATE_ACTIVE` hoặc `IN_GRACE_PERIOD`); gói 7 ngày phải `purchaseState = PURCHASED` (không phải đang chờ).
4. Gắn tài khoản: app gửi `obfuscatedAccountId` cho Google = **SHA-256 (chữ thường, hex 64 ký tự) của mã tài khoản Tappy (UUID, viết thường)**. Máy chủ tính cùng hàm từ `user.id` của bearer và so với `externalAccountIdentifiers.obfuscatedExternalAccountId` Google trả về; lệch thì 400. (Giống `appAccountToken` của iOS, nhưng băm để không đưa mã thật cho Google.)
5. Chống dùng lại token: lưu `google_<purchaseToken đã băm hoặc linkedPurchaseToken gốc>` làm `stripe_sub_id`/`external_ref` như `apple_<originalTransactionId>`; một token chỉ thuộc một tài khoản (tài khoản khác gửi lại: 409). Cùng tài khoản gửi lại cùng token (mở lại app, khôi phục): idempotent, không cộng thêm thời gian.
6. Acknowledge: nên làm phía máy chủ ngay sau khi ghi quyền lợi (`purchases.subscriptions.acknowledge` / `purchases.products.acknowledge`), rồi trả `acknowledged: true`. Nếu không làm, trả `false` để app acknowledge. Google tự hoàn tiền nếu 3 ngày không acknowledge. Gói 7 ngày chỉ acknowledge, KHÔNG consume (để Google không cho mua lần hai trên cùng tài khoản Google).
7. Ghi quyền lợi qua `applyEntitlement` với kênh `android`, giữ luật như iOS: gói dài hơn từ nguồn khác không bị thay (`keepsLongerExternalPlan`).

## 3. Bảng ánh xạ mã sản phẩm Google Play → gói web

Cùng mã với iOS (`PLAN_CONFIG[...].storeProductId`):

| Mã sản phẩm | Loại ở Play Console | Gói web (`PaidPlanId`) | Hiển thị | Thời hạn |
|---|---|---|---|---|
| `tappy_pip_1w` | sản phẩm mua một lần (INAPP), không tiêu thụ | `pip` | MoMo | 7 ngày, một lần cho mỗi tài khoản, không gia hạn |
| `tappy_momo_1m` | thuê bao | `momo` | Coco | 1 tháng |
| `tappy_promax_1m` | thuê bao | `promax1m` | Tappy | 1 tháng |
| `tappy_coco_3m` | thuê bao | `coco` | Coco | 3 tháng |
| `tappy_promax_3m` | thuê bao | `promax3m` | Tappy | 3 tháng |

- Gói `pip`: hạn = thời điểm mua (`purchaseTimeMillis`) + `durationDays` (7), tính ở máy chủ như `nonRenewingPeriod` của iOS; mua lại cùng giao dịch không thêm thời gian. Từ chối nếu tài khoản đã có bất kỳ lần cấp `pip` nào hoặc đơn `pip` đã trả ở web (luật một lần của web); chỉ mục duy nhất của sổ cái chặn đua.
- Giá do anh Huy đặt ở Play Console theo giá iOS; app chỉ hiện chuỗi giá Google trả về, không ghi số.
- Không dùng các mã `tappy_milo_6m`, `tappy_sunny_12m` (không bán).

## 4. Gia hạn, hủy, hoàn tiền

App chỉ gửi lúc mua và lúc khôi phục (mở màn Gói). Gia hạn và hủy xảy ra khi app đóng, nên cần một trong hai (nên làm cả hai):

- **Thông báo thời gian thực của nhà phát triển (RTDN)**: tạo chủ đề Pub/Sub, cấu hình ở Play Console, thêm `POST /api/iap/google/notifications` (đẩy từ Pub/Sub, xác thực bằng token của đăng ký đẩy). Với mỗi thông báo thuê bao (`SUBSCRIPTION_RENEWED`, `CANCELED`, `EXPIRED`, `REVOKED`, `ON_HOLD`, `IN_GRACE_PERIOD`, `RECOVERED`…) gọi lại Google Play Developer API lấy trạng thái thật rồi cập nhật hàng `subscriptions` (giống `apple/notifications/route.ts`). Thông báo hoàn tiền/thu hồi (`voidedPurchaseNotification`) thì thu hồi quyền lợi.
- **Đối soát định kỳ** (cron): với hàng `subscriptions` nguồn `android` sắp hết hạn, hỏi lại Google và gia hạn hoặc hết hạn.

## 5. Đồng bộ với GET /api/subscription

Sau khi 200, Android đọc lại `GET /api/subscription` để cập nhật màn Gói. Cần để:

- `isPro`, `plan`, `status`, `currentPeriodEnd` phản ánh gói Google Play vừa ghi;
- `pipUsed=true` sau khi mua `pip` (Android ẩn hàng MoMo khi `pipUsed=true`);
- `GET /api/payments/me` trả `source` nhất quán với một gói mua ngoài iOS (nếu hiện có khái niệm nguồn `android`).

## 6. Việc cần web làm (tóm tắt)

1. Thêm `POST /api/iap/google` theo mục 2, chống dùng lại token, gắn tài khoản bằng băm, acknowledge.
2. Thêm cấu hình tài khoản dịch vụ Google (đóng khi thiếu), bảng ánh xạ mục 3.
3. Thêm RTDN và/hoặc đối soát (mục 4).
4. Thêm `flags.googlePlayPurchases` vào `/api/config`, mặc định tắt; chỉ bật sau khi thử bằng tài khoản thử của Google Play trên bản nội bộ.
5. Thêm test như phần iOS (`appleIapPolicy`, `nonRenewingPip`, `keepExistingPlan`).

Phía Play Console (anh Huy): tạo 5 sản phẩm theo bảng mục 3, đặt giá, bật tài khoản thử, cấp quyền cho tài khoản dịch vụ, tạo chủ đề RTDN.
