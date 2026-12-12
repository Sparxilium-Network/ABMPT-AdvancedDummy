# 專案範圍

2026-12-13 ｜ 基於 commit：1686031

## 定位
- ABMPT-TestDummy（mineflayer）的「驗收軌」：在真實的 Minecraft 客戶端裡提供 MCP，補上 TestDummy 做不到的事（截圖、原生協定、客戶端實際排版、Dialog、書、資源包、真實的移動與挖放）。
- 使用者決定：用模組內的 MCP，不用 computer use；回傳以結構化文字為主，「能用純文字處理的就純文字」，截圖只在需要時用（可裁切、縮小）。

## 版本與平台
- 只支援 Minecraft 26.3（ViaVersion 與相關模組沒有 26.4 版），伺服器版本差異交給伺服器端的 ViaVersion。
- 載入器是 NeoForge（`main`）；Fabric 版凍結在 `legacy/fabric`，不再維護（見 `decisions/neoforge.md`）。
- 啟動方式：使用者自己用啟動器開遊戲，模組在遊戲內提供 MCP。不做 companion、Docker、自製啟動器（使用者 2026-12-09 決定，考慮到使用次數）。
- 帳號由啟動器處理，模組不碰憑證。開發用客戶端固定用離線帳號。

## 工具原則
- 名稱與參數沿用 TestDummy（`bot` 參數接受但忽略，`bot-create` 改為 `connect`，正規表示式是 Java 語法）；新工具用 kebab-case。
- 「像玩家一樣」：先轉頭、照玩家的觸及距離與視線檢查，再呼叫遊戲本身處理輸入的方法；只能點朝向玩家的那一面。例外是隔空放置（預設開，可關，見 `decisions/gameplay-tools.md`）。
- 工具一覽與參數只寫在 `docs/MCP-TOOLS*.md`，這裡不重複。

## 客戶端行為（一律或預設開啟）
- 背景模式：失焦不暫停、不搶滑鼠、靜音（預設只在失焦時）、不顯示右上角提示；以 mixin 在記憶體中生效，不改 options.txt。最小化時不繪製畫面，截圖會回錯誤。
- 略過無障礙引導畫面與第三方線上遊戲警告（降低自動化成本），一律生效、不改 options.txt。
- 右上角提示（toast）一律記成 `event`（插件可能用成就提示顯示訊息），背景模式下不顯示。
- 聊天不簽章：自己寫的 `chat/`（2026-12-10 取代內嵌的 No Chat Reports，見 `decisions/chat.md`）。
- 減少對外連線：`privacy/`（見 `decisions/privacy.md`）。

## 專案資訊
- AGPL-3.0-or-later、package `net.sparxilium.abmpt.advanceddummy`、modId `abmpt_advanceddummy`（資源與設定路徑用 `abmpt-advanceddummy`）、作者 Sparxilium Network。
- MCP 預設埠 3410（TestDummy 是 3400），開發用客戶端 3411。預設綁 127.0.0.1，可改綁定位址（見 `decisions/mcp-transport.md`）。
