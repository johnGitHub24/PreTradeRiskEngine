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
| LEDGER-002 | unit＋integration | 預扣成功後過帳失敗 → 預扣退回、訂單 `REJECTED`／`R_INTERNAL_ERROR`、無成交分錄；memory 與 redis 兩種模式（`OrderServiceCompensationTest`／`LedgerCompensationIntegrationTest`／`RedisLedgerCompensationIntegrationTest`） |
| HOLD-004 | unit | 帶憑證預扣退回只兌現一次（循序 3 次、8 執行緒併發、結清後、從未預扣）；memory＋redis 共用 `HoldRefContract` |
| HOLD-005 | unit＋integration | 逾時 PENDING 回收：退回預扣一次、標 `R_PENDING_TIMEOUT`；未逾時不動、預扣前崩潰不多退、併發清掃與重跑只退一次（`PendingOrderRecoveryServiceTest`／`PendingOrderRecoveryIntegrationTest`） |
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
| 過帳失敗補償預扣 | LEDGER-002 | LEDGER-002（memory＋redis） |
| 預扣憑證退回冪等 | HOLD-004（memory＋redis） | 由 LEDGER-002／HOLD-005 走同一退回方法 |
| 逾時 PENDING 回收 | HOLD-005 | HOLD-005 |

Fixture：`docs/test-data/hold/HOLD-002.json`、`HOLD-003.json`、`HOLD-004.json`；`docs/test-data/order/CONC-002.json`、`IDEM-001.json`、`IDEM-002.json`、`LEDGER-002.json`、`HOLD-005.json`（金額以字串保存，避免 JSON double 失真）。

測試設定 `risk.recovery.enabled=false`（`src/test/resources/application.yml`）：關掉啟動／定時清掃，HOLD-005 由測試手動觸發，避免背景排程搶先。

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
| Failure／Compensation | LEDGER-002 | `OrderServiceCompensationTest`／`LedgerCompensationIntegrationTest`／`RedisLedgerCompensationIntegrationTest` | 開戶 10000、FUND 1@500，過帳換成丟例外的假物件 → 呼叫端拿到原例外、可用額度回到 10000、訂單 `REJECTED`／`R_INTERNAL_ERROR`、本帳戶 0 張成交分錄；同 key 重送回同一 422 且不再預扣 | 成對（integration 跑 memory 與 redis 兩種預扣） |
| Failure／Compensation | HOLD-004 | `InMemoryAtomicHoldServiceTest`／`RedisLuaAtomicHoldServiceTest` | 憑證預扣 500 → 同憑證再扣不重複；退 3 次只退 1 次；再扣後 8 執行緒同時退 → 恰 1 成功；結清後退回為 false；從未預扣的憑證退回為 false | unit-layer-only：退回語意只在預扣實作內，整合層由 LEDGER-002／HOLD-005 走同一方法 |
| Crash Recovery | HOLD-005 | `PendingOrderRecoveryServiceTest`／`PendingOrderRecoveryIntegrationTest` | 寫入 10 分鐘前的 PENDING（有預扣／無預扣）＋剛建立的 PENDING（有預扣）→ 4 執行緒同時清掃：合計收 2 筆、可用 9000→9500、新單仍 PENDING；重跑收 0 筆、額度不變；單元層另驗「掃描時 PENDING、鎖到時已 FILLED」不退款 | 成對 |
| Kafka | — | — | **N/A**：無 Kafka 依賴、無 `@KafkaListener`（撮合為同步模擬） | — |
| Security | — | — | **N/A**：無 Spring Security／認證授權（`tradingAccountId` 由請求帶入，教學 Demo 不做身分） | — |

### 這批測試抓到並修掉的真 bug

| # | Case | 修正前症狀 | 修正 |
|---|------|------------|------|
| 1 | CONC-002 | `risk.hold.mode=redis` 時應用**根本起不來**：`RedisHoldConfig` 自建 `stringRedisTemplate` 與 `DataRedisAutoConfiguration` 同名 → `BeanDefinitionOverrideException` | 移除重複 bean，沿用自動組態 |
| 2 | HOLD-003 | Redis Lua 以 `tonumber` 運算（double）→ `12345678901.2345` 扣 3 次 `0.0001` 變成 `12345678901.234`（少了 0.0002） | 改存整數最小單位（×10⁴），`DECRBY`／`INCRBY` 整數運算；key 改為 `hold:account:{id}:available:minor`；超過 4 位小數直接拒絕 |
| 3 | IDEM-002 | 同 key 8 併發：輸家撞唯一索引 → `DataIntegrityViolationException` 外漏成 **500**；且輸家在寫單前已先預扣（依程式路徑推斷資金外漏） | 先以短交易 `saveAndFlush` 寫 PENDING 搶 key（唯一索引仲裁），搶到才跑風控／預扣／撮合／過帳；輸家輪詢等贏家完成後回同一結果（`replayed=true`） |

| 4 | LEDGER-002 | 預扣成功後過帳失敗：DB 回滾、訂單被標 `R_INTERNAL_ERROR`，但記憶體／Redis 預扣**沒有退回** → 可用額度永久少 500（memory、redis 兩種模式皆 10000→9500） | 預扣改以冪等鍵為憑證（memory：憑證表與扣減同一 `compute`；redis：Hash `hold:account:{id}:holds:minor`＋Lua `HGET/HDEL/INCRBY`）；失敗補償另開交易鎖列、仍 `PENDING` 才退回再標拒絕；成交提交後結清憑證 |
| 5 | HOLD-005 | 程序在佔鍵後、終態前崩潰 → 訂單永久 `PENDING`（同 key 重送一直 409），預扣永不退回 | 新增 `PendingOrderRecoveryService`＋`PendingOrderRecoveryScheduler`（啟動一次＋固定間隔）：掃逾時 PENDING，逐筆 `SELECT … FOR UPDATE` 重驗後憑證退回、標 `R_PENDING_TIMEOUT`；下單第二段也先鎖列並確認仍 `PENDING`，與回收互斥 |

HOLD-002（Lua 原子性）與 IDEM-001 的資金面：修正前即綠，**只缺測試**。
驗證：前三項修正逐一暫時還原 → HOLD-003、CONC-002、IDEM-002（unit＋integration）轉紅；復原後全綠。
第 4、5 項先寫測試、只放上空殼 API（退回回 false、回收回 0）→ LEDGER-002（unit＋memory＋redis）、HOLD-004（memory＋redis）、HOLD-005（unit＋integration）共 7 個測試轉紅（額度 9500≠10000、9000≠9500、回收 0≠2）；實作後全綠。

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
| LEDGER-002、HOLD-004／005 | 僅 Gradle | 需注入失敗的過帳或偽造逾時 PENDING，真開埠無法從 HTTP 觸發 |

Runner 頁尾另有唯讀表「風險情境測試（由 gradlew check 整合測試驗證）」，資料來源 `static/test/risk-cases.json`（含 HOLD-001、ORDER-003 與 Kafka／Security N/A），與 §風險情境測試同步。

## Performance

CONC-001 即本倉「高併發資金零誤差」基準；無外部 k6 門檻（可選手動對 bootRun 壓測）。
