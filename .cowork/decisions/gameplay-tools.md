# 遊戲操作工具（合成、特殊介面、尋路、撿物、放置原因）

2026-12-10 ｜ 基於 commit：b775fb4

## 來源
兩個 bot 實際玩一段時間後的回報（沒有 /craft、打不開背包、特殊方塊介面看不懂），以及另一個對話提出的 5 項需求。使用者逐項決定，下面標出。

## 合成（`open-inventory`、`craft`）
- 使用者決定：兩個工具都做；`craft` 「配方書優先，失敗改手動擺」。
- 只用客戶端配方書（`ClientRecipeBook`）裡的配方：伺服器沒解鎖的配方不會送出，和真人玩家一樣（測試伺服器不會自動解鎖，要 `recipe give`）。
- 配方書路徑：`handlePlaceRecipe` 後等結果格最多 1.5 秒，再 QUICK_MOVE 結果格。手動路徑：清空合成格，逐格拿起來源、右鍵放一個、放回。
- 參數 `method` auto／book／manual、`grid`（4 或 9 格）讓 AI 自己指定擺法。缺材料時列出配方（含 `#minecraft:planks` 這類 tag）。

## 特殊介面以文字描述（`get-window`、`click-window`）
- 使用者要求「盡量用純文字，不要用圖片」。
- `WindowDetails`：玩家背包在此視窗中的格子範圍、熔爐（燃燒與進度）、釀造台（進度與燃料）、鐵砧花費、附魔台三個選項（提示、等級、青金石、買不起）、切石機與織布機選項、合成器停用格。
- `click-window` 新增 `option`（附魔台、切石機、織布機，用 `handleInventoryButtonClick`）與 `toggle`（合成器格子，用 `handleSlotStateChanged`）。
- 不支援：烽火台、講台。

## 尋路（`move-to`）
- 使用者決定：「加尋路，可選挖開」。不傳送，一律按移動鍵。
- `PathFinder`：A*、腳的位置為節點、只用已載入區塊、節點上限 40,000；走（兩側通時可斜走）、跳上一格、掉最多三格；避開岩漿、火、仙人掌、岩漿塊、營火、甜莓叢、蜘蛛網、粉雪、凋零玫瑰、鐘乳石。
- `dig`（預設關）：只挖東西南北方向，硬度 ≤ 3、沒有方塊實體、上面不是沙／礫石等會掉的方塊；樹葉成本最低。挖用 `BlockTools.digInPath`，觸及與視線檢查和 `dig-block` 相同。不會自動換工具。
- 找不到完整路線時走到最近節點並回報 `partial`；卡住時重新規劃最多 3 次；`path: false` 保留舊的直線走法。
- 已知限制：關著的木門當成牆；不會游泳路線規劃（水面只當可站立）。

## 放置失敗原因（`place-block`）
- 使用者決定：要。原因寫成文字：位置被占、實體或玩家自己擋住、手上不是方塊、遊戲模式不能建築、每一面都太遠或視線被擋（列出擋住的方塊）、方塊放不住（`InteractionResult.Fail`）、客戶端放了但伺服器撤回（`Success` 但方塊不在，附伺服器訊息，可看出保護插件）。
- 會依序試每個可貼的面，不再因為第一面被樹葉擋住就失敗。

## 撿物（`pickup-nearby`）
- 使用者決定：「要，用走的撿」。參數 radius（預設 8，最多 24）、item、max、dig、timeoutMs。
- 由近到遠走到掉落物旁，共用 move-to 的尋路；以背包前後差異回報撿到的東西，並列出走不到的掉落物。

## 第二批：時間、地形、門、安全移動、批次工作（2026-12-13）
使用者從 14 項提案中選了 world_time、auto_door、inventory_transfer、batch_dig、batch_place，並要求改進 safe_move、scan_area；
其餘（emergency_escape、auto_eat、auto_torch、light_map 獨立工具、build_structure 獨立工具、waypoints、nearby_threats）這次不做。
- 工具名稱改成 kebab-case：`world-time`、`scan-area`、`batch-dig`、`batch-place`、`inventory-transfer`；auto_door 與 safe_move 併進 `move-to`（`doors`、`closeDoors`、`avoidWater`、`maxDrop`、`avoidMobs`），light_map 併進 `scan-area` 的暗處，build_structure 就是 `batch-place` 的座標清單。
- 使用者決定：批次一次最多 512 格、動作間隔約 250 毫秒（可調 0–2000）；「第一次失敗就停」（不做 stopOnError 參數）；batch-dig 「從背包換到目前選的快捷欄格」；inventory-transfer 「給座標自己開箱、可精確數量」。
- 未問而採用的預設：move-to 預設開木門並在走過後關上（鐵門當牆）；安全選項預設關閉；scan-area 最多 32 × 32 欄、48 格高。
- 避開怪物是加成本而不是禁止：完全禁止時，目標在怪物附近就永遠走不到；結果會說明路線仍經過的步數。
- 批次工作在每一格前找「摸得到且看得到」的站位（放置時要看得到貼著的那一面），因為只走到旁邊常被已放／未挖的方塊擋住視線。
- 安全：batch-dig 不挖旁邊有岩漿、或範圍外上方有沙／礫石的方塊；inventory-transfer 拆疊後若游標還有東西只回報，不丟到地上。
- 實體常數改用註冊表查（`BuiltInRegistries.ENTITY_TYPE`）：建置用的原版 jar 把常數放在 `EntityTypes`，NeoForge 執行時在 `EntityType`，直接引用會在其中一邊失敗。

## 智慧挖掘模式（batch-dig plan／background，2026-12-13）
使用者要「AI 規劃一次、下一次命令就開挖、不必再下 MCP」，同時保留單次工具。
- 討論後決定不另開 job-start，直接把 smart 模式做進 batch-dig：`mode` run（預設，原本行為）／plan（只讀規劃）／background（立刻回傳，遊戲自己做）；另加 job-status、job-stop。
- 使用者決定：
  - 工作期間依然算 MCP（輸入維持鎖定）；這段時間 AI 只能做非互動的（讀取、發送聊天），但隨時能強制中止（job-stop）。
  - 一個工作最多 4096 格；往上最高 4 格、往下 1 格；開始時玩家必須在底部（腳的高度是範圍底部，站在範圍內或旁邊一格）。
  - 背包滿了不管；工具快壞、受傷直接停下。
  - 範圍外的水、岩漿：留牆不挖開；範圍內的水、岩漿：都選 B（先用方塊填掉再挖）。
- 未問而採用的預設（已在回覆中說明）：範圍最多 64 × 64；工具剩 10 次以下算快壞；連續 20 格走不到就停；預設時限 2 小時（最多 4 小時）；最底層下面不是實心方塊的格子留著當地板；有方塊實體（箱子等）、挖不掉、含水的方塊不挖；範圍最上層上面有沙／礫石沿用原本規則停下；走路不進水、最多往下掉 1 格。
- 被石頭包住、無法從外面看到的水：沒有別的事可做時打開只鄰接水的那一格，水流出來後再填；被包住的岩漿一律不打開，周圍留牆（安全優先）。
- 使用者退出 MCP 模式或解除自動鎖定時，視為把控制權拿回去，工作停止。
- 實測時發現並修正：視線檢查只確認射線先打到目標方塊，沒有確認是哪一面，於是可以貼到方塊背面（等於隔牆放置）。改成「那一面必須朝向眼睛」（`BlockTools.facesEye`），batch-place、place-block、interact-block 等也一起受惠。
- 受傷判斷改成每個 client tick 監看：和平難度回血很快，原本每步檢查一次會漏掉。
