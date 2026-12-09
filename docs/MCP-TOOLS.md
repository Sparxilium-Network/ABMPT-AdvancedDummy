# MCP 工具一覽

> 最後修改：2026-12-09 ｜ 基於 commit：b6f67be

服務在 `http://127.0.0.1:3410/mcp` 提供以下工具。名稱與參數盡量和 ABMPT-TestDummy 相同；所有工具都接受 `bot` 參數但會忽略（一個客戶端只有一個玩家）。

相關文件：[開發說明](PROJECT-DEV.md)。

## 共通規則

- **錯誤**：失敗時回傳 `isError: true`，內容以 `Error:` 開頭。
- **正規表示式**：`match`／`expect` 使用 **Java** 正規表示式（TestDummy 是 JavaScript，一般寫法相同），比對去掉顏色後的純文字。
- **訊息紀錄**：最多 500 筆，類型 `chat`、`system`、`actionbar`、`title`、`subtitle`、`event`（spawn、disconnected、death、respawn、kick，以及右上角提示 `toast [advancement/task] 標題: 說明`、`toast [tutorial] ...`、`toast [recipe] New recipes unlocked: Stone Bricks (minecraft:stone_bricks)`（同一個 tick 解鎖的配方合併成一則）、`toast [system] ...`）。`send-chat`／`run-command` 回傳的 `cursor` 可以當作 `sinceId`。
- **按鈕**：有點擊、懸停或 insertion 的訊息，會在下方列出 `button [n] "文字" run_command /x (hover: ...)`。
- **`format`**：讀取文字的工具（`run-command`、`read-chat`、`wait-for-message`、`click-chat`、`list-inventory`、`get-window`、`click-window`、`get-hud`、`interact-*`、`use-item`、`trade`、`fish`、`list-entities`）接受 `format`：`plain`（預設）或 `tagged`，以 `<gold>`、`<bold>` 等標籤標出顏色與樣式（`<` 本身寫成 `\<`）。
- **像玩家一樣**：玩家不會走路，要先用 `run-command tp` 移動。對方塊與實體的動作會先轉頭看向目標，並照玩家的觸及距離（生存 3／4.5 格，創造 5 格）與視線檢查；超出或被擋住時回報原因，不會像作弊一樣直接送封包。
- **聊天長度**：`send-chat`、`run-command`、`click-chat` 送出的內容最多 256 字（含開頭的 `/`），和聊天欄相同；超過時伺服器會斷線，所以直接回錯誤。很長的設定指令請從伺服器主控台執行。

## 工具

| 工具 | 參數 | 說明 |
|---|---|---|
| `bot-status` | — | 玩家名稱、版本、連線狀態、伺服器、`lastMessageId`、視窗是否取得焦點／最小化、滑鼠是否被鎖定、目前畫面；在世界中時加上座標、朝向、維度、遊戲模式、血量、飢餓、手持格、線上玩家。 |
| `connect` | `host`、`port`（預設 25565）、`timeoutMs`（預設 30000） | 連線到伺服器，等到進入世界才回傳（對應 TestDummy 的 `bot-create`）。 |
| `disconnect` | — | 離開伺服器回到標題畫面。 |
| `reconnect` | `timeoutMs` | 離開後重新連到上一台伺服器。 |
| `send-chat` | `message` | 發送聊天訊息，或以 `/` 開頭的指令。回傳 `cursor`。 |
| `run-command` | `command`、`expect`、`ignoreCase`、`timeoutMs`（預設 5000）、`settleMs`、`types`、`includeJson`、`format` | 執行指令並回傳之後收到的訊息。有 `expect` 時等到符合（逾時為 `isError`）再多收 `settleMs`（預設 500）；沒有時收 `settleMs`（預設 1500）。 |
| `read-chat` | `sinceId`、`limit`（預設 50）、`types`、`match`、`ignoreCase`、`includeJson`、`format` | 讀取訊息紀錄。`includeJson` 附上遊戲解析後的完整 chat component（含 `click_event`、`hover_event`）。 |
| `wait-for-message` | `match`、`ignoreCase`、`sinceId`、`types`、`timeoutMs`（預設 10000）、`format` | 等待符合的訊息。 |
| `list-inventory` | `format` | 背包物品：格位（0–8 快捷欄、9–35 背包、36–39 裝備、40 副手）、物品 id、數量、顯示名稱、lore。 |
| `get-window` | `format` | 目前開啟的容器或插件 GUI：標題、選單類型、容器格數與物品（不含玩家背包部分）。 |
| `click-window` | `slot`、`button`（`left`／`right`）、`shift`、`waitMs`（預設 500）、`format` | 像玩家一樣點擊格子，回傳點擊後的視窗與收到的訊息。 |
| `close-window` | — | 關閉目前的視窗或畫面。 |
| `click-chat` | `messageId`、`button`（文字的一部分）或 `index`、`shift`、`send`、`append`、`settleMs`、`format` | 點擊訊息裡的按鈕。不指定按鈕時列出按鈕。`run_command` 會執行；`suggest_command` 與 insertion（`shift`）預設只回報會放進聊天欄的文字，`send: true` 才送出（可用 `append` 接在後面）；`custom` 送出自訂點擊封包；`open_url`、`copy_to_clipboard` 只回報。 |
| `get-hud` | `players`（預設 true）、`format` | 以 JSON 回傳計分板側欄（依隊伍顏色優先、排序、最多 15 行，含隊伍前後綴與數字格式）、Boss 血條、Tab 列表（header、footer、玩家名稱、隊伍、延遲、遊戲模式、分數）、名字下方的分數。 |
| `look` | `yaw`／`pitch`，或 `x`、`y`、`z` | 轉頭。回傳新的朝向。 |
| `hold-item` | `hotbar`（0–8）或 `item`、`to`（`hand`、`off-hand`、`head`、`torso`、`legs`、`feet`） | 拿起物品或穿上裝備（像玩家按數字鍵或在背包按 F／交換）。 |
| `use-item` | `hand`、`holdMs`（拉弓、吃東西）、`sneak`、`settleMs`、`format` | 對空氣按右鍵使用手上物品（開啟物品觸發的 GUI、丟雪球、拉弓）。回傳打開的視窗與收到的訊息。 |
| `toss-item` | `slot` 或 `item`、`count`（預設整疊）、`settleMs` | 丟出物品（像在背包按 Q／Ctrl+Q）。 |
| `set-settings` | `locale`、`viewDistance`、`chat`（`enabled`／`commandsOnly`／`disabled`）、`colors`、`mainHand` | 改變伺服器看到的客戶端設定（測試語系、聊天設定）。只送給伺服器，不改客戶端的選項；重新連線後失效。 |
| `block-info` | `x`、`y`、`z` | 方塊名稱、狀態屬性、距離、是否看得到、挖掘時間；告示牌附上文字。 |
| `find-blocks` | `blocks`（id，可用 `*` 萬用字元）、`maxDistance`、`count` | 在已載入的區塊找方塊，近的在前。 |
| `interact-block` | `x`、`y`、`z`、`face`、`sneak`、`settleMs`（預設 1000）、`format` | 像玩家一樣對方塊按右鍵（開箱子、插件 GUI、按按鈕）。先轉頭看向目標，並照玩家的觸及距離與視線檢查：被其他方塊擋住時回報擋住的方塊。回傳方塊、打開的視窗或告示牌編輯畫面，與收到的訊息。 |
| `dig-block` | `x`、`y`、`z`、`settleMs` | 用手上的工具挖掘，持續揮手直到挖掉（像按住左鍵）。回傳花費時間；沒挖掉時回報原因。 |
| `place-block` | `x`、`y`、`z`、`item`、`against`、`settleMs` | 對旁邊的方塊按右鍵放置方塊。 |
| `place-entity` | `x`、`y`、`z`、`item`、`face`、`settleMs` | 放置盔甲座、船、礦車、生怪蛋等實體，回傳新的實體。 |
| `edit-sign` | `x`、`y`、`z`（編輯畫面已開啟時可省略）、`lines`（最多 4 行、每行 45 字）、`back`、`settleMs` | 像玩家一樣編輯告示牌（需要時先按右鍵開啟編輯畫面）。回傳告示牌目前的文字。 |
| `list-entities` | `name`、`type`、`maxDistance`（預設 16）、`limit`（預設 20）、`format` | 附近的實體，近的在前：id、類型、玩家名稱、自訂名稱（NPC、全息圖）、名牌（隊伍前後綴）、Tab 名稱、掉落物、位置、距離、血量。 |
| `interact-entity` | `id`、`name`、`type`、`maxDistance`、`action`（`use`／`attack`）、`settleMs`、`format` | 對最近的符合實體按右鍵或攻擊（NPC、村民、盔甲座、怪物、玩家），照玩家的觸及距離檢查。回傳實體狀態、打開的視窗與收到的訊息。 |
| `trade` | `id`／`name`／`type`、`tradeIndex`、`times`、`keepOpen`、`format` | 和村民、流浪商人或已開啟的交易視窗交易。沒有 `tradeIndex` 時列出報價；有時交易 `times` 次（像點選報價後拿走結果），回傳背包變化。 |
| `fish` | `x`、`y`、`z`、`timeoutMs`（預設 45000） | 拋竿（需要時先拿起釣竿），浮標下沉時收竿。回傳獲得的物品；沒撿到時列出地上的漁獲。 |
| `screenshot` | `scale`（0.05–1，預設 0.5）、`x`、`y`、`width`、`height` | **TestDummy 沒有的功能。** 擷取遊戲畫面（含 GUI），可裁切與縮小，以 PNG 圖片回傳。視窗最小化時無法截圖（不會繪製畫面），在背景沒有焦點則可以。只在需要看畫面時使用。 |
