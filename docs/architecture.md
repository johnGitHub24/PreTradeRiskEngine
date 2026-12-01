# 架構（PreTradeRiskEngine）

## Modular Monolith 分層

| 模組 | 套件 | 職責 |
|------|------|------|
| Risk Guard | `risk` / `risk.chain` | 責任鏈：冪等、肥手指、頻率、Hold |
| Atomic Hold | `hold` | `memory` 或 Redis Lua 原子預扣 |
| Matching | `matching` | 模擬立即全成 → `FillEvent` |
| Ledger | `ledger` | journal_entry + ledger_line 雙式過帳 |
| Order | `order` | 編排與 REST |
| Account | `account` | 開戶入金、快照查詢 |

Controller **不**直呼 Repository；交易邊界在 Service。

## Entity／DTO 寫法（專案原則）

權威宣告：薄規則 `CLAUDE.md`／`AGENTS.md`「Entity／DTO 寫法原則」。

| 類型 | 寫法 |
|------|------|
| JPA Entity | Lombok `@Getter`／`@Setter`／`@NoArgsConstructor(PROTECTED)`；勿 record、勿 `@Data` |
| DTO／demoTrace／API 回應 | Java `record` |

對齊 FinTechDemo `OrderEntity`。

## 責任鏈順序（@Order）

1. `IdempotencyRule` — 鍵必填（重複鍵由 OrderService 短路）
2. `FatFingerRule` — 偏離基準價 > ±10% 或名目超限
3. `RateLimitRule` — 每帳戶每秒上限
4. `AtomicHoldRule` — 額度原子預扣

新增規則：實作 `RiskRule` + `@Component` + `@Order`。

## Hold 雙實作

| mode | 條件 | 實作 |
|------|------|------|
| `memory`（預設） | Pure check／本機 | `InMemoryAtomicHoldService`（`ConcurrentHashMap.compute`） |
| `redis` | `docker` profile | `RedisLuaAtomicHoldService`（Lua 檢查+扣減） |

契約相同，規則鏈無分支。

## 雙式記帳語意

開戶入金：

- 借 `SYSTEM_BANK`（資產）
- 貸 `ACC-{id}:CASH`（客戶可用資金・負債）

買入成交：

- 借 `ACC-{id}:CASH`
- 貸 `ACC-{id}:POSITION`（交割應付／持倉）

不變量：任一憑證與全域 Σ借 = Σ貸。

## 前後台（對齊 FinTechDemo 做法、同埠收斂）

| FinTechDemo | 本倉 |
|-------------|------|
| Vite Vue :5173 + Gateway | 同埠靜態 Vue 3 ESM（`/vendor/vue.esm-browser.js`） |
| axios + JWT | `fetch` + `X-Idempotency-Key`（無 Security） |
| demoTrace hops（多服務埠） | demoTrace hops（責任鏈模組，埠 8096） |
| Micrometer + Prometheus | `risk_ledger.orders.*` → `/actuator/prometheus` |
| `@ValidSymbol` | 同名驗證（允許英數含 2330） |
| ServiceStatusPanel | 首頁精簡服務探測列 |
| code-trace hover | `/code-trace.json` + TRACE-001 |
| `demoLinks.js`／`demoNav.js` 教學按鈕 | **EOS 機制 6**：`/demo-nav.js`＋`/demo-nav.config.json`（先 probe 再開＋`startHint`） |

## 執行時設定

- Virtual Threads：`spring.threads.virtual.enabled=true`
- 埠：8096
- 無 Security（刻意）；有同埠 Demo 前台
