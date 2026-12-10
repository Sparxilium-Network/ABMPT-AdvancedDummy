# NeoForge（原型，後轉為主線）

> 現況（2026-12-10，b775fb4）：NeoForge 是 `main` 主線，Fabric 版在 `legacy/fabric` 分支凍結。下面「決定」一節是原型當時的紀錄。

日期：2026-12-10，基準 commit：a12fb9f（main 的扁平設定畫面）

## 決定
- 先只做評估原型，放在 `neoforge` 分支，不合併回 main。
- 仍用 Maven 建置（不改 Gradle／ModDevGradle）。編譯時以 `provided` 引用原版客戶端、NeoForge universal、FML loader、bus、mergetool api、maven-artifact、sponge-mixin，全部排除傳遞相依。
- modId 必須符合 FML 的規則（不能有連字號），所以 modId 是 `abmpt_advanceddummy`，以 `namespace = "abmpt-advanceddummy"` 保留原本的資源與設定路徑。
- 版本範圍 `[26.3.0,26.4)`：使用者的 NeoForge 是 26.3.0.117，開發用 26.3.0.119。

## 做法
- `neoforge/AdvancedDummyNeoForge`（`@Mod`, `Dist.CLIENT`）取代 Fabric 進入點：用 NeoForge 事件（ClientTickEvent、ClientChatReceivedEvent、GameShuttingDownEvent）呼叫共用程式碼，設定畫面用 `IConfigScreenFactory`。
- `platform/Platform` 包住載入器相依的部分（設定目錄）。
- NeoForge 沒有 title 事件，`/title actionbar` 也不經過聊天事件，改用 `TitleCaptureMixin` 在封包處理後擷取 title／subtitle／action bar。
- 開發用客戶端：使用者以官方安裝器裝到 `.mc/neoforge`，`tools/run-neoforge.ps1` 讀版本檔組 classpath 後直接啟動 `net.neoforged.fml.startup.Client`；遊戲目錄 `run/neoforge/`，MCP 埠預設 3411。

## 發現的問題
- NeoForge 的 JVM 參數有 `-Djava.net.preferIPv6Addresses=system`，`InetAddress.getLoopbackAddress()` 會回傳 `::1`，用戶端連 127.0.0.1 被拒絕。改為明確綁定 IPv4 127.0.0.1。main 也是同樣寫法，在偏好 IPv6 的 JVM 會有同樣問題。

## 實測（開發用客戶端，連 ABMPT Paper + ViaVersion）
- 載入、MCP 啟動、bot-status、get-screen、screenshot、connect、send-chat、run-command、read-chat（含 /msg、tellraw）、title、subtitle、action bar、press-keys、get-hud、list-inventory 正常。log 無 mixin 錯誤。
- 使用者在自己的 NeoForge 26.3.0.117 實例確認設定畫面與 MCP 連線正常。
- 未驗證：toast、音效粒子、GUI 點擊、背景模式、隱私阻擋在 NeoForge 下的實際效果。

## 轉為主線（2026-12-10）
- 使用者決定：Fabric 不再維護。原本的 Fabric `main` 改名為 `legacy/fabric`，`neoforge` 改名為 `main`（只改本機，未 push）。
- main 移除 Fabric 專用的 `tools/run-client.ps1`、`tools/dev-client/pom.xml`；README、PROJECT-DEV 改寫為 NeoForge。
- 外洩檢查（全部歷史）：沒有內部 IP、token、密碼、Minecraft 程式碼或資源；唯一的二進位檔是自己的圖示。測試裡的 token 是假值，NCR 的 SHA-512 是公開檔案的雜湊。commit 作者是使用者自己的 git 身分。
- NeoForge 下補測：GUI 點擊（開箱子、拿起放下、右鍵分半、shift 快速移動）、背景模式（最小化時不暫停、不鎖滑鼠，動作照常）、從標題畫面「離開遊戲」時 MCP 停止（埠 1 秒內釋放、程序結束碼 0；觸發離開的那次 click-screen 呼叫因伺服器關閉而沒有回應）。
