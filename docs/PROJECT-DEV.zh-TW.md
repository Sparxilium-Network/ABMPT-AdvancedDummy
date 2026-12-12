# 開發說明

> 最後修改：2026-12-13 ｜ 基於 commit：1b22f88

[English](PROJECT-DEV.md) ｜ 繁體中文

相關文件：[MCP 工具一覽](MCP-TOOLS.zh-TW.md)。新增或修改工具時，要同步更新 `MCP-TOOLS.md`（英文）與 `MCP-TOOLS.zh-TW.md`（繁中）。文件都有英文（原檔名）與繁中（`.zh-TW.md`）兩版，修改時兩邊一起改。

## 架構

```
AI 用戶端 ──HTTP POST /mcp（JSON-RPC，bindAddress + Bearer token）──► McpHttpServer（Netty）
                                                              │ 虛擬執行緒
                                                              ▼
                                                        McpProtocol ──► tools/*
                                                              │ 呼叫通知（每次執行工具前）
                                                              ▼
                                                        Activity ──► ActivityHud（右上角）、聊天欄說明、輸入鎖定
                                                                          │ ClientThread.call（排到 client 主執行緒）
                                                                          ▼
                                                                   Minecraft 客戶端狀態
NeoForge ClientChatReceivedEvent、TitleCaptureMixin ──► ChatCapture ──► MessageLog（環形緩衝、id 游標、waitFor）
音效／粒子封包 ──► EffectCaptureMixin ──► EffectLog（最多 1000 筆，和訊息分開）
ClientTickEvent.Pre ──► Movement（每 tick 重新按住移動鍵、沿 PathFinder 路線的點走）
```

- **MCP 自己實作**，不用官方 Java SDK（會帶進約 9.6 MB 的 Jackson、Reactor、Jetty）。只支援 tools；無 session 的 Streamable HTTP：每個 POST 一則 JSON-RPC 訊息，直接回 `application/json`，通知回 202，GET 回 405。
- **HTTP 用 Netty**：Minecraft 本身就附帶 `netty-codec-http`，啟動器內建的 Java 不一定有 `jdk.httpserver`。
- **安全**：綁定 `bindAddress`（預設 `127.0.0.1`；只接受 IP，不查 DNS）；`HttpGuard.clientOk` 在連線一建立時就關閉不是這台電腦（本機、綁定位址、自己網卡的位址）也不在 `allowedClients` 上的來源，每個位址記一次 log；token 以 SHA-256 後固定時間比對；`Host` 必須是本機加本服務埠號，綁定非本機位址時也接受任何 IP 加埠號（不接受主機名稱，防 DNS rebinding）；`Origin` 有的話規則相同；body 上限 1 MB。token 不寫進 log。綁定非本機位址時 log 寫警告（token 以明文 HTTP 傳送），設定畫面以紅字顯示。
- **執行緒**：遊戲狀態只能在 client 主執行緒存取，工具一律透過 `ClientThread.call` 排進去並等待（逾時 10 秒）；等待訊息、`settleMs` 等在 MCP 的虛擬執行緒上進行，不卡住遊戲。
- **視窗圖示與標題**：`WindowBrandMixin` 在 `Window.setIcon(PackMetadataResources, IconSet)` 改用私有的 `setIcon(List)`（`WindowAccessor`）設定我們的圖示，並記下原版來源。`window.properties` 的 `icon`、`title` 各有時機（`ALWAYS`、`MCP_RUNNING`、`MCP_MODE`、`OFF`）；`WindowBrand.tick` 只在要用的圖示改變時重新套用（原版、內建，或以大小與修改時間辨識的 `custom-icon.png`），標題後綴改變時才呼叫 `updateTitle`。`WindowTitleMixin` 在 `Minecraft.createTitle` 後面加上後綴。自訂圖示用前以 `NativeImage` 檢查（PNG 簽章、正方形、16–1024 像素、4 MB）；`SettingsScreen.onFilesDrop` 匯入拖曳進來的 PNG，`Blaze3D.openPath` 開啟資料夾。圖示在模組初始化之前就設定，所以設定透過 `Platform.configDir()` 延遲讀取。
- **背景模式**：總開關加上 `background.properties` 的各項。mixin 取消 `Minecraft.pauseIfInactive`（失焦自動暫停）；取消 `MouseHandler.grabMouse`（自動鎖滑鼠），但使用者按鍵或點擊後 0.5 秒內的鎖定放行；讓 `SoundEngine.calculateVolume` 回傳 0（一律或只在失焦時）；不顯示提示。只在記憶體中生效，不改 `options.txt`。
- **AI 動作**：`McpProtocol` 在執行每個工具前通知；`Activity` 保留最近 5 次呼叫（工具名稱加重點參數，不含 `host`／`port`），並負責聊天欄說明（有頻率限制；`SERVER` 用 `ClientPacketListener.sendChat`，`LOCAL` 用 `ChatComponent.addClientSystemMessage`）與輸入鎖定（`lockMode`：以 `McpModeKey` 按鍵對應切換的手動 MCP 模式，預設右 Alt；或另外在每次呼叫後 15 秒）。`InputLockKeyboardMixin`／`InputLockMouseMixin` 在鎖定時取消使用者的按鍵、輸入字元、滑鼠按鈕、滾輪、移動與拖放檔案；放開一律放行。`InputLockKeySyncMixin` 另外跳過 `KeyMapping.setAll()`：關閉畫面或視窗重新取得焦點時，遊戲會用它重新讀取實體按鍵狀態，鎖定中跳過，按住的鍵就不會漏進去。鎖定在每個畫面都有效，包括主選單。鎖定時其他按鍵都被擋掉，所以切換鍵直接在 mixin 裡比對。26.x 的按鍵代碼是 SDL scancode（`InputConstants.KEY_RALT` = 230），不是 GLFW 代碼。MCP 工具不經過 `KeyboardHandler`／`MouseHandler`，不受影響。
- **尋路**：`game/PathFinder` 是在 client 執行緒上跑的有上限 A*（只用已載入的區塊，最多 40,000 個節點），節點是腳的位置：走路（兩側都通時可斜走）、跳上一格、往下掉最多三格，避開岩漿、火、仙人掌、岩漿塊、甜莓叢、蜘蛛網與粉雪。開 `dig` 時可以挖開東西南北方向的軟方塊（硬度 3 以下、沒有方塊實體、上面不是會掉落的方塊）。關著的木門與柵欄門（順著門的朝向穿過）會成為帶有 `open` 清單的一步；門和柵欄門一律不挖。`PathFinder.Options` 帶著 `move-to` 的安全選項：`avoidWater`（水既不能穿過也不能站）、`maxDrop`，以及規劃當下取樣的敵對生物位置：在 `avoidMobs` 格以內的節點加成本（是懲罰不是禁止，沒有別條路時仍找得到路線）。找不到完整路線時回傳到最近節點的部分路線。`MoveTools` 用 `Movement.follow` 走每一段（在水裡一直按跳，才爬得上岸），用 `BlockTools.digInPath` 挖（瞄準、觸及距離與視線檢查和 `dig-block` 相同），用 `BlockTools.toggleOpenable` 開門（等伺服器確認，門的上下兩半都會試），走過去再關上，卡住時最多重新規劃 3 次。`pickup-nearby` 共用同一套走法。
- **批次工作**：`tools/TaskTools`（`batch-dig`、`batch-place`、`inventory-transfer`）一次做一個玩家動作，間隔 250 毫秒，遇到第一個失敗就停。每一格之前先找摸得到、視線也到得了該方塊（放方塊時是要貼的那一面）而且站得住的位置走過去；實際點擊由 `BlockTools.breakBlock`／`placeHeld` 處理，並確認伺服器留下了結果。`batch-dig` 不挖旁邊有岩漿、或範圍外上方有沙／礫石的方塊，依 `ItemStack.getDestroySpeed` 與 `isCorrectToolForDrops` 選工具。`inventory-transfer` 整疊用 Shift 點擊，精確數量時拿起整疊再逐個右鍵放下，最後比對背包前後的數量。
- **背景工作**：`tools/DigJob` 是 `batch-dig` 的智慧模式（`plan`／`background`）。`plan` 在 client 執行緒上跑同一套調查，不做任何動作。`background` 開一條 daemon 執行緒反覆執行：調查範圍（每一格分成要挖、要填、留著當牆或地板、在液體旁等待），先填看得到的最近水源／岩漿源，否則挖摸得到的最高方塊或最近露出來的方塊，走路用 `MoveTools.Safety`（不進水、最多往下掉 1 格）。每一步都用和 `batch-dig` 相同的 `reachAndSee`／`BlockTools.breakBlock`／`placeHeld`。血量每個 client tick 監看（`ClientTickEvent.Post` 呼叫 `TaskTools.tickJobs`），受傷時立刻中斷執行緒。工作期間 `Activity.jobStarted` 讓輸入鎖定維持（退出 MCP 模式或解除鎖定時回呼並停止工作），`McpProtocol.setCallGate` 拒絕只讀工具、`send-chat`、`job-status`、`job-stop` 與 `plan` 模式的 `batch-dig` 以外的所有工具。點擊方塊某一面時會確認那一面朝向眼睛（`BlockTools.facesEye`），所以不會有工具點到方塊背面。放方塊是例外：`BlockTools.placeHeld(..., air, ...)` 的 `air`（`place-block`、`batch-place` 與智慧模式的預設）送出點在目標那一格本身的 `useItemOn`，那一格可以被取代且在觸及距離內時伺服器就會接受；`TaskTools.Look.reachOnly` 讓 `reachAndSee` 只走到摸得到的地方。智慧模式不挖可以被取代的方塊（雪片、草），並每 2 分鐘用 `MoveTools.collect`（安全走路選項加位置過濾）撿一次範圍內和旁邊的掉落物。
- **世界資訊**：`tools/WorldTools`（`world-time`、`scan-area`）只讀客戶端狀態。時間取自 26.x 的世界時鐘（`getOverworldClockTime`），能不能睡取自 `bed_rule` 環境屬性，月相取自 `moon_phase`；取樣兩次判斷時間有沒有在走。經過 ViaVersion、或剛死亡時，客戶端可能在下次更新前保留舊的時間。`scan-area` 判斷暗處的條件：殭屍能生在這個方塊上（`isValidSpawn`），且方塊光照不超過維度的怪物上限；「現在就夠暗」另外要求原始亮度 7 以下。
- **合成與特殊介面**：`CraftTools` 從客戶端配方書（`ClientRecipeBook`）規劃，先用 `handlePlaceRecipe`，失敗時改用一般的視窗點擊手動擺材料；不會送出伺服器沒解鎖的配方。`WindowDetails` 在 `get-window` 加上玩家背包的格子範圍，以及熔爐、釀造台、鐵砧、附魔台、切石機、織布機、合成器的狀態；`click-window` 的 `option`、`toggle` 模式和原版畫面一樣按下它們的按鈕。
- **設定畫面只給使用者**：`ScreenTools` 拒絕操作 `SettingsScreen`，AI 不能關掉 MCP、改埠號或關掉隱私保護。
- **純文字優先**：畫面以元件為單位讀成文字（`ScreenTools` 走訪 `Screen` 的 renderables／children），按鈕以 Enter 觸發 `onPress`、輸入框以 `setValue` 填寫，和玩家操作走同一條路徑；只有要看外觀時才截圖。
- **NeoForge**：進入點 `neoforge/AdvancedDummyNeoForge`（`@Mod`，只在客戶端）呼叫共用程式碼，並轉發 NeoForge 事件（client tick、聊天、GUI 與畫面繪製、關閉遊戲）。modId 是 `abmpt_advanceddummy`（FML 不允許連字號），`neoforge.mods.toml` 以 `namespace = "abmpt-advanceddummy"` 保留資源與設定路徑。`platform/Platform` 包住載入器相依的設定目錄。
- **本機位址**：NeoForge 設定 `java.net.preferIPv6Addresses=system`，`InetAddress.getLoopbackAddress()` 可能回傳 `::1`，所以 `McpHttpServer` 明確綁定設定的位址（預設 `127.0.0.1`）。
- 26.x 的 Minecraft 不再混淆，直接以 Mojang 的名稱編譯；mixin 也不需要 refmap。MixinExtras 不在編譯 classpath，mixin 只用 `@Inject`／`@Redirect`／`@Accessor`／`@Invoker`；accessor 方法名稱加 `advanceddummy$` 前綴。

## 目錄

| 路徑 | 內容 |
|---|---|
| `src/main/java/.../neoforge/AdvancedDummyNeoForge.java` | NeoForge 進入點；`META-INF/neoforge.mods.toml` |
| `.../AdvancedDummyClient.java` | 共用的啟動：讀設定、註冊訊息擷取與工具、啟動 MCP |
| `.../activity/` | `Activity`（最近的呼叫、聊天欄說明、輸入鎖定；不依賴 Minecraft）、`ActivityConfig`（`activity.properties`）、`ActivityHud`（右上角紀錄） |
| `.../DummyConfig.java` | `config/abmpt-advanceddummy/config.properties`（MCP 開關，預設關閉；埠號；背景模式）與 `token`（`abmpt-advanced_` + 32 bytes 十六進位） |
| `.../McpService.java` | MCP 服務的啟動、停止、狀態與錯誤；設定畫面用它當場重新啟動 |
| `.../ui/SettingsScreen.java`、`FlatWidgets.java` | 遊戲內設定，扁平深色風格（側欄分類、分區設定列，不用原版按鈕貼圖；由 `mixin/OptionsScreenMixin` 在選項畫面加入按鈕；`mixin/TitleScreenMixin` 在標題畫面的圖示列加入只有圖示的按鈕，並以原版間距把整列 20x20 按鈕重新置中，圖示 `textures/gui/sprites/icon/settings.png` 是照原版圖示風格畫的 16x16 像素畫，不是縮小的模組圖示）；文字在 `assets/abmpt-advanceddummy/lang/`（en_us、zh_tw）；`McpClientConfig` 產生 Claude Code／Codex／Gemini CLI 複製按鈕的設定片段，以及 Google Antigravity 完整的 `mcp_config.json`（複製按鈕排成兩欄） |
| `.../BackgroundMode.java` | 背景模式（mixin：`MinecraftMixin`、`MouseHandlerMixin`、`SoundEngineMixin`、`ToastManagerMixin`） |
| `.../mixin/` | 背景模式與右上角提示擷取、略過無障礙引導（`GuiOnboardingMixin`）與第三方線上遊戲警告（`MultiplayerWarningMixin`）、音效粒子擷取（`EffectCaptureMixin`）、輸入鎖定（`InputLock*Mixin`）、視窗圖示與標題（`WindowBrandMixin`、`WindowTitleMixin`、`WindowAccessor`），以及讀取私有欄位用的 `*Accessor`（顯示實體、畫面元件、書、死亡畫面、物品冷卻、HUD 等） |
| `.../mcp/` | MCP 協定（`McpProtocol`）、HTTP（`McpHttpServer`）、安全檢查（`HttpGuard`）、參數與 schema 輔助。不依賴 Minecraft（`McpHttpServer` 只依賴 Netty） |
| `.../game/` | `MessageLog`（純 Java）、`ChatCapture`、`ToastCapture`、`ClientThread`、`Texts`（Component 轉文字／tagged／JSON／按鈕）、`Items`（物品描述與 components SNBT）、`Digging`（挖掘進度，由 `MinecraftMixin` 在 `continueAttack` 每 tick 推進）、`EffectLog`（音效與粒子）、`Movement`（按鍵移動與沿路線的點走）、`PathFinder`（`move-to` 與 `pickup-nearby` 用的 A*） |
| `.../chat/` | 聊天不簽章（取代 No Chat Reports；一律開啟，自己的 mixin 設定檔 `abmpt-advanceddummy-chat.mixins.json`）：`ClientPacketListenerMixin` 取消 `prepareKeyPair`／`setKeyPair`（沒有金鑰、沒有聊天 session，聊天與指令走原版的未簽章路徑）與 `handleLogin` 的不安全伺服器提示；`ChatTrustLevelMixin` 不加「不安全」「已修改」標記 |
| `.../privacy/` | 減少對外連線（和 MCP 無關的獨立套件）：自己的進入點 `PrivacyClient`、設定 `privacy.properties`、mixin 設定檔 `abmpt-advanceddummy-privacy.mixins.json`（以 `PrivacyMixinPlugin` 依設定決定是否套用）、取代帳號服務的 `LocalUserApiService` |
| `.../tools/` | 各組工具：`StatusTools`、`ConnectionTools`、`ChatTools`、`WindowTools`、`HudTools`、`ItemTools`、`BlockTools`、`EntityTools`、`EffectTools`、`ScreenTools`（畫面、Dialog、鐵砧）、`BookTools`、`MoveTools`（`move-to`、`press-keys`、`pickup-nearby`）、`TaskTools`（`batch-dig`、`batch-place`、`inventory-transfer`）、`DigJob`（`batch-dig` 的智慧模式、`job-status`、`job-stop`）、`WorldTools`（`world-time`、`scan-area`）、`CraftTools`（`craft`）、`ScreenshotTool`；`WindowDetails`（`get-window` 的特殊介面狀態）；`PlayerState`（bot-status 的效果、屬性、冷卻）；共用輔助在 `ToolSupport` |
| `src/test/` | JUnit 單元測試（不需要遊戲）：協定、HTTP 檢查、訊息紀錄、MCP 服務在同一個埠重新啟動、設定預設值、動作紀錄、MCP 用戶端設定片段 |
| `tools/McDevSetup.java` | 從 Mojang 下載客戶端、函式庫（與 assets）到 `.mc/` |
| `tools/run-neoforge.ps1` | 啟動 NeoForge 開發用客戶端 |

Fabric 版（含 `tools/run-client.ps1`）保留在 `legacy/fabric` 分支，不再維護。

`.mc/`（Mojang 的檔案）與 `run/`（遊戲目錄，含 token）都不進版本控制。

## 建置

需要 Java 25 與 Maven。

```powershell
java tools/McDevSetup.java 26.3           # 第一次：下載客戶端與函式庫到 .mc/repo（編譯用）
mvn package                                # 編譯、單元測試，輸出 target/abmpt-advanceddummy-<版本>.jar
```

`pom.xml` 以 `provided` 引用 `.mc/repo` 裡的 `com.mojang:minecraft-client`（`McDevSetup` 產生的 pom 列出所有函式庫），以及 NeoForge 的 universal jar、FML loader、事件匯流排、`mergetool:api`（`Dist`）、`maven-artifact` 與 `sponge-mixin`，全部 `provided` 且不帶傳遞相依。`sponge-mixin` 只發布在 `maven.fabricmc.net`。

## 持續整合

`.github/workflows/build.yml` 在每次 push 到 `main` 時執行：

1. 檢查 pom 版本是 `X.Y.Z-SNAPSHOT`，建置版本設為「pom 版本-run 編號」，例如 `1.0.1-SNAPSHOT-42`。jar 檔名、遊戲內顯示的版本（`neoforge.mods.toml`）與 release tag 都用這個版本。
2. 用 `tools/McDevSetup.java` 下載 Minecraft 客戶端與函式庫（只用來編譯，Mojang 的檔案不會被打包或發佈），執行 `mvn package` 與單元測試。
3. jar 裡有 Minecraft 或 NeoForge 的類別時失敗，然後產生 `SHA256SUMS`。
4. 建立 GitHub pre-release（附 jar 與檢查碼，標題附台灣日期），只保留最新 10 個 `X.Y.Z-SNAPSHOT-N` pre-release。

只用自動提供的 `GITHUB_TOKEN`；只有發佈 pre-release 的 job 有寫入權限；第三方 action 皆釘選 commit SHA。其他分支與 tag 不建置，正式版的發佈 workflow 還沒做。

## 開發用客戶端

第一次：下載 assets，並用 NeoForge 官方安裝器安裝客戶端（兩者都放在 `.mc/`，不進版本控制）：

```powershell
java tools/McDevSetup.java 26.3 --assets   # 另外下載 assets（約 600 MB）
Set-Content .mc\neoforge\launcher_profiles.json '{"profiles":{}}'
java -jar <neoforge-26.3.0.119-installer.jar> --install-client .mc\neoforge
```

之後：

```powershell
.\tools\run-neoforge.ps1                      # 建置並以離線帳號 AdvDummy 啟動，MCP 在 3411 埠
.\tools\run-neoforge.ps1 -Username Foo -Server 127.0.0.1:25565 -Port 3412 -SkipBuild
```

腳本讀安裝好的版本檔組出 classpath，直接啟動 `net.neoforged.fml.startup.Client`。遊戲目錄是 `run/neoforge/`；腳本會在其中的 `config.properties` 開啟 MCP 並寫入埠號（預設 3411，不和 3410 的遊戲衝突）。token 在 `run/neoforge/config/abmpt-advanceddummy/token`。

更換 Minecraft 或 NeoForge 版本時，要同時改 `pom.xml`（`neoforge.version`、`fml.version`、`bus.version`）、`neoforge.mods.toml` 的版本範圍、`tools/run-neoforge.ps1` 的 `$NeoVersion`、`tools/McDevSetup.java` 的預設版本。小版本之間 Minecraft 的 API 也會改名（例如 26.4 把 `FormattedText.visit(consumer, style)` 改名為 `visitUnbounded`）。

## 授權

- `AGPL-3.0-or-later`。每個原始碼檔案開頭要有 `SPDX-License-Identifier: AGPL-3.0-or-later`。
- 不可把 Minecraft 的程式碼、反編譯內容或資源放進 repo；`.mc/` 只存在本機。
