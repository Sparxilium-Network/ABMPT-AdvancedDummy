# AI 動作提示與輸入鎖定

日期：2026-12-10，基準 commit：4d3f4cf

## 使用者的決定
- MCP 預設關閉（`mcpEnabled` 預設 false；設定檔沒有這個鍵也視為關閉）。
- 右上角動作紀錄：10 秒淡出、常駐、關閉三種都做，設定可選，預設淡出。
- 在聊天欄說明動作：選單可細選（對象：關閉／只有自己看得到／送到伺服器；範圍：只有操作／全部），預設關閉。
- 防誤觸鎖定：最初是「MCP 動作後 15 秒內鎖定、按 Alt 解除」，同日改為 `lockMode`（見下方「修改」）。

## 做法
- `McpProtocol.setCallListener` 在每次工具執行前通知 `Activity`（任何工具呼叫都會重新鎖定，包含讀取類）。
- 說明文字是工具名稱加參數，隱藏 `bot`、`format`、`host`、`port`、`sinceId`、`timeout*`（避免把內部 IP 說到聊天欄），值截到 24 字、整行 64 字，去掉格式碼與控制字元。
- 送到伺服器：每秒最多一則、同一句 3 秒內不重複、`send-chat` 本身不說明；會出現在 `read-chat` 結果裡（設定提示有寫）。
- 鎖定：mixin 取消 `KeyboardHandler.keyPress`／`charTyped`、`MouseHandler.onButton`／`onScroll`／`onMove`／`onDrop`；放開按鍵與按鈕一律放行避免卡鍵。MCP 工具直接操作按鍵對應與畫面元件，不經過這些方法。
- 設定檔 `activity.properties`，設定畫面新增「AI 動作」分類，按套用當場生效。

## 實測（NeoForge 開發用客戶端）
- 右上角紀錄與鎖定提示有顯示（截圖確認）；聊天說明 SERVER 模式送出 `[AI] look yaw=90 pitch=0`，讀取類與重複動作沒有送出。
- 未驗證：實際按鍵盤滑鼠被擋下與按 Alt 解除（我無法對遊戲視窗送真實輸入，要使用者手動測）、LOCAL 模式的畫面、設定畫面新分類的點擊。

## 修改（同日，使用者回饋後）
- 使用者在自己的遊戲回報「滑鼠無法操控」：原因是背景模式完全擋掉 `grabMouse`，點進遊戲也無法轉視角（不是輸入鎖定，當時沒有 MCP 呼叫）。改為只擋自動鎖定，使用者按鍵或點擊後 0.5 秒內的鎖定放行。
- 背景模式拆成各項（`background.properties`）：失焦不暫停、靜音（一律／只在失焦時／不靜音）、隱藏提示、不自動鎖定滑鼠；設定畫面在背景模式下列出。
- 輸入鎖定改為 `lockMode`：OFF／MANUAL（預設）／AUTO。使用者決定：切換鍵預設右 Alt（左 Alt 會和 Alt+Tab 誤觸），在「控制」可改；手動與自動兩種都保留；MCP 模式右上角常駐提示；AI 不管在不在 MCP 模式都能用工具。舊的 `inputLock=true／false` 讀成 AUTO／OFF。
- 26.x 的按鍵代碼是 SDL scancode：右 Alt 是 `InputConstants.KEY_RALT`（230），一開始用 GLFW 的 346 結果顯示成 `key.keyboard.346`。按鍵動作 REPEAT 是 -1。
- 2026-12-10（ef8645d）：關閉畫面或視窗重新取得焦點時，原版用 `KeyMapping.setAll()` 重新讀實體按鍵，鎖定中按住的鍵會漏進去。`InputLockKeySyncMixin` 在鎖定時跳過它。鎖定在所有畫面（包含主選單）都生效。
- 實測：「控制」裡出現 ABMPT-AdvancedDummy 分類與「Right Alt」；新設定檔正確產生。未驗證（需要使用者實際按鍵）：右 Alt 進出 MCP 模式、點擊後能轉視角、只在失焦時靜音。
- 2026-12-10（基於 135e219）：使用者決定靜音預設改為「只在失焦時」（`UNFOCUSED`）。只改預設，已存在的設定檔不動。實測刪除 `background.properties` 後重新產生為 `sound=UNFOCUSED`。
