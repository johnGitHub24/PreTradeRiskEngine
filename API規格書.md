# API 規格書

Base：`http://localhost:8096`

## POST /api/v1/orders

下單（事前風控 → 撮合 → 過帳）。

| Header | 必填 | 說明 |
|--------|------|------|
| `X-Idempotency-Key` | 是 | 冪等鍵（空白 → 422 `R_IDEMPOTENCY`）；同 key 只成交／扣款一次 |
| `Content-Type` | 是 | `application/json` |

Request：

```json
{
  "tradingAccountId": 1,
  "symbol": "AAPL",
  "side": "BUY",
  "quantity": 1,
  "price": 180
}
```

| 狀態 | 語意 |
|------|------|
| 201 | `status=FILLED`；`replayed=false` 表示本次真的成交，`replayed=true` 表示同 key 重送、沿用原訂單（未重複扣款，`demoTrace` 為 null） |
| 422 | 風控拒絕（`ruleCode`：`R_FAT_FINGER`／`R_INSUFFICIENT_FUNDS`／…）；**被拒的 key 重送回同一 422**（不重跑風控） |
| 409 | `Idempotency Key In Progress`：同 key 的第一筆仍在處理中且等待逾時（約 5 秒），稍後以同 key 重送即可 |
| 400 | 驗證失敗 |
| 500 | 處理中途意外失敗（例：過帳失敗）：**已預扣的額度退回**，訂單標記 `R_INTERNAL_ERROR`（`status=REJECTED`），同 key 重送回 422 該碼 |

Response 欄位（節錄）：`orderId`、`status`（`PENDING`／`FILLED`／`REJECTED`）、`journalEntryId`、`demoTrace`、`replayed`。

**冪等語意（契約變更）：**

1. 新 key：先以短交易寫入 `PENDING` 訂單搶下 key（DB 唯一索引仲裁），搶到者才執行風控 → 預扣 → 撮合 → 過帳。
2. 同 key 併發：輸家不預扣、不跑風控，等贏家完成後回相同結果（201＋`replayed=true` 或同一 422）。
3. 舊行為差異：以前被拒的 key 重送回 201＋REJECTED body，現改回 422；以前併發同 key 可能 500。

`GET /api/v1/orders` 可能短暫看到 `status=PENDING` 的訂單。

**逾時 PENDING 回收（契約變更）：** 程序中途崩潰留下的 `PENDING`，超過 `risk.recovery.pending-timeout`（預設 `PT2M`）後由背景回收（啟動時一次＋每 `risk.recovery.sweep-interval`，預設 `PT30S`）：退回預扣、改為 `status=REJECTED`／`rejectCode=R_PENDING_TIMEOUT`。之後同 key 重送回 422 `R_PENDING_TIMEOUT`（以前會一直 409）。新的設定鍵：`risk.recovery.enabled`／`pending-timeout`／`sweep-interval`／`batch-size`（環境變數 `RISK_RECOVERY_ENABLED`／`RISK_RECOVERY_PENDING_TIMEOUT`／`RISK_RECOVERY_SWEEP_INTERVAL`）。

## GET /api/v1/orders?tradingAccountId=

訂單列表（新→舊）。

## GET /api/v1/accounts/{id}/snapshot

回傳 `available`、`sumDebits`、`sumCredits`、`ledgerBalanced`、`filledCount`、`rejectedCount`。

## GET /api/v1/accounts/by-code/{code}

依代號查帳戶（種子 `DEMO-001`）。

## GET /api/v1/market/symbols

標的與基準價（前台下拉）。

## POST /api/v1/demo/accounts?funds=10000

開示範帳戶（併發演示用）。

## 其他

- 首頁 Demo：`/`
- UI Smoke：`/test/runner.html`
- Swagger UI：`/swagger-ui.html`
- Health：`/actuator/health`
- Prometheus：`/actuator/prometheus`
