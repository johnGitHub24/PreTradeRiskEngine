# API 規格書

Base：`http://localhost:8096`

## POST /api/v1/orders

下單（事前風控 → 撮合 → 過帳）。

| Header | 必填 | 說明 |
|--------|------|------|
| `X-Idempotency-Key` | 是 | 冪等鍵 |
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
| 201 | `status=FILLED` |
| 422 | 風控拒絕（`ruleCode`：`R_FAT_FINGER`／`R_INSUFFICIENT_FUNDS`／…） |
| 400 | 驗證失敗 |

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
