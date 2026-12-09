# 減少對外連線實測

2026-12-10 ｜ 基於 commit：57fbbf5

## 方法
開發用客戶端（帳號 AdvDummy、token `0`：authlib 仍建立正版的 `MinecraftServicesUserApiService`，所以正版帳號的連線路徑都會走到）。遊戲程序一出現就用 `jcmd JFR.configure stackdepth=512` + `JFR.start`（`jdk.SocketRead`／`jdk.SocketWrite` threshold 0）錄製，流程：啟動 → 標題畫面 25 秒 → `connect` ABMPT `advdummy-poc` → 聊天 → `disconnect`。以 `jfr print --json --stack-depth 200` 依主機與呼叫端分組。
（Windows DNS 快取在這台機器上停用，無法用來看解析過的主機；連線 IP 是共用的 CDN，也無法對應到服務。）

## 結果
| 連線（呼叫端） | 關閉 | 開啟 |
|---|---|---|
| pc.realms.minecraft.net（`RealmsClient.fetchFeatureFlags`） | 有 | 無 |
| api.minecraftservices.com 帳號屬性（`fetchProperties`） | 有 | 無 |
| api.minecraftservices.com 玩家封鎖名單（`forceFetchBlockList`） | 有 | 無 |
| api.minecraftservices.com 聊天簽章金鑰（`getKeyPair`） | 有 | 無 |
| sessionserver.mojang.com 伺服器封鎖名單（`MojangBlockListSupplier`） | 有 | 無 |
| discovery.minecraftservices.com（`MinecraftServicesDiscoveryService`） | 有 | 有 |
| api.minecraftservices.com 公鑰（`MinecraftServicesKeyInfo.fetch`） | 有 | 有 |
| sessionserver.mojang.com 自己的帳號資料（`fetchProfile`，`Minecraft.profileFuture`） | 有 | 有 |

- 開啟時 log 沒有 Realms 錯誤、mixin 都套用成功；進伺服器、聊天正常；No Chat Reports 沒有警告。
- 好友服務在這個帳號下本來就沒有連線（兩種都沒看到），只確認 mixin 套用。
- 標題畫面截圖：Realms 按鈕與好友按鈕都是灰的（當時把 `run/options.txt` 的 `onboardAccessibility` 暫時設為 false；之後模組改為一律略過無障礙引導畫面，已還原）。

## 未驗證
- 真正的微軟帳號：延後取金鑰後，在開了 enforce-secure-profile 的伺服器上由 No Chat Reports 允許簽章的流程。
