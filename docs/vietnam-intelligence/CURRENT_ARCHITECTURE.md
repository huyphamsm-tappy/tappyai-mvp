# CURRENT_ARCHITECTURE.md — TappyAI Baseline Architecture Audit
**Ngày hoàn thành P0 Audit:** 06/11/2026
**Worktree:** `D:\TappyAI-wt\wt-vietnam-intelligence`
**Branch:** `feat/vietnam-intelligence` (HEAD: `33cef8b5460d0c261255f14425b2cee63fa5a6d1`)
**Origin Remote:** `git@github.com:huyphamsm-tappy/tappyai-mvp.git`
**Auditor:** Antigravity (CTO & Principal Software Architect)

---

## 1. Xác thực Source-of-Truth & Trạng thái Git

- **Canonical Repository:** `D:\Claude\Projects\TappyAI\tappyai-mvp`
- **TVI Worktree:** `D:\TappyAI-wt\wt-vietnam-intelligence` (được tạo độc lập từ `origin/main` commit `33cef8b`)
- **Trạng thái Git:** Sạch (`working tree clean`), không sửa đè bất kỳ file nào trên `main`, production hay mobile worktrees.
- **Node Environment:** Next.js 14.x App Router, TypeScript 5.x, Vitest v4.1.9.

---

## 2. Bản đồ Hạ Tầng AI & Điểm Neo Tích Hợp (Integration Seam)

### 2.1. Bộ Não AI Multi-Provider (`src/lib/ai/llm/`)
- **Registry (`src/lib/ai/llm/registry.ts`):** Hỗ trợ 5 providers (`claude`, `openai`, `gemini`, `grok`, `deepseek`).
- **OpenAI Adapter (`src/lib/ai/llm/providers/openai.ts`):** Phục vụ model `gpt-6-luna` (định danh "Luna 6.0") cho vai trò chat nhanh và tra cứu thông thường.
- **Claude Adapter (`src/lib/ai/llm/providers/claude.ts`):** Phục vụ Claude Haiku / Sonnet. Đã có sẵn capability `createHaiku55AgentModel` kích hoạt qua biến môi trường `AGENT_MODEL=haiku55`.
- **Router (`src/lib/ai/llm/routing/`):** Chạy shadow-routing P1, phân bổ các role `fast`, `smart`, `planning`, `vision`.

### 2.2. Tool Registry & Ranh giới mở rộng (`src/lib/ai/agent/runtime/toolRegistry.ts`)
Hệ thống quản lý công cụ hiện tại chia làm 2 tầng:
1. **Core Tools (mang full schema mỗi lượt):**
   - `web_search`: tìm kiếm tổng quát Google/Serper
   - `read_page`: cào bóc tách nội dung trang an toàn
   - `search_places`: tra cứu địa điểm Google Maps / OSM
2. **Deferred Tools (chỉ nạp khi có intent hoặc hints phù hợp):**
   - `search_products`, `get_hotel_prices`, `get_flight_prices`, `get_transport_options`, `get_trip_data`, `get_weather`, `get_gold_price`, `get_news`, `get_now_showing`, `get_movie_showtimes`, `request_action`.

> [!IMPORTANT]
> **Điểm neo tích hợp chính xác (The Exact Seam):**
> TVI sẽ tích hợp thông qua công cụ Deferred Tool mới: `tvi_search`.
> Tool này sẽ trả về dữ liệu chuẩn `TviEvidence[]` có provenance, timestamp, trust score và freshness score mà không can thiệp vào prompt lõi hoặc UI layout.

---

## 3. Kiến trúc Luồng Dữ Liệu & Prompt Caching

- **System Prompt (`src/lib/ai/promptBuilder.ts`):**
  - Tách đôi thành `shared` (bất biến, byte-stable cho Anthropic/OpenAI prompt cache ~11k tokens) và `dynamic` (chứa thời gian thực, vị trí GPS, ngữ cảnh hội thoại).
  - Có sẵn cờ `CONSULT_GENERAL_ASSISTANT`: khi bật, Tappy chuyển từ AI giới hạn 5 lĩnh vực sang Trợ lý AI Phổ Quát, trả lời kiến thức, khoa học, lập trình, dịch thuật, phân tích.
- **Lớp bảo vệ An Toàn Deterministic (`src/lib/security/safetyGuard.ts`):**
  - Lớp cổng chặn cứng tiền-LLM (Pre-LLM Gateway) cho 5 Vùng Đỏ: Ma túy/Vũ khí, Khiêu dâm/Bán dâm, Chủ quyền/Pháp luật hình sự, Cá độ/Lừa đảo, Tự hại/Tự tử (kèm hotline 111, 115).
  - Tiết kiệm 100% token LLM khi gặp câu hỏi độc hại.

---

## 4. Xác nhận Nguyên tắc Bất Khả Xâm Phạm của TVI

Theo đặc tả TVI v1.0:
1. **Không tạo AI Agent mới:** TVI là module thu thập và cung cấp tri thức (`TviRetrievalAdapter`).
2. **Fail-Open:** Nếu TVI timeout (>1200ms) hoặc gặp lỗi, hệ thống Tappy chính bỏ qua TVI và fallback sang web_search thông thường.
3. **Feature Flag:** Biến `TVI_ENABLED=1` kiểm soát hoàn toàn việc bật/tắt module.
