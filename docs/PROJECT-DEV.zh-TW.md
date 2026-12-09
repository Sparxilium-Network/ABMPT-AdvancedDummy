# 開發說明

> 最後修改：2026-12-10 ｜ 基於 commit：4b37242

[English](PROJECT-DEV.md) ｜ 繁體中文

相關文件：[MCP 工具一覽](MCP-TOOLS.zh-TW.md)。新增或修改工具時，要同步更新 `MCP-TOOLS.md`（英文）與 `MCP-TOOLS.zh-TW.md`（繁中）。文件都有英文（原檔名）與繁中（`.zh-TW.md`）兩版，修改時兩邊一起改。

## 架構

```
AI 用戶端 ──HTTP POST /mcp（JSON-RPC，127.0.0.1 + Bearer token）──► McpHttpServer（Netty）
                                                              │ 虛擬執行緒
                                                              ▼
                                                        McpProtocol ──► tools/*
                                                                          │ ClientThread.call（排到 client 主執行緒）
                                                                          ▼
                                                                   Minecraft 客戶端狀態
Fabric 訊息事件 ──► ChatCapture ──► MessageLog（環形緩衝、id 游標、waitFor）
音效／粒子封包 ──► EffectCaptureMixin ──► EffectLog（最多 1000 筆，和訊息分開）
START_CLIENT_TICK ──► Movement（每 tick 重新按住移動鍵、走向目標）
```

- **MCP 自己實作**，不用官方 Java SDK（會帶進約 9.6 MB 的 Jackson、Reactor、Jetty）。只支援 tools；無 session 的 Streamable HTTP：每個 POST 一則 JSON-RPC 訊息，直接回 `application/json`，通知回 202，GET 回 405。
- **HTTP 用 Netty**：Minecraft 本身就附帶 `netty-codec-http`，啟動器內建的 Java 不一定有 `jdk.httpserver`。
- **安全**：只綁定 `127.0.0.1`；token 以 SHA-256 後固定時間比對；`Host` 必須是本機加本服務埠號、`Origin` 有的話必須是本機（防 DNS rebinding）；body 上限 1 MB。token 不寫進 log。
- **執行緒**：遊戲狀態只能在 client 主執行緒存取，工具一律透過 `ClientThread.call` 排進去並等待（逾時 10 秒）；等待訊息、`settleMs` 等在 MCP 的虛擬執行緒上進行，不卡住遊戲。
- **背景模式**：mixin 取消 `Minecraft.pauseIfInactive`（失焦自動暫停）、`MouseHandler.grabMouse`（鎖滑鼠），並讓 `SoundEngine.calculateVolume` 回傳 0。只在記憶體中生效，不改 `options.txt`。
- **設定畫面只給使用者**：`ScreenTools` 拒絕操作 `SettingsScreen`，AI 不能關掉 MCP、改埠號或關掉隱私保護。
- **純文字優先**：畫面以元件為單位讀成文字（`ScreenTools` 走訪 `Screen` 的 renderables／children），按鈕以 Enter 觸發 `onPress`、輸入框以 `setValue` 填寫，和玩家操作走同一條路徑；只有要看外觀時才截圖。
- 26.x 的 Minecraft 不再混淆，Fabric 的 intermediary 是 `0.0.0`，所以不需要 Loom 做名稱對應，直接以 Mojang 的名稱編譯；mixin 也不需要 refmap。MixinExtras 不在編譯 classpath，mixin 只用 `@Inject`／`@Redirect`／`@Accessor`／`@Invoker`；accessor 方法名稱加 `advanceddummy$` 前綴。

## 目錄

| 路徑 | 內容 |
|---|---|
| `src/main/java/.../AdvancedDummyClient.java` | 進入點：讀設定、註冊訊息擷取與工具、啟動 MCP |
| `.../DummyConfig.java` | `config/abmpt-advanceddummy/config.properties`（MCP 開關、埠號、背景模式）與 `token`（`abmpt-advanced_` + 32 bytes 十六進位） |
| `.../McpService.java` | MCP 服務的啟動、停止、狀態與錯誤；設定畫面用它當場重新啟動 |
| `.../ui/SettingsScreen.java`、`FlatWidgets.java` | 遊戲內設定，扁平深色風格（側欄分類、分區設定列，不用原版按鈕貼圖；由 `mixin/OptionsScreenMixin` 在選項畫面加入按鈕）；文字在 `assets/abmpt-advanceddummy/lang/`（en_us、zh_tw） |
| `.../BackgroundMode.java` | 背景模式（mixin：`MinecraftMixin`、`MouseHandlerMixin`、`SoundEngineMixin`、`ToastManagerMixin`） |
| `.../mixin/` | 背景模式與右上角提示擷取、略過無障礙引導（`GuiOnboardingMixin`）與第三方線上遊戲警告（`MultiplayerWarningMixin`）、音效粒子擷取（`EffectCaptureMixin`），以及讀取私有欄位用的 `*Accessor`（顯示實體、畫面元件、書、死亡畫面、物品冷卻、HUD 等） |
| `.../mcp/` | MCP 協定（`McpProtocol`）、HTTP（`McpHttpServer`）、安全檢查（`HttpGuard`）、參數與 schema 輔助。不依賴 Minecraft（`McpHttpServer` 只依賴 Netty） |
| `.../game/` | `MessageLog`（純 Java）、`ChatCapture`、`ToastCapture`、`ClientThread`、`Texts`（Component 轉文字／tagged／JSON／按鈕）、`Items`（物品描述與 components SNBT）、`Digging`（挖掘進度，由 `MinecraftMixin` 在 `continueAttack` 每 tick 推進）、`EffectLog`（音效與粒子）、`Movement`（按鍵移動） |
| `.../chat/` | 聊天不簽章（取代 No Chat Reports；一律開啟，自己的 mixin 設定檔 `abmpt-advanceddummy-chat.mixins.json`）：`ClientPacketListenerMixin` 取消 `prepareKeyPair`／`setKeyPair`（沒有金鑰、沒有聊天 session，聊天與指令走原版的未簽章路徑）與 `handleLogin` 的不安全伺服器提示；`ChatTrustLevelMixin` 不加「不安全」「已修改」標記 |
| `.../privacy/` | 減少對外連線（和 MCP 無關的獨立套件）：自己的進入點 `PrivacyClient`、設定 `privacy.properties`、mixin 設定檔 `abmpt-advanceddummy-privacy.mixins.json`（以 `PrivacyMixinPlugin` 依設定決定是否套用）、取代帳號服務的 `LocalUserApiService` |
| `.../tools/` | 各組工具：`StatusTools`、`ConnectionTools`、`ChatTools`、`WindowTools`、`HudTools`、`ItemTools`、`BlockTools`、`EntityTools`、`EffectTools`、`ScreenTools`（畫面、Dialog、鐵砧）、`BookTools`、`MoveTools`、`ScreenshotTool`；`PlayerState`（bot-status 的效果、屬性、冷卻）；共用輔助在 `ToolSupport` |
| `src/test/` | JUnit 單元測試（不需要遊戲）：協定、HTTP 檢查、訊息紀錄、MCP 服務在同一個埠重新啟動 |
| `tools/McDevSetup.java` | 從 Mojang 下載客戶端、函式庫（與 assets）到 `.mc/` |
| `tools/dev-client/pom.xml`、`tools/run-client.ps1` | 啟動開發用客戶端 |

`.mc/`（Mojang 的檔案）與 `run/`（遊戲目錄，含 token）都不進版本控制。

## 建置

需要 Java 25 與 Maven。

```powershell
java tools/McDevSetup.java 26.3           # 第一次：下載客戶端與函式庫到 .mc/repo（編譯用）
mvn package                                # 編譯、單元測試，輸出 target/abmpt-advanceddummy-<版本>.jar
```

`pom.xml` 以 `provided` 引用 `.mc/repo` 裡的 `com.mojang:minecraft-client`（`McDevSetup` 產生的 pom 列出所有函式庫）、Fabric Loader 與用到的 Fabric API 模組。Fabric API 的整合包 `fabric-api` 不能當 Maven 相依（其中的 `fabric-api-deprecated` 在 Maven 上找不到），所以只列出個別模組；新增用到的模組時，版本從 `fabric-api-<版本>.pom` 查。

## 開發用客戶端

```powershell
java tools/McDevSetup.java 26.3 --assets   # 第一次：另外下載 assets（約 600 MB）
.\tools\run-client.ps1                      # 建置並以離線帳號 AdvDummy 啟動
.\tools\run-client.ps1 -Username Foo -Server 127.0.0.1:25565 -SkipBuild
```

腳本以 Knot（`KnotClient`）直接啟動，取代 Loom 的 `runClient`；遊戲目錄是 `run/`，本模組與 Fabric API 放進 `run/mods/`。token 在 `run/config/abmpt-advanceddummy/token`。

更換 Minecraft 或 Fabric 版本時，要同時改 `pom.xml`（含 Fabric API 各模組版本）、`tools/dev-client/pom.xml`（Loader 的 libraries 版本見 `maven.fabricmc.net` 上的 `fabric-loader-<版本>.json`）、`tools/run-client.ps1`（Fabric API）、`tools/McDevSetup.java` 的預設版本。小版本之間 Minecraft 的 API 也會改名（例如 26.4 把 `FormattedText.visit(consumer, style)` 改名為 `visitUnbounded`）。

## 授權

- `AGPL-3.0-or-later`。每個原始碼檔案開頭要有 `SPDX-License-Identifier: AGPL-3.0-or-later`。
- 不可把 Minecraft 的程式碼、反編譯內容或資源放進 repo；`.mc/` 只存在本機。
