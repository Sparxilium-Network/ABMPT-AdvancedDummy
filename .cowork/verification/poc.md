# POC 實測（Fabric 時期）

> 這是 Fabric 版的 POC 紀錄；NeoForge 下的補測見 `decisions/neoforge.md`，之後的工具實測見 `verification/plugin-dev-tools.md`、`verification/gameplay-tools.md`。

2026-12-10 ｜ 基於 commit：57fbbf5

## 環境
- Windows 11、Zulu JDK 25.0.4.1、Maven 3.10.0。
- 客戶端：Minecraft 26.3 + Fabric Loader 0.20.1 + Fabric API 0.169.0+26.3 + No Chat Reports 26.3-v2.21.3，以 `tools/run-client.ps1` 啟動（離線帳號 AdvDummy）。
- 伺服器：ABMPT 測試伺服器（Paper 26.2-135、FreedomChat 1.7.9、ViaVersion 5.12.3-SNAPSHOT）。ViaVersion 5.12.3 已含 `Protocol26_2To26_3`。測完已停機（未刪除）。

## 結果
- `mvn package`：單元測試 11 項通過（McpProtocol 4、HttpGuard 4、MessageLog 3）。
- HTTP：無 token 401、錯誤 Host 403、GET 405；initialize 協商版本與 instructions 正常。
- 工具（26.3 連 Paper 26.2 + Via）：
  - `connect` 進入世界；`bot-status` 回傳座標、維度、遊戲模式、線上玩家等。
  - `run-command`：`/give` 帶自訂名稱與 lore、`expect` 正常；`tellraw` 的 run_command + show_text 按鈕解析為 `button [1] "[Click me]" run_command /say hi (hover: Says hi)`。
  - `send-chat` + `wait-for-message` 正常。FreedomChat 讓玩家聊天以 system 訊息送達，所以類型是 `system`（和 TestDummy 一樣）。
  - `list-inventory` 顯示自訂名稱與 lore。
  - `interact-block` 開箱子 → `get-window` 顯示 `minecraft:generic_9x3`、第 13 格的自訂名稱與 lore → `click-window` shift 點擊移到背包 → `close-window`。
  - 第一次 `interact-block` 沒有打開箱子：截圖發現玩家與箱子間有雪塊擋住（Paper 會擋視線外的互動）。之後加了先轉頭與射線檢查，被擋住時回報 `Line of sight blocked by minecraft:snow at 1 105 0`。
  - `screenshot`：視窗沒有焦點時可截圖（含 GUI）；最小化時回傳錯誤。
- 背景模式：在世界中取得焦點時 `mouseGrabbed: false`；以 `ShowWindow(SW_MINIMIZE)` 最小化後 `screen: none`（沒有暫停畫面），`run-command` 照常；以 `SW_SHOWNOACTIVATE` 還原到背景後可截圖。mixin（`defaultRequire: 1`）都套用成功，log 沒有錯誤。

## 右上角提示
- 背景模式下 `/advancement grant`、`/recipe give`、進服時的教學與「聊天訊息無法驗證」系統提示都沒有顯示（截圖確認），並記成 `event`：`toast [advancement/task] Stone Age: Mine Stone with your new Pickaxe`、`toast [recipe] New recipes unlocked`、`toast [tutorial] Social Interactions Press P to open`、`toast [system] Chat messages can't be verified: ...`。

## 補齊 TestDummy 工具（2026-12-09）
同一個環境，以下都在遊戲中實測通過：
- `format: tagged`：`tellraw` 輸出 `<gold>Shop </gold><green><bold>[Buy]</bold></green>...`。
- `click-chat`：列出按鈕、以文字選按鈕執行 run_command、suggest_command 預設只回報、`send` + `append` 送出。
- `get-hud`：側欄（隊伍前綴、分數）、Boss 血條、Tab 列表、`belowName: null`。
- `hold-item`（快捷欄、頭盔、副手）、`look`、`use-item`（丟雪球、拉弓 1200 ms 射出箭）、`toss-item`、`set-settings`。
- `block-info`、`find-blocks`（`*_sign`、水）、`edit-sign`、`dig-block`（鑽石鎬挖石頭 300 ms）、`place-block`、`place-entity`（盔甲座）、`interact-block`（`sneak`）。
- `list-entities`（自訂名稱、掉落物）、`interact-entity`（攻擊盔甲座、右鍵村民開啟交易視窗）、`trade`（列出報價、交易 2 次，背包變化正確）、`fish`（釣到鮭魚）。
- 實測中發現並修正：
  - 超過 256 字的指令讓伺服器以 `Failed to decode packet 'serverbound/minecraft:chat_command'` 斷線 → 送出前檢查長度。
  - 一次解鎖多個配方時有十幾則 `toast [recipe]` → 同一個 tick 合併成一則並列出配方。
  - 交易時付款格中的材料沒算進背包變化 → 計入付款格與游標。

## 未驗證
- 靜音只確認 mixin 套用成功，沒有實際聽輸出。
- 視窗第一次開啟時仍會取得焦點（作業系統行為，背景模式沒有處理）。
- 用一般啟動器（官方、Prism）安裝模組的情況、Mojang 內建 Java runtime。
- 標題、action bar、`reconnect`。（kick 與死亡、重生事件、斷線畫面後來在 `verification/plugin-dev-tools.md` 驗證過。）
- `fish` 的漁獲常掉在玩家附近但沒撿起（測試平台懸空，漁獲掉到下方），回傳中會列出地上的漁獲。
- `click-chat` 的 `custom` 點擊事件（需要支援的插件）、插件商店的交易視窗。
