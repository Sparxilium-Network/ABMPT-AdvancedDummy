# 專案範圍

> 現況（2026-12-10，b775fb4）：載入器改為 NeoForge（見 `decisions/neoforge.md`），No Chat Reports 已改為自寫的 `chat/`（見 `decisions/chat.md`），版本 1.0.1-SNAPSHOT。下面提到 Fabric 的部分是當時的紀錄。

2026-12-10 ｜ 基於 commit：4b37242

- 定位：ABMPT-TestDummy（mineflayer）的「驗收軌」。在真實的 Fabric 客戶端裡提供 MCP，補上 TestDummy 做不到的事（截圖、原生協定、客戶端實際排版、dialog、書本、資源包）。使用者決定：以 TestDummy 為基礎，增加它做不到的功能。
- 使用者決定：用模組內的 MCP，不用 computer use；回傳以結構化文字為主，截圖只在需要時用，而且可裁切／縮小。
- 版本：原本指定只支援 26.4；實作中發現 ViaVersion（最新 5.12.4-SNAPSHOT）只支援到 26.3、No Chat Reports 也沒有 26.4 版，使用者決定**改為只支援 26.3**。伺服器版本差異交給伺服器端的 ViaVersion（使用者：伺服器版本不重要）。
- 啟動方式：先做方案 A（使用者自己用啟動器開遊戲，模組在遊戲內提供 MCP）。方案 B（常駐 companion 透過 Prism CLI 按需啟動）與 C（自製啟動器）在 POC 確認後再討論（使用者指示）。
- 2026-12-09 使用者決定：考慮到使用次數，**不做** Docker 容器 companion（在容器內以 Prism Launcher 建立／啟動多個客戶端、依 `bot` 轉送工具）的方案，回歸純模組（方案 A）。跨網段問題因客戶端跑在開發主機上（兩個網段都連得到）而不存在。
- 工具名稱與參數沿用 TestDummy，`bot` 參數接受但忽略；`bot-create` 改為 `connect`。正規表示式是 Java 語法。POC 範圍：bot-status、connect/disconnect/reconnect、send-chat、run-command、read-chat、wait-for-message、list-inventory、get-window、click-window、close-window、interact-block（為了驗證 GUI 而加）、screenshot。2026-12-09 使用者決定先補齊 TestDummy 的工具（`bot-list`、`bot-remove` 不需要），已加入 `format: tagged`、`click-chat`、`get-hud`、`look`、`hold-item`、`use-item`、`toss-item`、`set-settings`、`block-info`、`find-blocks`、`dig-block`、`place-block`、`place-entity`、`edit-sign`、`list-entities`、`interact-entity`、`trade`、`fish`。原則是「像玩家一樣」：先轉頭、照玩家的觸及距離與視線檢查，再呼叫遊戲本身處理輸入的方法（例如挖掘時在 `continueAttack` 裡持續 `continueDestroyBlock`，因為背景模式沒有按住左鍵）。
- 2026-12-09 使用者決定再加插件開發常用的功能，並要求「能用純文字處理的就純文字，盡量避免需要調用截圖」：Dialog、鐵砧輸入、通用畫面（確認、斷線、死亡、簽章提示）、書、走路、顯示實體、物品 components、音效粒子、玩家狀態、更多點擊方式。做法是以元件為單位把畫面讀成文字（`get-screen`），並以 `click-screen`／`fill-screen` 操作；走路用按鍵（`move-to` 沒有尋路，遠距離仍用 tp）。實測見 `verification/plugin-dev-tools.md`。
- `interact-block` 照真人：先轉頭看向目標、等 150 ms 讓朝向送出，再右鍵；先用射線（OUTLINE）檢查視線，被擋住時回報擋住的方塊，不送封包。
- 背景模式（使用者要求）：最小化／失焦不出現暫停畫面、不搶滑鼠、不發出聲音。以 mixin 在記憶體中生效，不改 options.txt；`config.properties` 的 `backgroundMode` 可關閉。最小化時遊戲不繪製畫面，截圖會回錯誤（還原到背景、沒有焦點時可以截）。
- 無障礙引導畫面（使用者要求，降低自動化成本）：第一次啟動、或上次沒按「繼續」就關掉遊戲時都會出現。以 `GuiOnboardingMixin` 讓 `Gui.addInitialScreens` 讀到的 `onboardAccessibility` 一律為 false，一律生效（不受 backgroundMode 影響），不改 options.txt。實測：options.txt 為 true 時啟動直接到 TitleScreen。
- 第三方線上遊戲警告（使用者要求，同上）：按「多人遊戲」時出現的 `SafetyScreen`。只有 `TitleScreen` 多人遊戲按鈕的 lambda 讀 `skipMultiplayerWarning`，以 `MultiplayerWarningMixin` 讓它讀到 true，一律生效、不改 options.txt。實測：options.txt 為 false 時按「多人遊戲」直接到 `JoinMultiplayerScreen`。
- 右上角提示（toast）：使用者選擇自己做而不用外部模組（候選是 Toast Remover，MIT）。理由：插件可能用成就提示顯示訊息，所以一律記成 `event`（`toast [類型] 標題: 內容`，不新增訊息類型，維持與 TestDummy 一致）；背景模式下不顯示。
- No Chat Reports：**2026-12-10 使用者決定移除，改為自己寫的 `chat/` 子模組**（見 `decisions/chat.md`）。以下是原本的內嵌紀錄。2026-12-09 使用者決定以 Jar-in-Jar 內嵌，重點是關閉遙測與不必要的連線。授權 WTFPL（可自由重新散布）。固定版本 Fabric-MC26.3-v2.21.3，建置時從 Modrinth 下載並檢查 SHA-512（jar 不進 git）。檢查過 jar：本身沒有任何網路連線（只有在 GUI 開啟 wiki 連結），預設 `disableTelemetry: true`（讓遙測 session 變成 DISABLED）、不送 profile 公鑰、`defaultSigningMode: PROMPT`。使用者自己也裝了 NCR 時，Fabric Loader（`ModPrioSorter`）先比版本、版本相同時選最上層的那份，實測只載入一份。NCR 依賴完整的 `fabric-api`。
- 帳號由啟動器處理，模組不碰憑證。開發用客戶端固定用離線帳號。
- 專案資訊：AGPL-3.0-or-later、package `net.sparxilium.abmpt.advanceddummy`、mod id `abmpt-advanceddummy`、作者 Sparxilium Network。MCP 預設埠 3410（TestDummy 是 3400）。
- 網路：只綁 127.0.0.1（使用者：之後再談區網）。
