# PreTradeRiskEngine（fintech-core-risk-ledger）

交易前風控 ＋ 原子預扣 ＋ 模擬撮合 ＋ 雙式記帳 — **Modular Monolith**（埠 **8096**）。

前後台做法對齊 **FinTechDemo**（demoTrace、Micrometer、標的驗證、服務探測、UI Smoke），以**同埠靜態 Vue 3**收斂（非獨立 Vite :5173）。

教學／觀測按鈕已套用 EOS **機制 6**：`/demo-nav.js`＋`demo-nav.config.json`（先探測再開；失敗提示 `bootRun`）。

## 架構一眼看懂

```
[ POST /api/v1/orders + X-Idempotency-Key ]
                    │
                    ▼
┌──────────────────────────────────────────────────────────┐
│  1. Pre-trade Risk Guard（記憶體 / Redis 原子風控）        │
│     • 冪等 → 肥手指 ±10% → 頻率限制 → Atomic Hold         │
└──────┬───────────────────────────────────┬───────────────┘
       │ PASS                              │ REJECT → 422
       ▼                                   ▼
┌─────────────────────────────┐   ┌────────────────────┐
│ 2. Simulated Match + Ledger │   │ risk_reject_log    │
│  借：用戶可用資金            │   └────────────────────┘
│  貸：交割應付／持倉          │
└─────────────────────────────┘
```

## 快速開始

```powershell
# 驗證（免 Docker）
.\scripts\check.ps1

# 本機（H2 + memory Hold + 同埠前台）
.\gradlew.bat bootRun
# 或 IntelliJ：先 .\scripts\fix-intellij-run.ps1，再 Run「bootRun (Gradle)」
# 說明：docs/IntelliJ-IDE-啟動設定.md（勿對 *Application 綠箭頭）
# Demo:     http://localhost:8096/
# UI Smoke: http://localhost:8096/test/runner.html
# Swagger:  http://localhost:8096/swagger-ui.html

# 全棧（Postgres + Redis Lua）
docker compose up -d
$env:SPRING_PROFILES_ACTIVE = 'docker'
.\gradlew.bat bootRun
```

種子帳戶：`DEMO-001`（開機後查 `/api/v1/accounts/1/snapshot`，id 以實際為準），初始資金 **10,000**。

### 下單範例

```powershell
curl -s -X POST http://localhost:8096/api/v1/orders `
  -H "Content-Type: application/json" `
  -H "X-Idempotency-Key: demo-1" `
  -d "{\"tradingAccountId\":1,\"symbol\":\"AAPL\",\"side\":\"BUY\",\"quantity\":1,\"price\":180}"
```

## 面試亮點（CONC-001）

帳戶資金 10,000，50 執行緒各下 500：

| 結果 | 期望 |
|------|------|
| 成交 | 20 |
| 拒絕 | 30 |
| Hold 可用額 | 0 |
| Σ debit = Σ credit | true |

整合測試：`ConcurrentOrderInvariantIntegrationTest`。

## 文件入口

| 文件 | 說明 |
|------|------|
| [PreTradeRiskEngine-SPEC.md](PreTradeRiskEngine-SPEC.md) | 權威規格 |
| [docs/architecture.md](docs/architecture.md) | 模組與責任鏈 |
| [docs/資料庫設計.md](docs/資料庫設計.md) | 雙式記帳表 |
| [docs/testing.md](docs/testing.md) | Case ID |
| [API規格書.md](API規格書.md) | REST 契約 |
| [CLAUDE.md](CLAUDE.md) | 薄專案規則（EOS） |

## EOS

- 繼承 eos-minimal **0.1.29**
- `eos-adoption: template` · `demo-presentation: off`（無前端）
