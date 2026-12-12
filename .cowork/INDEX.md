# .cowork 索引

| 檔案 | 摘要 | 關鍵字 |
|------|------|--------|
| `decisions/scope.md` | 定位（TestDummy 的驗收軌、真實客戶端）、方案 A（手動啟動）、改為只支援 26.3、工具沿用 TestDummy 名稱、插件開發用的純文字工具、背景模式、略過無障礙引導與多人遊戲警告、No Chat Reports（已移除，改自寫） | scope, poc, testdummy, launch, version, background, no-chat-reports, text-first, dialog |
| `decisions/build-maven.md` | 用 Maven 不用 Loom 的做法：.mc 本機 repo、Fabric API 個別模組、Knot 啟動腳本、不散布 Mojang 檔案、MixinExtras 不可用、26.3／26.4 API 差異、GitHub Actions（push main 建置、X.Y.Z-SNAPSHOT-N pre-release） | maven, loom, fabric, mojang, classpath, knot, api |
| `decisions/mcp-transport.md` | 自寫 MCP（不用官方 SDK，實測相依 9.6 MB）、Netty、無 session、127.0.0.1、token 格式、Host/Origin 檢查、遊戲內設定畫面、Claude Code／Codex／Gemini CLI 設定複製、綁定位址與來源白名單 | mcp, sdk, netty, http, token, security, settings |
| `verification/poc.md` | POC 實測：單元測試、26.3 客戶端連 ABMPT Paper 26.2 + ViaVersion、各工具、GUI、截圖、背景模式、補齊的 TestDummy 工具（click-chat、get-hud、物品、方塊、實體、交易、釣魚）、未驗證項目 | test, verification, abmpt, viaversion, screenshot, mixin, background, trade, fish, hud |
| `decisions/privacy.md` | 減少對外連線：獨立套件、預設開、擋遙測／Realms／好友／帳號屬性／封鎖名單、金鑰延後取、仍會連線的項目（是否再切掉待決定） | privacy, telemetry, realms, friends, blocklist, profile-key, mojang |
| `decisions/chat.md` | 聊天不簽章子模組（取代 No Chat Reports）：保留的功能、做法、限制、實測 | chat, signing, no-chat-reports, secure-chat, mixin |
| `decisions/neoforge.md` | NeoForge（原型後轉為主線，Fabric 凍結在 legacy/fabric）：Maven 建置、modId、事件對應、開發用客戶端、IPv6 綁定問題、實測 | neoforge, prototype, maven, modid, ipv6, run-neoforge |
| `decisions/activity.md` | AI 動作提示：右上角紀錄、聊天欄說明、防誤觸輸入鎖定（右 Alt MCP 模式、KeyMapping.setAll 跳過）、MCP 預設關閉、靜音預設只在失焦時 | activity, hud, chat, input-lock, alt, default-off |
| `verification/privacy.md` | 用 JFR 錄 socket 比較開關前後的對外連線 | privacy, jfr, network, verification |
| `verification/plugin-dev-tools.md` | 插件開發輔助工具實測：顯示實體、components、玩家狀態、點擊方式、音效粒子、書、Dialog、鐵砧、移動、死亡與斷線畫面 | dialog, anvil, book, movement, sound, particle, display, components, effects, screen |
| `decisions/window-brand.md` | 視窗圖示與標題換成 ABMPT Advanced Dummy、顯示 MCP 狀態；圖示與標題各自的顯示時機、自訂圖示（拖曳匯入、custom-icon.png） | window, icon, title, brand, taskbar |
| `decisions/gameplay-tools.md` | 合成（配方書優先、手動擺）、特殊介面文字化、move-to 尋路與 dig、place-block 失敗原因、pickup-nearby；第二批 world-time、scan-area、開門與安全移動、batch-dig、batch-place、inventory-transfer；batch-dig 智慧模式（plan／background、job-status、job-stop）；隔空放置（airPlace 預設開）與途中撿物 | craft, recipe, furnace, enchanting, pathfinding, a-star, dig, place-block, pickup, doors, batch, transfer, time, scan, job, background, smart-dig, air-place |
| `verification/gameplay-tools.md` | 合成、18 種特殊方塊、尋路、挖路、放置失敗原因、撿物；第二批時間、地形、門、安全移動、批次挖放、搬物品；智慧挖掘模式的實測與未驗證項目 | craft, pathfinding, place-block, pickup, batch, doors, verification |
