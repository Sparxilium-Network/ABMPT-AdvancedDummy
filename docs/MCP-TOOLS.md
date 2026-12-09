# MCP 工具一覽

> 最後修改：2026-12-09 ｜ 基於 commit：（第一個 commit 之前）

服務在 `http://127.0.0.1:3410/mcp` 提供以下工具。名稱與參數盡量和 ABMPT-TestDummy 相同；所有工具都接受 `bot` 參數但會忽略（一個客戶端只有一個玩家）。

相關文件：[開發說明](PROJECT-DEV.md)。

## 共通規則

- **錯誤**：失敗時回傳 `isError: true`，內容以 `Error:` 開頭。
- **正規表示式**：`match`／`expect` 使用 **Java** 正規表示式（TestDummy 是 JavaScript，一般寫法相同），比對去掉顏色後的純文字。
- **訊息紀錄**：最多 500 筆，類型 `chat`、`system`、`actionbar`、`title`、`subtitle`、`event`（spawn、disconnected、death、respawn、kick，以及右上角提示 `toast [advancement/task] 標題: 說明`、`toast [tutorial] ...`、`toast [recipe] ...`、`toast [system] ...`）。`send-chat`／`run-command` 回傳的 `cursor` 可以當作 `sinceId`。
- **按鈕**：有點擊、懸停或 insertion 的訊息，會在下方列出 `button [n] "文字" run_command /x (hover: ...)`。
- **尚未支援**：`format: tagged`、`click-chat`、`get-hud`、`interact-block` 以外的物品／方塊／實體／交易等互動工具（POC 之後再擴充）。

## 工具

| 工具 | 參數 | 說明 |
|---|---|---|
| `bot-status` | — | 玩家名稱、版本、連線狀態、伺服器、`lastMessageId`、視窗是否取得焦點／最小化、滑鼠是否被鎖定、目前畫面；在世界中時加上座標、朝向、維度、遊戲模式、血量、飢餓、手持格、線上玩家。 |
| `connect` | `host`、`port`（預設 25565）、`timeoutMs`（預設 30000） | 連線到伺服器，等到進入世界才回傳（對應 TestDummy 的 `bot-create`）。 |
| `disconnect` | — | 離開伺服器回到標題畫面。 |
| `reconnect` | `timeoutMs` | 離開後重新連到上一台伺服器。 |
| `send-chat` | `message` | 發送聊天訊息，或以 `/` 開頭的指令。回傳 `cursor`。 |
| `run-command` | `command`、`expect`、`ignoreCase`、`timeoutMs`（預設 5000）、`settleMs`、`types`、`includeJson` | 執行指令並回傳之後收到的訊息。有 `expect` 時等到符合（逾時為 `isError`）再多收 `settleMs`（預設 500）；沒有時收 `settleMs`（預設 1500）。 |
| `read-chat` | `sinceId`、`limit`（預設 50）、`types`、`match`、`ignoreCase`、`includeJson` | 讀取訊息紀錄。`includeJson` 附上遊戲解析後的完整 chat component（含 `click_event`、`hover_event`）。 |
| `wait-for-message` | `match`、`ignoreCase`、`sinceId`、`types`、`timeoutMs`（預設 10000） | 等待符合的訊息。 |
| `list-inventory` | — | 背包物品：格位（0–8 快捷欄、9–35 背包、36–39 裝備、40 副手）、物品 id、數量、顯示名稱、lore。 |
| `get-window` | — | 目前開啟的容器或插件 GUI：標題、選單類型、容器格數與物品（不含玩家背包部分）。 |
| `click-window` | `slot`、`button`（`left`／`right`）、`shift`、`waitMs`（預設 500） | 像玩家一樣點擊格子，回傳點擊後的視窗與收到的訊息。 |
| `close-window` | — | 關閉目前的視窗或畫面。 |
| `interact-block` | `x`、`y`、`z`、`face`、`settleMs`（預設 1000） | 像玩家一樣對方塊按右鍵（開箱子、插件 GUI、按按鈕）。先轉頭看向目標，並照玩家的觸及距離與視線檢查：被其他方塊擋住時回報擋住的方塊。回傳方塊、打開的視窗與收到的訊息。 |
| `screenshot` | `scale`（0.05–1，預設 0.5）、`x`、`y`、`width`、`height` | **TestDummy 沒有的功能。** 擷取遊戲畫面（含 GUI），可裁切與縮小，以 PNG 圖片回傳。視窗最小化時無法截圖（不會繪製畫面），在背景沒有焦點則可以。只在需要看畫面時使用。 |
