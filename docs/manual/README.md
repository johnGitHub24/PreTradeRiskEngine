# 操作手冊（自動截圖 · EOS 機制 5）

真開埠後由 Puppeteer 依劇本操作畫面、紅框標註並產出 HTML／Markdown。

## 產生

```powershell
.\gradlew.bat bootRun          # 另開終端，等 :8096 UP
.\docs\run-manual.ps1          # 或 -Headed / -Open / -InstallDeps
.\gradlew.bat bootRun          # 重啟後前台「操作手冊」才是新版（processResources）
```

## 產物

| 路徑 | 說明 |
|------|------|
| `操作手冊.html` / `操作手冊.md` | 教學本文（含截圖） |
| `shots/*.png` | 步驟截圖；`00-overview.png` 為導覽圖 |
| `shots/_fail-*.png` | 失敗除錯用（不進 jar） |

劇本：`flows.mjs`。畫面 `data-testid` 改名後重跑會失敗並留 `_fail`，避免手冊悄悄過期。

## 名詞小辭典

首頁導覽 `nav-glossary`（/docs/glossary.html）與 `nav-manual` 並排；手冊內遇到不熟的名詞，回該頁對照。新增劇本章節時可補一步開 `/docs/glossary.html`（見 TradingPayment／TradingRDBS 的 `flows.mjs` glossary 步驟）。
