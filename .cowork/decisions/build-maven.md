# Maven 建置

2026-12-10 ｜ 基於 commit：57fbbf5

- 使用者指定 Maven。Fabric 官方工具 Loom 只支援 Gradle；26.x 起 Minecraft 不再混淆（Fabric meta 的 intermediary 為 0.0.0），所以不需要 Loom 的名稱對應，可以直接用 Mojang 的 jar 編譯，mixin 也不需要 refmap（compatibilityLevel JAVA_25）。
- `tools/McDevSetup.java`（Java 25 單檔執行，無相依）：讀 Mojang 的 version manifest 與版本 JSON，下載 client.jar 與函式庫到 `.mc/repo`（Maven 目錄結構，SHA-1 驗證），並產生 `com.mojang:minecraft-client:<版本>` 的 pom（目前作業系統適用的函式庫；原生函式庫以 classifier、runtime scope）。`--assets` 另外下載 assets。
- `.mc/` 與 `run/` 在 `.gitignore`：Mojang 的專有檔案只存在本機，不進 repo、不散布（使用者要求不上傳 Minecraft 專有程式碼）。
- Fabric API 整合包不能當 Maven 相依：它的 pom 列出 `fabric-api-deprecated`，但 maven.fabricmc.net 上沒有這個 jar。改為只列用到的模組（26.3：api-base 2.1.1+83db0abb5d、lifecycle-events-v1 4.1.12+12f409e25d、message-api-v1 7.1.3+12f409e25d），`provided`；版本取自 `fabric-api-0.169.0+26.3.pom`。執行時玩家安裝完整的 Fabric API。
- MixinExtras 由 Loader 在執行期提供，但不在編譯 classpath（`@ModifyReturnValue` 等編譯不過），所以 mixin 只用 Mixin 本身的 `@Inject`、`@Redirect`、`@Accessor`、`@Invoker`。
- fabric-loader 0.20.1 的 Maven pom 沒有列相依；執行期需要的 ASM 9.10.1 與 sponge-mixin 0.17.5+mixin.0.8.7 取自 `fabric-loader-0.20.1.json`，寫在 `tools/dev-client/pom.xml`。mixinextras 由 loader 內建。
- 開發用客戶端：`tools/run-client.ps1` 以 `KnotClient` 直接啟動（classpath 由 `tools/dev-client/pom.xml` 的 `dependency:build-classpath` 產生），JVM 參數照版本 JSON；離線 UUID 用 `OfflinePlayer:<name>` 的 v3 UUID。
- 26.x API（編譯時發現）：目前畫面是 `mc.gui.screen()`／`mc.gui.setScreen()`；主 render target 在 `gameRenderer.mainRenderTarget()`；容器點擊是 `MultiPlayerGameMode.handleContainerInput(..., ContainerInput, ...)`；`ResourceKey.identifier()`；`LivingEntity.swing` 需要 `SwingAnimation` 參數（只是動畫，未呼叫）。26.3 與 26.4 的差異：`FormattedText.visit(StyledContentConsumer, Style)` 在 26.4 改名為 `visitUnbounded`。

## GitHub Actions（2026-12-10，基於 4263297）
- 使用者要求 push 到 main 時建置，版本為「pom 版本-action 編號」，參考 EssentialsI18N（那邊 pom 是純 X.Y.Z、tag 是 X.Y.Z-dev.N）。
- 使用者決定：保留 SNAPSHOT，版本為 `1.0.1-SNAPSHOT-N`；產出為 GitHub pre-release，只留最新 10 個；只有 main 建置；正式版發佈先不做。
- `.github/workflows/build.yml`：pom 版本必須是 X.Y.Z-SNAPSHOT；以 versions-maven-plugin 2.26.0 在 runner 上把版本改成 `X.Y.Z-SNAPSHOT-N`（jar 檔名、mods.toml、tag 一致）；McDevSetup 在 runner 上下載客戶端只供編譯；jar 含 Minecraft／NeoForge 類別時失敗；action 版本與 SHA 沿用 EssentialsI18N（checkout v7.0.1 支援 SHA-256 repo）。
- 本機模擬：versions:set 成 1.0.1-SNAPSHOT-0 後建置，jar 名稱與 mods.toml 版本正確、沒有 Minecraft 類別；舊 release 排序（依 N 由新到舊）正確。
- 未驗證：實際在 GitHub runner 上執行（要 push 才會跑）；McDevSetup 在 Linux 下載的函式庫能否編譯（目前只在 Windows 跑過）；組織若把 Actions 的 GITHUB_TOKEN 限制為唯讀，建立 release 會失敗。
