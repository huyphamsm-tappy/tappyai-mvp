# INTEGRATION_MAP.md — Tappy Vietnam Intelligence (TVI) Integration Seam
**Version:** 1.0 | **Ngày lập:** 06/11/2026
**Tác giả:** Antigravity (CTO TappyAI)

---

## 1. Ranh Giới Module & Kiến Trúc Tích Hợp

TVI kết nối với TappyAI theo mô hình **Pluggable Evidence Provider**:

```mermaid
flowchart TD
    subgraph TappyCore ["TAPPYAI CORE RUNTIME"]
        USER["User Query"] --> INTENT["Intent & Router\n(Luna 6.0)"]
        INTENT --> TOOL_REGISTRY["Tool Registry\n(agentTools.ts / toolRegistry.ts)"]
        TOOL_REGISTRY --> CHAT_LOOP["Agent Turn Loop\n(streamText / AI SDK)"]
        CHAT_LOOP --> SYNTHESIS["Editorial Synthesis\n(Claude Haiku 5.5 / Sonnet)"]
        SYNTHESIS --> RESPONSE["User Response"]
    end

    subgraph TVIModule ["VIETNAM INTELLIGENCE (TVI MODULE)"]
        TOOL_REGISTRY -.->|"Feature Flag TVI_ENABLED=1"| ADAPTER["tvi_search Tool\n(TviRetrievalAdapter)"]
        ADAPTER --> SEARCH_INDEX["PostgreSQL FTS + Vector Index"]
        SEARCH_INDEX --> REPO["TVI Store\n(tvi_facts, tvi_evidence, tvi_entities)"]
        ADAPTER -.->|"Data Stale / Unverified"| LIVE_CONNECTOR["Realtime Connectors\n(Gov portals, verified RSS, partner APIs)"]
    end
```

---

## 2. Đặc Tả Hợp Đồng Tích Hợp (Tool Contract: `tvi_search`)

TVI được đăng ký vào `TOOL_REGISTRY` (`src/lib/ai/agent/runtime/toolRegistry.ts`) như một Deferred Tool:

```typescript
{
  name: 'tvi_search',
  tier: 'deferred',
  category: 'research',
  security: 'read',
  capability: 'tra cứu tri thức, văn bản pháp luật, chính sách, ẩm thực, du lịch và sự kiện xác minh tại Việt Nam',
  hints: [
    'chinh sach', 'nghi dinh', 'nghi quyet', 'luat', 'quy dinh',
    'sap nhap', 'tinh thanh', 'thong ke', 'dac san', 'gia ca',
    'uy ban', 'bo y te', 'tong cuc du lich', 'viet nam'
  ]
}
```

### Input Schema (`TviQueryInput`):
```typescript
import { z } from 'zod'

export const TviQuerySchema = z.object({
  query: z.string().min(2).describe('Từ khóa hoặc câu hỏi cần tra cứu tri thức Việt Nam'),
  vertical: z.enum([
    'food', 'shopping', 'travel', 'entertainment', 'spa',
    'work', 'family', 'health', 'politics', 'society'
  ]).optional().describe('Lĩnh vực chuyên môn'),
  province: z.string().optional().describe('Tên hoặc mã tỉnh/thành phố (chuẩn hóa 34 đơn vị hành chính)'),
  freshnessMode: z.enum(['cached', 'prefer_fresh', 'live']).default('prefer_fresh'),
})
```

### Output Schema (`TviEvidenceResult`):
```typescript
export interface TviEvidenceItem {
  id: string
  fact: string
  sourceName: string
  canonicalUrl: string
  publishedAt?: string
  fetchedAt: string
  validFrom?: string
  validTo?: string
  trustScore: number       // 0 - 100
  freshnessScore: number   // 0 - 100
  conflictStatus: 'clear' | 'disputed'
}

export interface TviSearchResult {
  status: 'ok' | 'insufficient_evidence' | 'unavailable'
  evidence: TviEvidenceItem[]
  summary?: string
}
```

---

## 3. Chính Sách Fail-Open & Fallback

1. **Timeout Control:** Mọi lệnh gọi tới `tvi_search` có giới hạn cứng `timeoutMs: 1500`. Nếu vượt quá 1500ms, adapter tự động trả về `status: 'unavailable'` và ghi log metric `tvi_timeout`.
2. **Không làm gián đoạn câu trả lời:** AI Core tiếp tục sử dụng `web_search` hoặc kiến thức sẵn có để trả lời, người dùng không bao giờ nhìn thấy lỗi kỹ thuật.
3. **Kill Switch:** Đặt `TVI_ENABLED=0` trong biến môi trường sẽ ngắt hoàn toàn mọi lệnh gọi tới module TVI mà không cần restart server hoặc deploy code mới.
