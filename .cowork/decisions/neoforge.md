# NeoForge

2026-12-13 ｜ 基於 commit：1686031

## 決定
- 2026-12-10 先做 NeoForge 原型評估，同日使用者決定 Fabric 不再維護：原本的 Fabric `main` 改名為 `legacy/fabric`，NeoForge 成為 `main`。
- modId 必須符合 FML 規則（不能有連字號），所以是 `abmpt_advanceddummy`，以 `namespace = "abmpt-advanceddummy"` 保留資源與設定路徑。
- 版本範圍 `[26.3.0,26.4)`。

## 做法
- `neoforge/AdvancedDummyNeoForge`（`@Mod`, `Dist.CLIENT`）：用 NeoForge 事件（ClientTickEvent、ClientChatReceivedEvent、GameShuttingDownEvent）呼叫共用程式碼；設定畫面用 `IConfigScreenFactory`；`platform/Platform` 包住設定目錄。
- NeoForge 沒有 title 事件，`/title actionbar` 也不經過聊天事件，改用 `TitleCaptureMixin` 在封包處理後擷取。
- 開發用客戶端：使用者以官方安裝器裝到 `.mc/neoforge`，`tools/run-neoforge.ps1` 讀版本檔組 classpath 後直接啟動；遊戲目錄 `run/neoforge/`，MCP 埠 3411。

## 注意
- NeoForge 的 JVM 參數 `-Djava.net.preferIPv6Addresses=system` 讓 `InetAddress.getLoopbackAddress()` 回傳 `::1`，所以 MCP 明確綁定 IPv4 位址。

## 實測
- 載入、MCP、聊天、title／action bar、GUI 點擊、背景模式、從標題畫面離開時 MCP 停止都正常；使用者在自己的 NeoForge 實例確認設定畫面與 MCP 連線正常。
