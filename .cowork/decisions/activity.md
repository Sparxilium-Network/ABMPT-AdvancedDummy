# AI 動作提示與輸入鎖定

日期：2026-12-10，基準 commit：4d3f4cf

## 使用者的決定
- MCP 預設關閉（`mcpEnabled` 預設 false；設定檔沒有這個鍵也視為關閉）。
- 右上角動作紀錄：10 秒淡出、常駐、關閉三種都做，設定可選，預設淡出。
- 在聊天欄說明動作：選單可細選（對象：關閉／只有自己看得到／送到伺服器；範圍：只有操作／全部），預設關閉。
- 防誤觸鎖定：MCP 動作後 15 秒內鎖定使用者輸入，按 Alt 解除直到下一次 MCP 動作，預設開啟，可在設定關閉。

## 做法
- `McpProtocol.setCallListener` 在每次工具執行前通知 `Activity`（任何工具呼叫都會重新鎖定，包含讀取類）。
- 說明文字是工具名稱加參數，隱藏 `bot`、`format`、`host`、`port`、`sinceId`、`timeout*`（避免把內部 IP 說到聊天欄），值截到 24 字、整行 64 字，去掉格式碼與控制字元。
- 送到伺服器：每秒最多一則、同一句 3 秒內不重複、`send-chat` 本身不說明；會出現在 `read-chat` 結果裡（設定提示有寫）。
- 鎖定：mixin 取消 `KeyboardHandler.keyPress`／`charTyped`、`MouseHandler.onButton`／`onScroll`／`onMove`／`onDrop`；放開按鍵與按鈕一律放行避免卡鍵。MCP 工具直接操作按鍵對應與畫面元件，不經過這些方法。
- 設定檔 `activity.properties`，設定畫面新增「AI 動作」分類，按套用當場生效。

## 實測（NeoForge 開發用客戶端）
- 右上角紀錄與鎖定提示有顯示（截圖確認）；聊天說明 SERVER 模式送出 `[AI] look yaw=90 pitch=0`，讀取類與重複動作沒有送出。
- 未驗證：實際按鍵盤滑鼠被擋下與按 Alt 解除（我無法對遊戲視窗送真實輸入，要使用者手動測）、LOCAL 模式的畫面、設定畫面新分類的點擊。
