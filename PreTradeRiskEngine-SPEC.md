# PreTradeRiskEngine（fintech-core-risk-ledger）規格書

## 1. 定位

將 **Pre-trade Risk Engine** 與 **簡化模擬撮合＋雙式記帳過帳** 收斂於同一 **Modular Monolith**：

- 同埠 Vue Demo 前台（FinTechDemo 節奏收斂）；無微服務網路開銷
- REST API ＋ demoTrace／Prometheus ＋ CONC-001 併發不變量
- 單機 `docker compose`（Postgres + Redis）可跑全棧；Pure `check` 不依賴 Docker

## 2. 請求流

```
POST /api/v1/orders (X-Idempotency-Key)
        │
        ▼
 Pre-trade Risk Guard（責任鏈）
   1. Idempotency
   2. Fat-finger（±10%）＋名目上限
   3. Rate limit
   4. Atomic Hold（memory / Redis Lua）
        │ PASS                         │ REJECT
        ▼                              ▼
 模擬撮合 Fill → 雙式過帳         risk_reject_log + HTTP 422
```

## 3. 技術棧

| 層 | 選型 |
|----|------|
| 語言 | Java 21（Record、Virtual Threads） |
| 框架 | Spring Boot 3.2 |
| 熱路徑額度 | Redis Lua（docker）／ConcurrentHashMap（memory） |
| 持久化 | PostgreSQL（docker）／H2（dev/test） |
| 埠 | **8096** |

## 4. 核心不變量

1. 任一 `journal_entry`：Σ debit = Σ credit  
2. 系統全域：Σ debit = Σ credit  
3. Atomic Hold 下不可超賣（CONC-001：10000／50×500 → 20 成 30 拒、可用額 0）

## 5. 非目標（刻意不做）

- FinTechDemo 多服務／Gateway／Kafka／獨立 Vite（本倉同埠靜態即可）
- 真實交易所撮合、清算週期、券商金流
- Spring Security／JWT（本倉聚焦風控＋帳本；前台不登入）

## 6. 驗證

- `.\scripts\check.ps1` → unit + integration  
- Case 見 `docs/testing.md`
