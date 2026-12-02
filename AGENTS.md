# PreTradeRiskEngine — 專案規則（薄）

繼承：EngineeringOS eos-minimal @ **0.1.29**
公版：`EngineeringOS/eos-minimal/`
權威規格：[PreTradeRiskEngine-SPEC.md](PreTradeRiskEngine-SPEC.md)

## EOS 採用模式
- eos-adoption: demo-ready-full
- demo-presentation: on

## 與公版差異

- Backend port: **8096**
- Artifact：`fintech-core-risk-ledger`
- Framework: Spring Boot 3.2 · Java 21 · JPA · Micrometer Prometheus · springdoc
- optional-frontend: **yes**（同埠 Vue 3 靜態；FinTechDemo 前後台做法收斂版）
- 驗證入口：`.\scripts\check.ps1`
- 本機 Demo：`bootRun` → http://localhost:8096/
- **機密＝`.env`：** `env.example`＋`scripts/init-env.ps1`；`bootRun` 自動 `initEnv`；`application-docker.yml`／`docker-compose.yml` 無密碼預設（EOS `security.md` §機密與 `.env` SOP）
- **操作手冊（截圖 · 機制 5）：** `bootRun` 後 `.\docs\run-manual.ps1` → `/manual/操作手冊.html`

## 本專案專屬

- Domain: 交易前風控＋原子預扣＋雙式記帳
- 前台：Demo 入口、下單、demoTrace、併發演示、UI Smoke Runner、截圖操作手冊

## Entity／DTO 寫法原則（對齊 FinTechDemo）

- **JPA Entity** → `class` + Lombok `@Getter`／`@Setter`／`@NoArgsConstructor(PROTECTED)`；**勿**手寫整包 get／set；**勿** `record`；**勿** `@Data`
- **DTO／事件／API 回應** → Java `record`
- 理由：Entity 需無參建構與 dirty checking；`@Data` 的 equals／hashCode 易踩雷
- 金樣：`FinTechDemo` `OrderEntity`；詳見本倉 `CLAUDE.md` 同節

## 註解深度
- comment_verbosity: **detailed**

## Git Remote
- 帳號：`johnGitHub24`；一專案一 repo

## 回寫
→ `EngineeringOS/eos-minimal/feedback/SYNC_LOG.md`
