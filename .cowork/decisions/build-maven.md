# Maven 建置與 CI

2026-12-13 ｜ 基於 commit：1686031

## 建置
- 使用者指定 Maven（不用 Gradle／ModDevGradle）。26.x 起 Minecraft 不再混淆，直接用 Mojang 的 jar 編譯，mixin 不需要 refmap。
- `tools/McDevSetup.java`（Java 25 單檔執行，無相依）：讀 Mojang 的 version manifest，下載 client.jar 與函式庫到 `.mc/repo`（Maven 目錄結構，SHA-1 驗證），產生 `com.mojang:minecraft-client:<版本>` 的 pom。
- `pom.xml` 以 `provided` 引用原版客戶端、NeoForge universal、FML loader、bus、mergetool api、maven-artifact、sponge-mixin，全部排除傳遞相依。
- 編譯用原版 jar，執行時是 NeoForge 修改過的 jar：兩邊有差異的常數（例如實體類型）改用註冊表查。
- `.mc/`、`run/` 在 `.gitignore`：Mojang 的專有檔案只存在本機，不進 repo、不散布（使用者要求不上傳 Minecraft 專有程式碼）。
- 版本：pom 一律 `X.Y.Z-SNAPSHOT`（CI 要求）。

## GitHub Actions（`.github/workflows/build.yml`）
- 使用者決定：只有 push 到 main 時建置；版本為「pom 版本-run 編號」（例如 `1.0.3-SNAPSHOT-42`，jar 檔名、mods.toml、tag 一致）；產出為 GitHub pre-release，只留最新 10 個；正式版發佈先不做。參考 EssentialsI18N。
- 流程：檢查 pom 版本格式 → versions-maven-plugin 改版本 → McDevSetup 在 runner 上下載客戶端（只供編譯）→ `mvn package`（含單元測試）→ jar 含 Minecraft／NeoForge 類別時失敗 → `SHA256SUMS` → pre-release。
- 安全：只用 GITHUB_TOKEN，只有發佈那一步有寫入權限，第三方 action 固定版本與 SHA。

## 已移除
- Fabric 時期的 Loom 替代做法（Fabric API 個別模組、Knot 啟動腳本、`tools/dev-client/pom.xml`）留在 `legacy/fabric` 分支。
