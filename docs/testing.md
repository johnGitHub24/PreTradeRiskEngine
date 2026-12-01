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
| TRACE-001 | unit | `code-trace.json` methods 反射可解析 |
| VAL-001 | unit | `@ValidSymbol` 格式（對齊 FinTechDemo） |
| ORDER-001／002、SNAP-001、MKT-001 | UI Smoke | `/test/runner.html`（bootRun 後） |

## 成對關係

| 行為 | Unit | Integration |
|------|------|-------------|
| 肥手指 | RISK-002 | ORDER-002 |
| 過帳平衡 | LEDGER-001 | ORDER-001／CONC-001 |
| 原子預扣 | HOLD-001 | CONC-001 |

## Runtime Smoke／操作手冊（真開埠 ≠ check）

| 項目 | 指令 | 說明 |
|------|------|------|
| L1 UI Smoke | `bootRun` → `/test/runner.html` | 瀏覽器 ORDER／SNAP／MKT |
| **操作手冊（機制 5）** | `bootRun` → `.\docs\run-manual.ps1` | 自動截圖＋紅框；產物 `docs/manual/`；重啟後 `/manual/操作手冊.html` |

## Performance

CONC-001 即本倉「高併發資金零誤差」基準；無外部 k6 門檻（可選手動對 bootRun 壓測）。
