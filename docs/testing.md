# 測試設計

驗證入口：`.\scripts\check.ps1` → `gradlew check`＝**unit** + **integration**（`@Tag("integration")`）。

## Case 一覽

| Case ID | 層 | 說明 |
|---------|----|------|
| RISK-001 | unit | 責任鏈中途拒絕不再往下（`PreTradeRiskGuardTest`） |
| RISK-002 | unit | 肥手指 ±10%（`FatFingerRuleTest`） |
| HOLD-001 | unit | 併發預扣不超賣（`InMemoryAtomicHoldServiceTest`） |
| LEDGER-001 | unit | 過帳借貸合計相等（`LedgerPostingServiceTest`） |
| BOOT-001 | unit | StartupInfoLogger no-op |
| ORDER-001 | integration | Happy Path FILLED + ledgerBalanced |
| ORDER-002 | integration | 肥手指 422 |
| ORDER-003 | integration | 冪等重送同一 orderId |
| CONC-001 | integration | 10000／50×500 → 20 成 30 拒、餘額 0、Σ借=Σ貸 |
| HOLD-002 | unit | Redis Lua 預扣 50 執行緒 × 500 對 10000 → 恰 20 成功、餘額 0（`RedisLuaAtomicHoldServiceTest`，內嵌 Redis） |
| HOLD-003 | unit | Redis 大額＋4 位小數預扣不漂移、不透支（同上；unit-layer-only，理由見風險情境表） |
| CONC-002 | integration | `risk.hold.mode=redis`＋內嵌 Redis：50×500 → 20 FILLED／30 REJECTED、餘額 0、Σ借=Σ貸（`RedisHoldConcurrencyIntegrationTest`） |
| IDEM-001 | unit＋integration | 同 key 循序重送：只扣一次、1 訂單 1 分錄、第二次 `replayed=true`；被拒 key 重送回同一 422 |
| IDEM-002 | unit＋integration | 同 key 8 併發：全 201、單一 orderId、無 5xx、餘額只扣一次（`OrderIdempotencyIntegrationTest`／`OrderServiceIdempotencyTest`） |
| TRACE-001 | unit | `code-trace.json` methods 反射可解析 |
| VAL-001 | unit | `@ValidSymbol` 格式（對齊 FinTechDemo） |
| ORDER-001／002、SNAP-001、MKT-001、CONC-001、IDEM-001／002 | UI Smoke | `/test/runner.html`（bootRun 後） |

## 成對關係

| 行為 | Unit | Integration |
|------|------|-------------|
| 肥手指 | RISK-002 | ORDER-002 |
| 過帳平衡 | LEDGER-001 | ORDER-001／CONC-001 |
| 原子預扣 | HOLD-001 | CONC-001 |
| 原子預扣（Redis） | HOLD-002 | CONC-002 |
| 冪等循序重送 | IDEM-001 | IDEM-001 |
| 冪等併發搶 key | IDEM-002 | IDEM-002 |

Fixture：`docs/test-data/hold/HOLD-002.json`、`HOLD-003.json`；`docs/test-data/order/CONC-002.json`、`IDEM-001.json`、`IDEM-002.json`（金額以字串保存，避免 JSON double 失真）。

## 風險情境測試（EOS `testing.md` §風險情境測試）

| 種類 | Case | 測試類別 | 驗證 | 層 |
|------|------|----------|------|----|
| Concurrency | HOLD-001 | `InMemoryAtomicHoldServiceTest` | 併發預扣同一帳戶 → 可用額度不為負（不超賣） | 成對（unit） |
| Concurrency | CONC-001 | `ConcurrentOrderInvariantIntegrationTest` | 自建帳戶 10000、50 筆 × 500 虛擬執行緒同時下單 → 恰 20 FILLED／30 REJECTED、可用餘額 0、Σ借＝Σ貸 | 成對（integration） |
| Concurrency | HOLD-002 | `RedisLuaAtomicHoldServiceTest` | 內嵌 Redis（免 Docker）上 50 執行緒 × 500 搶 10000 → 恰 20 成功、可用 0 | 成對（unit） |
| Concurrency | HOLD-003 | `RedisLuaAtomicHoldServiceTest` | `12345678901.2345` 連扣 3 次 `0.0001` → 精確 `…2342`；超額不扣；剛好扣完歸 0 | unit-layer-only：精度屬 Redis 儲存格式，HTTP 層金額上限擋不到此量級 |
| Concurrency | CONC-002 | `RedisHoldConcurrencyIntegrationTest` | `risk.hold.mode=redis` 全流程 50×500 → 20 FILLED／30 REJECTED、Redis 可用 0、該帳戶 20 分錄、Σ借＝Σ貸＝10000 | 成對（integration） |
| Idempotency | ORDER-003 | `OrderHappyPathIntegrationTest` | 同 `X-Idempotency-Key` 送兩次 → 皆 201、同一 orderId、狀態 FILLED | integration-only（回應層；資金層由 IDEM-001 補） |
| Idempotency | IDEM-001 | `OrderServiceIdempotencyTest`／`OrderIdempotencyIntegrationTest` | 循序重送 → 可用 9500、1 訂單、1 分錄、借貸各 500；第二次 `replayed=true`；被拒 key 重送 → 同一 422 規則碼、不重跑風控 | 成對 |
| Idempotency | IDEM-002 | `OrderServiceIdempotencyTest`／`OrderIdempotencyIntegrationTest` | 8 併發同 key（雙 CountDownLatch 同時放行）→ 全 201、無 5xx、單一 orderId、恰 1 筆非 replay、資金只扣一次；單元層：撞唯一索引時不碰風控／預扣 | 成對 |
| Kafka | — | — | **N/A**：無 Kafka 依賴、無 `@KafkaListener`（撮合為同步模擬） | — |
| Security | — | — | **N/A**：無 Spring Security／認證授權（`tradingAccountId` 由請求帶入，教學 Demo 不做身分） | — |

### 這批測試抓到並修掉的真 bug

| # | Case | 修正前症狀 | 修正 |
|---|------|------------|------|
| 1 | CONC-002 | `risk.hold.mode=redis` 時應用**根本起不來**：`RedisHoldConfig` 自建 `stringRedisTemplate` 與 `DataRedisAutoConfiguration` 同名 → `BeanDefinitionOverrideException` | 移除重複 bean，沿用自動組態 |
| 2 | HOLD-003 | Redis Lua 以 `tonumber` 運算（double）→ `12345678901.2345` 扣 3 次 `0.0001` 變成 `12345678901.234`（少了 0.0002） | 改存整數最小單位（×10⁴），`DECRBY`／`INCRBY` 整數運算；key 改為 `hold:account:{id}:available:minor`；超過 4 位小數直接拒絕 |
| 3 | IDEM-002 | 同 key 8 併發：輸家撞唯一索引 → `DataIntegrityViolationException` 外漏成 **500**；且輸家在寫單前已先預扣（依程式路徑推斷資金外漏） | 先以短交易 `saveAndFlush` 寫 PENDING 搶 key（唯一索引仲裁），搶到才跑風控／預扣／撮合／過帳；輸家輪詢等贏家完成後回同一結果（`replayed=true`） |

HOLD-002（Lua 原子性）與 IDEM-001 的資金面：修正前即綠，**只缺測試**。
驗證：三項修正逐一暫時還原 → HOLD-003、CONC-002、IDEM-002（unit＋integration）轉紅；復原後全綠。

## Runtime Smoke／操作手冊（真開埠 ≠ check）

| 項目 | 指令 | 說明 |
|------|------|------|
| L1 UI Smoke | `bootRun` → `/test/runner.html` | 瀏覽器 ORDER／SNAP／MKT＋風險情境 CONC-001／IDEM-001／IDEM-002 |
| **操作手冊（機制 5）** | `bootRun` → `.\docs\run-manual.ps1` | 自動截圖＋紅框；產物 `docs/manual/`；重啟後 `/manual/操作手冊.html` |

### 風險情境在前台（UI Runner）

每案先 `POST /api/v1/demo/accounts?funds=10000` 開新帳戶，不污染 DEMO-001，同一個 bootRun 內可重跑。

| Case | Runner | 說明 |
|------|--------|------|
| CONC-001 | 可執行 | `Promise.all` 50 筆 FUND 1@500（各自 key）→ 20×201 FILLED、30×422、無 5xx；快照 available 0、filledCount 20、rejectedCount 30、ledgerBalanced |
| IDEM-001 | 可執行 | 同 key 依序 2 次 → 同 orderId、replayed false→true、available 9500、filledCount 1；肥手指 key 重送 → 兩次皆 422 R_FAT_FINGER（分錄張數只在 Gradle） |
| IDEM-002 | 可執行 | 同 key 8 筆併發 → 8×201、單一 orderId、恰 1 筆非 replay、available 9500、filledCount 1 |
| HOLD-002／003、CONC-002 | 僅 Gradle | 需 `risk.hold.mode=redis`（內嵌 Redis），預設 bootRun 為 memory |

Runner 頁尾另有唯讀表「風險情境測試（由 gradlew check 整合測試驗證）」，資料來源 `static/test/risk-cases.json`（含 HOLD-001、ORDER-003 與 Kafka／Security N/A），與 §風險情境測試同步。

## Performance

CONC-001 即本倉「高併發資金零誤差」基準；無外部 k6 門檻（可選手動對 bootRun 壓測）。
