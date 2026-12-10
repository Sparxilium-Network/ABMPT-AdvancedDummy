# 插件開發輔助工具實測

2026-12-10 ｜ 基於 commit：57fbbf5

## 範圍
新增的工具與參數：`list-entities` 顯示實體（text/item/block_display、interaction）、`list-inventory`／`get-window` 的 `details`（components）、`bot-status` 玩家狀態、`click-window` 的 `mode`、`read-effects`、`get-screen`／`click-screen`／`fill-screen`、`read-book`／`edit-book`、`move-to`／`press-keys`。

## 方法
開發用客戶端（26.3）連 ABMPT `advdummy-poc`（Paper 26.2 + ViaVersion），測試資料從伺服器主控台建立（summon、give、effect、playsound、particle、dialog show、setblock、kick）。全程只用文字工具，沒有截圖。

## 結果
| 項目 | 測試 | 結果 |
|---|---|---|
| 顯示實體 | summon 四種實體；`list-entities`、`name: "hologram"` | 文字、物品、方塊狀態（含預設屬性）、interaction 大小都正確；名稱搜尋找得到 text_display |
| 物品 components | give 附魔＋custom_model_data＋custom_data 的劍；`details: true` | SNBT 正確；名稱與 lore 不重複列出 |
| 玩家狀態 | effect speed、xp add | 效果等級與秒數、經驗、屬性正確。第一版把玩家預設值（attack_damage 1、waypoint 範圍）誤列，改成和玩家實體的預設基礎值比較後只剩被修改的 |
| 點擊方式 | 箱子：swap、click、drag（左鍵三格）、double、drop、drop 右鍵、clone（生存） | 6 → 2/2/2 → 收回 6 → 5 → 0；clone 在生存回錯誤 |
| 音效與粒子 | playsound levelup、particle heart | 兩筆都記錄，含位置與距離 |
| 書 | `edit-book` 兩頁 → `read-book`；加 `title` 簽名 → `read-book`；拿成書右鍵 → `get-screen` → 按 Done | 都正確，作者 AdvDummy、世代 0 |
| Dialog | multi_action：text、boolean、number_range、single_option、兩個動作 | 全部讀成文字；四種輸入都能填；按 Buy 後出現原版的指令確認畫面（`say` 需要簽章），也能讀與按 Back |
| 鐵砧 | 放入圓石，`fill-screen` 改名 | 伺服器回傳改名後的結果，花費 1 級 |
| 移動 | `move-to` 衝刺 7 格、`press-keys` 跳、後退＋蹲 | 抵達、會移動。測試平台很小，後退時掉下去摔死（當時工具不會避開邊緣；b775fb4 起 `move-to` 預設尋路，不會走下超過三格的落差，`press-keys` 仍不檢查） |
| 死亡畫面 | 摔死後 `get-screen`、按 Respawn | 死因、按鈕正確，收到 respawn 事件 |
| 斷線畫面 | 主控台 kick | 標題與踢出原因、Back to Server List。第一版不在世界中時 `get-screen` 出錯（NullPointerException），已修正 |

## 注意
- Dialog 的數值滑桿沒有 `initial` 時，原版以中間值為基準對齊 step（1–10、step 1 會得到 1.5…9.5），真人玩家也一樣；工具照原版行為。
- 未驗證：MultiLineEditBox（Dialog 多行文字）、循環按鈕以外的 single_option 顯示方式。
