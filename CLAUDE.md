# PreTradeRiskEngine — 專案規則（薄）

繼承：EngineeringOS eos-minimal @ **0.1.29**
公版：`EngineeringOS/eos-minimal/`
權威規格：[PreTradeRiskEngine-SPEC.md](PreTradeRiskEngine-SPEC.md)

## EOS 採用模式
- eos-adoption: demo-ready-full
- demo-presentation: on    # docs/eos-demo.profile.json — 同埠 Demo 入口／UI Smoke

## 與公版差異

- Backend port: **8096**
- Artifact / 展示名：`fintech-core-risk-ledger`
- Framework: Spring Boot 3.2 · Java 21 · JPA · Virtual Threads
- Libraries（對齊 FinTechDemo）：springdoc、Micrometer Prometheus、Validation（`@ValidSymbol`）、demoTrace
- DB: H2（dev/test）／PostgreSQL（`docker` profile）
- Redis：`risk.hold.mode=redis`（docker）／`memory`（預設）
- optional-frontend: **yes**（同埠 Vue 3 靜態 `src/main/resources/static/`；**非** FinTechDemo 獨立 Vite :5173）
- 驗證入口：`.\scripts\check.ps1`（`gradlew check`＝unit + integration）
- 本機 Demo：IntelliJ／Gradle `bootRun`（**勿**對 `*Application` 綠箭頭）→ http://localhost:8096/
- IntelliJ：`.\scripts\fix-intellij-run.ps1` → Run 選 **PreTradeRiskLedgerApplication**／**bootRun (Gradle)**；見 [`docs/IntelliJ-IDE-啟動設定.md`](docs/IntelliJ-IDE-啟動設定.md)
- 教學／Demo 導航按鈕（同埠**裁剪** · **已套用**）：`static/demo-nav.js`＋`demo-nav.config.json`＋`demo-nav-boot.js`；**完整度金樣＝FinTechDemo**（公版 `frontend-demo-entry.md`／機制 6）；本倉只做 external 子集
- **操作手冊（截圖 · 機制 5）：** `docs/manual/`；`bootRun` 後 `.\docs\run-manual.ps1` → `/manual/`；**原則與滿版對照 FinTechDemo**《截圖技術指導手冊》／公版矩陣 §機制 5（本倉＝裁剪例）
- **Demo-ready：** `bootRun` 後開首頁／`/test/runner.html`／操作手冊；權威 `docs/testing.md`
- Docs standard：`knowledge/documentation.md`
- **機密＝`.env`：** `env.example`（進 git）＋`scripts/init-env.ps1`；`bootRun` 依賴 `initEnv` 自動產生；`application-docker.yml` 與 `docker-compose.yml` 的 `${POSTGRES_PASSWORD}` 無預設；測試以 Gradle `testEnv` 注入假值（EOS `security.md` §機密與 `.env` SOP）
- 無 Security → 無 `docs/驗證設計.md`

## 本專案專屬

- Domain: Pre-trade Risk Guard（責任鏈）＋ Atomic Hold ＋ 模擬撮合 ＋ 雙式記帳
- 前台：下單表單、服務狀態、PROCESS FLOW（demoTrace）、帳戶快照、50×500 併發鈕、hover `code-trace.json`
- Case：ORDER-001～003、RISK-001～002、HOLD-001、LEDGER-001、CONC-001、TRACE-001、VAL-001、SNAP／MKT（UI Smoke）
- 架構：`docs/architecture.md`；DB：`docs/資料庫設計.md`；測試：`docs/testing.md`
- API：[API規格書.md](API規格書.md)

## Entity／DTO 寫法原則（對齊 FinTechDemo OrderEntity）

| 類型 | 寫法 | 禁止 |
|------|------|------|
| **JPA Entity** | `class` + Lombok `@Getter`／`@Setter`／`@NoArgsConstructor(access = PROTECTED)` | 手寫整包 get／set；**勿** `record`；**勿** `@Data` |
| **DTO／API 回應／事件** | Java `record` | 為圖省事把 Entity 改成 record |

- **為何 Entity 不用 record：** JPA 需要無參建構與可變欄位（生命週期／dirty checking）。
- **為何勿 `@Data`：** 自動 `equals`／`hashCode` 易含全部欄位，集合／代理實體易踩雷；只要 accessor 用 `@Getter`／`@Setter`。
- **涵蓋 Entity：** `JournalEntry`、`TradingAccount`、`LedgerAccount`、`LedgerLine`、`OrderRecord`、`RiskRejectLog`（新增 Entity 同規）。
- **對照金樣：** `FinTechDemo` `order-service/.../OrderEntity.java` 類別註解。

## 註解深度
- comment_verbosity: **detailed**
- 權威：`EngineeringOS/eos-minimal/knowledge/comments.md` §0／§3b（eos-minimal @ 0.1.29）
- 結構：【職責】【技巧】【概念】；簡單 getter 可併入類別說明

## Git Remote
- 帳號：`johnGitHub24`；一專案一 repo
- 規範：`EngineeringOS/eos-minimal/knowledge/專案上船-GitHub.md`

## 回寫

問題與公版改善建議 → `EngineeringOS/eos-minimal/feedback/SYNC_LOG.md`
