# 聊天不簽章（取代 No Chat Reports）

2026-12-10 ｜ 基於 commit：4b37242

## 決定（使用者）
- 2026-12-10 移除內嵌的 No Chat Reports，改為自己的子模組 `chat/`，Fabric 與之後的 NeoForge 共用。
- 只保留兩項：**聊天與指令不簽章**、**隱藏簽章相關警告**。不處理強制簽章的伺服器、不做伺服器端功能。
- 一律開啟，沒有設定開關（和 NCR 內嵌時相同）。

## 做法
- `ClientPacketListenerMixin`：取消 `prepareKeyPair`（不向 Mojang 取金鑰）與 `setKeyPair`（不建立 `LocalChatSession`、不送 `ServerboundChatSessionUpdatePacket`）。`signedMessageEncoder` 維持預設的 `Encoder.UNSIGNED`，`sendChat` 送出沒有簽章的 `ServerboundChatPacket`，`sendCommand` 的引數簽章也是空的，和離線帳號走同一條原版路徑。
- 同一個 mixin 把 `handleLogin` 裡的 `enforcesSecureChat()` 改為 true，不顯示「無法驗證聊天訊息」提示。
- `ChatTrustLevelMixin`：`createTag` 一律回傳 null，聊天訊息旁不加「不安全」「已修改」標記。
- 好處：jar 從約 443 KB 降到約 315 KB；建置不再從 Modrinth 下載；不用處理兩個平台不同的 Jar-in-Jar 格式。

## 限制
- 正版模式且 `enforce-secure-profile=true` 的伺服器可能拒絕聊天（沒有聊天 session）。使用者選擇不處理。

## 實測（2026-12-10）
- 開發用客戶端（離線帳號 AdvDummy）連 ABMPT `advdummy-poc`：mixin 全部套用、遊戲正常啟動；`send-chat` 一般聊天與 `run-command /msg`（有可簽章引數）都正常送達。
- 未驗證：正版帳號（確認不取金鑰、不送 session）、警告標記實際隱藏的畫面（需要另一個簽章玩家）。
