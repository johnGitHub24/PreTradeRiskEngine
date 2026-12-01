# scripts（Pure）

| 腳本 | 用途 |
|------|------|
| `check.ps1` / `check.sh` | 驗證入口：`gradlew check`（unit + integration） |
| `env.ps1` | 載入 JDK 21（委派 EOS `portable-env.ps1`） |
| `fix-intellij-run.ps1` | 產生本機 `.idea` Gradle bootRun（勿綠箭頭） |
| `intellij-run.properties` | IntelliJ Run 任務／名稱設定 |

本機啟動：

```powershell
.\gradlew.bat bootRun
# 或 Docker 基礎設施後：
docker compose up -d
$env:SPRING_PROFILES_ACTIVE='docker'
.\gradlew.bat bootRun
```
