# MCP 工具一覽

> 最後修改：2026-12-10 ｜ 基於 commit：eeb3e47

[English](MCP-TOOLS.md) ｜ 繁體中文

服務在 `http://127.0.0.1:3410/mcp`（或設定的綁定位址與埠號）提供以下工具。名稱與參數盡量和 ABMPT-TestDummy 相同；所有工具都接受 `bot` 參數但會忽略（一個客戶端只有一個玩家）。

相關文件：[開發說明](PROJECT-DEV.zh-TW.md)。

## 共通規則

- **錯誤**：失敗時回傳 `isError: true`，內容以 `Error:` 開頭。
- **正規表示式**：`match`／`expect` 使用 **Java** 正規表示式（TestDummy 是 JavaScript，一般寫法相同），比對去掉顏色後的純文字。
- **訊息紀錄**：最多 500 筆，類型 `chat`、`system`、`actionbar`、`title`、`subtitle`、`event`（spawn、disconnected、death、respawn、kick，以及右上角提示 `toast [advancement/task] 標題: 說明`、`toast [tutorial] ...`、`toast [recipe] New recipes unlocked: Stone Bricks (minecraft:stone_bricks)`（同一個 tick 解鎖的配方合併成一則）、`toast [system] ...`）。`send-chat`／`run-command` 回傳的 `cursor` 可以當作 `sinceId`。
- **按鈕**：有點擊、懸停或 insertion 的訊息，會在下方列出 `button [n] "文字" run_command /x (hover: ...)`。
- **`format`**：讀取文字的工具（`run-command`、`read-chat`、`wait-for-message`、`click-chat`、`list-inventory`、`get-window`、`click-window`、`get-hud`、`interact-*`、`use-item`、`trade`、`fish`、`list-entities`、`get-screen`、`click-screen`、`fill-screen`、`read-book`、`edit-book`、`move-to`、`press-keys`、`pickup-nearby`）接受 `format`：`plain`（預設）或 `tagged`，以 `<gold>`、`<bold>` 等標籤標出顏色與樣式（`<` 本身寫成 `\<`）。
- **像玩家一樣**：`move-to`／`press-keys` 用按鍵走路（`move-to` 會在已載入範圍內尋路繞過障礙，遠距離可用 `run-command tp`）。對方塊與實體的動作會先轉頭看向目標，並照玩家的觸及距離（生存 3／4.5 格，創造 5 格）與視線檢查；超出或被擋住時回報原因，不會像作弊一樣直接送封包。
- **純文字優先**：畫面（Dialog、鐵砧、確認、斷線、死亡、書本）用 `get-screen` 讀成文字，不需要截圖；`screenshot` 只在要看畫面外觀時使用。
- **聊天長度**：`send-chat`、`run-command`、`click-chat` 送出的內容最多 256 字（含開頭的 `/`），和聊天欄相同；超過時伺服器會斷線，所以直接回錯誤。很長的設定指令請從伺服器主控台執行。

## 工具

| 工具 | 參數 | 說明 |
|---|---|---|
| `bot-status` | — | 玩家名稱、版本、連線狀態、伺服器、`lastMessageId`、視窗是否取得焦點／最小化、滑鼠是否被鎖定、目前畫面；在世界中時加上座標、朝向、維度、遊戲模式、血量、飢餓、護甲、吸收、經驗、藥水效果（等級、剩餘秒數）、和玩家預設值不同的屬性（基礎值、修飾值數量）、物品冷卻、手持格、線上玩家。 |
| `connect` | `host`、`port`（預設 25565）、`timeoutMs`（預設 30000） | 連線到伺服器，等到進入世界才回傳（對應 TestDummy 的 `bot-create`）。 |
| `disconnect` | — | 離開伺服器回到標題畫面。 |
| `reconnect` | `timeoutMs` | 離開後重新連到上一台伺服器。 |
| `send-chat` | `message` | 發送聊天訊息，或以 `/` 開頭的指令。回傳 `cursor`。 |
| `run-command` | `command`、`expect`、`ignoreCase`、`timeoutMs`（預設 5000）、`settleMs`、`types`、`includeJson`、`format` | 執行指令並回傳之後收到的訊息。有 `expect` 時等到符合（逾時為 `isError`）再多收 `settleMs`（預設 500）；沒有時收 `settleMs`（預設 1500）。 |
| `read-chat` | `sinceId`、`limit`（預設 50）、`types`、`match`、`ignoreCase`、`includeJson`、`format` | 讀取訊息紀錄。`includeJson` 附上遊戲解析後的完整 chat component（含 `click_event`、`hover_event`）。 |
| `wait-for-message` | `match`、`ignoreCase`、`sinceId`、`types`、`timeoutMs`（預設 10000）、`format` | 等待符合的訊息。 |
| `list-inventory` | `details`、`format` | 背包物品：格位（0–8 快捷欄、9–35 背包、36–39 裝備、40 副手）、物品 id、數量、顯示名稱、lore。`details: true` 另外以 SNBT 列出和預設不同的 components（附魔、`custom_model_data`、`custom_data`、屬性修飾值、耐久等）。 |
| `get-window` | `details`、`format` | 目前開啟的容器或插件 GUI：標題、選單類型、容器格數與物品（不含玩家背包部分），以及你的背包在這個視窗裡的格號（主背包與快捷欄範圍）。以文字顯示、不用截圖：熔爐／煙燻爐／高爐是否在燒、燒製進度與燃料；釀造台進度與烈焰粉燃料；鐵砧花費；附魔台三個選項（提示的附魔、需要等級、青金石與等級花費、是否付得起）；切石機與織布機的編號選項；合成器停用的格子。`details` 同 `list-inventory`。 |
| `click-window` | `slot`、`mode`、`button`（`left`／`right`）、`shift`、`hotbar`、`slots`、`option`、`waitMs`（預設 500）、`format` | 像玩家一樣點擊格子，回傳點擊後的視窗與收到的訊息。`mode`：`click`（預設；`slot: -999` 把游標上的物品丟到視窗外）、`swap`（在格子上按數字鍵，`hotbar` 0–8，40 為副手／F）、`double`（雙擊收集同種物品）、`drop`（Q，`button: right` 為 Ctrl+Q 整疊）、`drag`（拿著物品拖過 `slots`：左鍵平均分、右鍵每格一個）、`clone`（中鍵，只限創造）、`option`（按畫面上的選項：附魔台 `option` 0–2，或 `get-window` 列出的切石機／織布機選項編號）、`toggle`（合成器：開關空的格子 0–8）。 |
| `close-window` | — | 關閉目前的視窗或畫面。 |
| `open-inventory` | — | **TestDummy 沒有的功能。** 像按 E 一樣打開自己的背包，之後可用 `get-window`／`click-window` 操作：格 0 是合成成品，1-4 是 2x2 合成格，5-8 盔甲，9-35 主背包，36-44 快捷欄，45 副手。 |
| `craft` | `item`、`count`（預設 1，最多 64）、`method`（`auto`、`book`、`manual`）、`grid`、`format` | **TestDummy 沒有的功能。** 像玩家一樣合成：用已開啟的工作台，或背包的 2x2 合成格（沒開視窗時自動打開背包）。`auto` 先像點配方書一樣讓伺服器擺材料，伺服器沒擺就自己一格一格擺，再 Shift 點成品移進背包。只認得配方書裡的配方；`grid`（4 或 9 個物品 ID，逐列排列，`""` 表示空格）可以自己擺任何圖案。回報成功次數與合成前後的數量；材料不夠時列出配方（標籤寫成 `#minecraft:planks`）。 |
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
| `place-block` | `x`、`y`、`z`、`item`、`against`、`settleMs` | 對旁邊的方塊按右鍵放置方塊（依序試每個實心的面，直到有一面摸得到也看得到）。失敗時說明原因：位置已有方塊、有實體或玩家自己站在那裡、手上不是方塊、遊戲模式不能建築、每一面都太遠或被擋住（例如樹葉）、方塊放不住（需要支撐），或伺服器把它撤回（保護插件、出生點保護、反作弊；附上收到的訊息）。 |
| `place-entity` | `x`、`y`、`z`、`item`、`face`、`settleMs` | 放置盔甲座、船、礦車、生怪蛋等實體，回傳新的實體。 |
| `edit-sign` | `x`、`y`、`z`（編輯畫面已開啟時可省略）、`lines`（最多 4 行、每行 45 字）、`back`、`settleMs` | 像玩家一樣編輯告示牌（需要時先按右鍵開啟編輯畫面）。回傳告示牌目前的文字。 |
| `list-entities` | `name`、`type`、`maxDistance`（預設 16）、`limit`（預設 20）、`format` | 附近的實體，近的在前：id、類型、玩家名稱、自訂名稱（NPC、盔甲座全息圖）、`text_display` 的文字（新式全息圖，`name` 也會比對）、`item_display` 的物品、`block_display` 的方塊狀態、`interaction` 的大小、名牌（隊伍前後綴）、Tab 名稱、掉落物、位置、距離、血量。 |
| `interact-entity` | `id`、`name`、`type`、`maxDistance`、`action`（`use`／`attack`）、`settleMs`、`format` | 對最近的符合實體按右鍵或攻擊（NPC、村民、盔甲座、怪物、玩家），照玩家的觸及距離檢查。回傳實體狀態、打開的視窗與收到的訊息。 |
| `trade` | `id`／`name`／`type`、`tradeIndex`、`times`、`keepOpen`、`format` | 和村民、流浪商人或已開啟的交易視窗交易。沒有 `tradeIndex` 時列出報價；有時交易 `times` 次（像點選報價後拿走結果），回傳背包變化。 |
| `fish` | `x`、`y`、`z`、`timeoutMs`（預設 45000） | 拋竿（需要時先拿起釣竿），浮標下沉時收竿。回傳獲得的物品；沒撿到時列出地上的漁獲。 |
| `get-screen` | `format` | **TestDummy 沒有的功能。** 把目前的畫面（不是容器）讀成文字：類型、標題，再依序列出元件與編號：文字、按鈕（標示不能按的）、輸入框與內容、勾選框、滑桿、循環按鈕、物品。支援伺服器 Dialog（26.x `/dialog`：內容、輸入欄、動作按鈕）、鐵砧改名欄、確認畫面、斷線畫面（踢出原因）、死亡畫面（死因與重生）、書本（所有頁）、標題與暫停選單。 |
| `click-screen` | `index` 或 `label`、`waitMs`（預設 500）、`format` | **TestDummy 沒有的功能。** 按下畫面上的按鈕（Dialog 動作、確認／取消、重生、回到伺服器列表）。回傳之後的畫面與收到的訊息。本模組的設定畫面只給使用者操作，`click-screen`／`fill-screen` 會拒絕。 |
| `fill-screen` | `index` 或 `label`（畫面上只有一個同類元件時可省略）、`text`／`checked`／`value`（滑桿 0–1）／`option`（循環按鈕）、`waitMs`、`format` | **TestDummy 沒有的功能。** 填寫畫面上的輸入：Dialog 的文字、勾選、數值範圍、選項，鐵砧改名欄（伺服器會像打字一樣收到）。`label` 也會比對元件前面的文字。超過長度限制時回錯誤。 |
| `read-book` | `slot`（預設手上的書）、`format` | **TestDummy 沒有的功能。** 不打開就讀成書或書與羽毛筆：標題、作者、世代、每一頁的文字。畫面上打開的書（講台、插件）用 `get-screen`。 |
| `edit-book` | `pages`（最多 100 頁、每頁 1024 字）、`title`（最多 32 字，簽名）、`waitMs`、`format` | **TestDummy 沒有的功能。** 書寫主手或副手的書與羽毛筆（像在書本畫面打字後按完成）；有 `title` 時簽名成成書。回傳之後的書。 |
| `move-to` | `x`、`z`、`y`（選填）、`sprint`、`dig`、`path`（預設 true）、`tolerance`（預設 0.5）、`timeoutMs`（預設 30000）、`format` | **TestDummy 沒有的功能。** 用按鍵走到 x/z（不是傳送：壓力板、區域插件、反作弊看到的是正常移動）。在已載入範圍內尋路：走路（含斜走）、跳上一格、往下掉最多三格，避開岩漿、火、仙人掌、岩漿塊、甜莓叢、蜘蛛網與粉雪。`dig: true` 另外挖開擋路的軟方塊（樹葉、原木、泥土、沙；不挖容器、硬石頭，也不挖上面有沙或礫石的方塊）。卡住時最多重新規劃 3 次。找不到完整路線時走到最近能到的地方並回報「partial」。`path: false` 照舊直線走。回傳結果、最後位置與訊息。 |
| `pickup-nearby` | `radius`（預設 8，最多 24）、`item`、`max`（預設 20）、`dig`、`timeoutMs`（預設 60000）、`format` | **TestDummy 沒有的功能。** 由近到遠走到附近的掉落物旁讓遊戲撿起（和 `move-to` 一樣會尋路）。回傳撿進背包的東西，以及走不到的掉落物。 |
| `press-keys` | `keys`（`forward`、`back`、`left`、`right`、`jump`、`sneak`、`sprint`）、`durationMs`（預設 500）、`format` | **TestDummy 沒有的功能。** 同時按住幾個移動鍵一段時間（跳一下、蹲下、側移）。先用 `look` 轉向。回傳位置變化與訊息。 |
| `read-effects` | `sinceId`、`types`（`sound`／`particle`）、`match`、`maxDistance`、`limit`（預設 50）、`timeoutMs` | **TestDummy 沒有的功能。** 伺服器送來的音效與粒子（不含客戶端自己的腳步聲與環境音），檢查插件有沒有播放：id、類別、音量、音高／數量、範圍、速度、位置、距離、音效跟隨的實體。最多保留 1000 筆，和訊息紀錄分開。 |
| `screenshot` | `scale`（0.05–1，預設 0.5）、`x`、`y`、`width`、`height` | **TestDummy 沒有的功能。** 擷取遊戲畫面（含 GUI），可裁切與縮小，以 PNG 圖片回傳。視窗最小化時無法截圖（不會繪製畫面），在背景沒有焦點則可以。只在需要看畫面時使用。 |
