# Giá Google Play và kế hoạch Play Billing (29/11/2026)

Quyết định của anh Huy (29/11): **Google Play dùng đúng giá iOS**. Chưa quyết: có làm đợt Play Billing hay không.

## Giá (chưa gồm thuế, như iOS)

| Hiển thị trong app | Mã sản phẩm đề xuất (cùng mã iOS, SUY LUẬN từ mã iOS) | Mỹ (đô) | Việt Nam (đồng) | Loại |
|---|---|---|---|---|
| MoMo (7 ngày) | `tappy_pip_1w` | 0,99 | 25.000 | mua một lần, KHÔNG tự gia hạn, một lần mỗi tài khoản |
| Coco 1 tháng | `tappy_momo_1m` | 9,99 | 225.000 | thuê bao tự gia hạn 1 tháng |
| Tappy 1 tháng | `tappy_promax_1m` | 12,99 | 299.000 | thuê bao tự gia hạn 1 tháng |
| Coco 3 tháng | `tappy_coco_3m` | 29,99 | 599.000 | thuê bao tự gia hạn 3 tháng |
| Tappy 3 tháng | `tappy_promax_3m` | 34,99 | 799.000 | thuê bao tự gia hạn 3 tháng |

- Giá ở Play Console do anh đặt; mã Android **không ghi số tiền**, lấy giá từ Google Play theo quốc gia (`PlanPriceProvider`, hiện trả null nên màn Gói ghi "Giá hiển thị khi Google Play sẵn sàng").
- Dùng cùng mã sản phẩm với iOS để máy chủ web ánh xạ gói theo một bảng. Bảng ánh xạ mã iOS → gói nằm ở web (chưa đối chiếu từng dòng); cần web xác nhận trước khi tạo sản phẩm Play.
- Không ghi "rẻ hơn ở web" ở bất kỳ đâu trong app (luật Google Play).

## Để mua được gói trên Android còn thiếu (ngoài tầm Android)

1. Anh tạo 5 sản phẩm trên Play Console (thuê bao + sản phẩm một lần cho gói 7 ngày) và một bản thử nội bộ.
2. **Web thêm API xác nhận mua Google Play** (tương tự phần iOS đã có), vì Android không tự quyết quyền lợi gói. Em không sửa web; sẽ ghi yêu cầu vào `docs/uat/ANDROID-REQUESTS.md` của cây web khi anh cho phép chạm cây đó.
3. Android: thêm thư viện `com.android.billingclient:billing-ktx` (cần tải qua Gradle), cài `PlayStorePriceProvider`, luồng mua → gửi `purchaseToken` lên API ở bước 2 → đọc lại `/api/subscription`. Khôi phục giao dịch khi mở app. Khách chạm mua thì mở đăng nhập (đã có).
4. Thử bằng tài khoản thử của Google Play (license testers) trên bản nội bộ; không thể thử bằng bản debug.

## Việc đang chờ anh

- Có làm Play Billing (bước 3) không. Nếu có: em cần anh cho phép tải thư viện Billing và cho phép ghi yêu cầu vào cây web.
- Số bản đang live trên Play (ghi chú trong mã: 12 / 1.0.0).
