# 減少對外連線

2026-12-10 ｜ 基於 commit：57fbbf5

## 決定（使用者）
- 擋掉 No Chat Reports 沒擋的 Mojang 連線，並「盡量減少對外連線」；帳號屬性與封鎖名單也砍掉。
- 和 MCP 分開：**同一個模組、獨立套件** `privacy/`（自己的進入點、設定檔、mixin 設定檔），不依賴 MCP 的程式。
- 聊天簽章金鑰：**延後到需要時才取**（不是完全擋掉），避免微軟帳號進不了開了 enforce-secure-profile 的伺服器。
- Realms 與好友：**全部停用**。
- 開關：`config/abmpt-advanceddummy/privacy.properties` 的 `blockMojangServices`，預設 `true`；只有明確寫 `false` 才關閉，讀取失敗時視為開啟。關閉時 mixin plugin 完全不套用。

## 做法
- `Minecraft.createUserApiService` 的回傳值包成 `LocalUserApiService`：帳號屬性固定為 SERVERS_ALLOWED + CHAT_ALLOWED（沒有 Realms、好友、遙測旗標，所以好友畫面、遙測選項也跟著停用），不下載玩家封鎖名單、遙測 session 為 DISABLED、不能檢舉；只有 `getKeyPair` 交給原本的服務。
- 好友：`createFriendsService` 換成 `NoFriendsService`（一律 SERVICE_NOT_AVAILABLE），`RemoteFriendListUpdateHandler.start` 不啟動輪詢。
- Realms：`RealmsClient.fetchFeatureFlags`（建立 RealmsClient 時就會查）回傳空集合，`RealmsClient.execute`（所有 Realms 請求）丟出例外，`RealmsAvailability.get` 回傳「已停用」的錯誤。標題畫面的 Realms 按鈕原本和多人遊戲按鈕共用啟用狀態，使用者要求直接灰掉：`TitleScreen.init` 之後把 `menu.online` 按鈕設為 inactive。好友按鈕（`CommonButtons.friends`，26.3 新增）也一律灰掉。
- 伺服器封鎖名單：`AddressCheck.createFromService`（patchy `MojangBlockListSupplier`，第一次連線時向 sessionserver 取）換成全部允許。
- 金鑰：`AccountProfileKeyPairManager.prepareKeyPair` 在玩家還沒進入世界時（遊戲啟動、打開多人遊戲畫面）回傳空的。No Chat Reports 啟動時用這個判斷帳號能不能簽章，所以 `PrivacyClient` 在 CLIENT_STARTED 以反射呼叫 `NCRClient.setSigningKeysPresent(true)`（正版帳號才呼叫；失敗只記警告）。進入伺服器後，只有 NCR 允許簽章時遊戲才會用到真正的金鑰管理器，那時才取。

## 仍會連線（沒有擋）
- `discovery.minecraftservices.com`：服務位址查詢，登入驗證、皮膚等都靠它。
- `api.minecraftservices.com` 的公鑰（`MinecraftServicesKeyInfo`）：驗證皮膚等資料的簽章。
- `sessionserver.mojang.com` 的自己帳號資料（`Minecraft.profileFuture`）。
- 連正版伺服器時的 session join 與其他玩家皮膚。

前三項是否也要切掉（會影響皮膚與簽章驗證）尚待使用者決定，目前保留。

## 驗證
見 `verification/privacy.md`。
