# Vexere API: điều cần anh Huy cung cấp để nối giá + chỗ realtime (5/12/2026)

Hiện trạng (đã kiểm trong repo): chỉ có khung adapter `src/lib/providers/realtime/skeletons.ts` (`vexereAdapter`, trả `unsupported`), tên biến `VEXERE_API_KEY`, `VEXERE_API_BASE_URL`, cờ `CCP_REALTIME_VEXERE`. `.env.local` không có giá trị nào của ba biến này. Không có tài liệu endpoint trong repo (kênh chính thức: daily.vexere.com, "Tích hợp hệ thống - API").

Cần anh Huy cung cấp (không dán key vào chat; đặt vào Vercel và `.env.local`):
1. Tài liệu API Vexere (hợp đồng đã ký).
2. Endpoint gốc (`VEXERE_API_BASE_URL`) và cách xác thực (header nào, loại token, có hết hạn không).
3. Lược đồ tìm chuyến: tham số tuyến (area id hay mã ga/bến/sân bay), ngày, số khách; kết quả: giờ, hãng/nhà xe, giá, số chỗ còn.
4. Bật cho loại nào: máy bay, tàu, xe khách (từng loại có thể khác API).
5. API key (`VEXERE_API_KEY`), môi trường thử nếu có.

Khi có tài liệu chỉ cần viết phần `search` / `recheck` của `vexereAdapter` (ánh xạ lược đồ -> SearchResult); hợp đồng, cờ, bộ chọn và test không đổi. Mã vùng (area id) trong `src/lib/geo/vnAirports.ts` đã đọc từ chính Vexere nên có thể dùng làm đầu vào tuyến.
