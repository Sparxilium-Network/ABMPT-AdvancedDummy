<img src="src/main/resources/assets/abmpt-advanceddummy/icon.png" alt="" width="96" align="right">

# ABMPT-AdvancedDummy

> 最後修改：2026-12-10 ｜ 基於 commit：4d3f4cf

[English](README.md) ｜ 繁體中文

> [!WARNING]
> **概念驗證（POC）階段，請勿用於生產環境。** 模組會讓本機的 AI 透過 MCP 以你的玩家身分操作遊戲（聊天、執行指令、點擊 GUI、截圖）。服務只綁定 `127.0.0.1` 並需要 token，但任何拿到 token 的本機程式都能操作這個客戶端。請只在開發用的測試環境中使用。

在真正的 Minecraft 客戶端（NeoForge）裡提供 MCP 服務，讓 AI（Claude Code、Codex CLI、Gemini CLI 等）以真實玩家的身分驗收插件。工具名稱與參數沿用 [ABMPT-TestDummy](https://github.com/Sparxilium-Network/ABMPT-TestDummy)，同一份驗收劇本兩邊都能跑；另外提供 TestDummy 做不到的功能：以純文字讀取與操作任何畫面（伺服器 Dialog、鐵砧改名、確認、斷線、死亡、書本）、用按鍵走路、記錄伺服器播放的音效與粒子、物品完整 components、玩家效果與屬性、更多 GUI 點擊方式，以及截圖。

- 支援版本：Minecraft **26.3**、NeoForge 26.3.0 以上（26.3.x）。伺服器版本不同時由伺服器端的 ViaVersion 處理。舊的 Fabric 版保留在 `legacy/fabric` 分支，不再維護。
- 聊天不簽章（內建，取代 No Chat Reports）：完全不取聊天簽章金鑰，聊天與指令都不帶簽章送出；隱藏聊天訊息旁的「不安全」「已修改」標記與「無法驗證聊天訊息」提示。強制安全聊天的伺服器（正版模式且 `enforce-secure-profile=true`）可能會拒絕這個客戶端的聊天。
- 預設以背景模式執行：視窗失焦或最小化時不會跳出暫停畫面、不會鎖住滑鼠、沒有聲音，也不顯示右上角提示（成就、教學、配方、系統提示；內容仍記進訊息紀錄）。
- 啟動時略過無障礙引導畫面，直接到標題畫面；按「多人遊戲」時略過「第三方線上遊戲」警告，直接到伺服器列表（都不改 `options.txt`）。
- 帳號由你的啟動器處理，模組不接觸任何帳號憑證。

## 安裝

1. 用你的啟動器建立 Minecraft 26.3 的 NeoForge 實例。
2. 把 `abmpt-advanceddummy-<版本>.jar` 放進實例的 `mods/`。
3. 啟動遊戲。第一次啟動會產生 `config/abmpt-advanceddummy/token`（連線用的 token）、`config.properties` 與 `activity.properties`。
4. **MCP 預設關閉。**開啟「選項 → ABMPT-AdvancedDummy…」（或「模組 → ABMPT-AdvancedDummy → 設定」），打開 MCP 後按「套用」。

## 設定 AI 用戶端

MCP 位址是 `http://127.0.0.1:3410/mcp`，以 `Authorization: Bearer <token>` 驗證。token 的格式是 `abmpt-advanced_` 加上 64 個十六進位字元（較早版本產生的純十六進位 token 仍然有效）。

最簡單的做法：遊戲內「選項 → ABMPT-AdvancedDummy…」按「複製 MCP 設定」，會把含 token 的整段設定複製到剪貼簿，貼進 `.mcp.json` 的 `mcpServers`。或者自己寫，把 token 放在環境變數：

```json
{
  "mcpServers": {
    "abmpt-advanced-dummy": {
      "type": "http",
      "url": "http://127.0.0.1:3410/mcp",
      "headers": { "Authorization": "Bearer ${ABMPT_ADVANCEDDUMMY_TOKEN}" }
    }
  }
}
```

含 token 的檔案不要提交到版本控制（`.mcp.json` 請加進 `.gitignore`）。

### 遊戲內設定

「選項」畫面最下面的「ABMPT-AdvancedDummy…」（或 NeoForge 模組清單的「設定」按鈕）會開啟扁平深色的設定畫面，左側分三類。**MCP 服務**：狀態（執行中的位址，或埠被占用等原因）、MCP 開關與埠號、複製 MCP 設定。**AI 動作**：動作紀錄、在聊天欄說明動作、輸入鎖定（見下方）。**客戶端**：背景模式、封鎖 Mojang 服務。點一下設定列就會切換或輪替，「套用」與「完成」在右下角。除了封鎖 Mojang 服務要重新啟動遊戲，其他按「套用」或「完成」當場生效。這個畫面只給使用者操作，MCP 工具可以讀但不能改。

設定存在 `config/abmpt-advanceddummy/config.properties`：

| 設定 | 預設 | 說明 |
|---|---|---|
| `mcpEnabled` | `false` | 是否啟動 MCP 服務 |
| `port` | `3410` | MCP 埠號（只綁定 127.0.0.1） |
| `backgroundMode` | `true` | 失焦／最小化時不暫停、不鎖滑鼠、靜音 |

### AI 動作

設定存在 `config/abmpt-advanceddummy/activity.properties`：

| 設定 | 預設 | 說明 |
|---|---|---|
| `hud` | `FADE` | 右上角動作紀錄：最近 5 次工具呼叫（工具名稱與重點參數，不顯示連線位址）。`FADE` 每行 10 秒後淡出，`PINNED` 常駐，`OFF` 不顯示 |
| `chatTarget` | `OFF` | 在聊天欄以 `[AI] …` 說明每個動作。`LOCAL` 只顯示在自己的聊天欄；`SERVER` 真的送出聊天訊息（其他玩家看得到，也會出現在 `read-chat` 的結果；每秒最多一則，3 秒內不重複；`send-chat` 本身不說明） |
| `chatScope` | `ACTIONS` | `ACTIONS` 不說明讀取類工具（`read-chat`、`get-screen`、`bot-status` 等）；`ALL` 全部說明 |
| `inputLock` | `true` | 每次 MCP 工具呼叫後 15 秒內，忽略你的鍵盤、滑鼠點擊、滾輪與滑鼠移動，避免誤觸干擾測試；右上角會顯示剩餘秒數。按 **Alt** 解除，直到下一次 MCP 呼叫。放開按鍵與按鈕一律放行，不會卡鍵 |

### 減少對外連線

`config/abmpt-advanceddummy/privacy.properties` 的 `blockMojangServices`（預設 `true`，改了要重新啟動）。和 MCP 無關，獨立運作。開啟時不連到 Mojang 的：

- 遙測、檢舉、Realms、好友與線上狀態（標題畫面的 Realms 與好友按鈕灰掉）
- 帳號屬性（改由本機決定：可以進伺服器、可以聊天）、玩家封鎖名單、伺服器封鎖名單

仍會連線的只有：服務位址查詢（discovery）、驗證簽章用的公鑰、自己的帳號資料（皮膚），以及連正版伺服器時的登入驗證與皮膚下載。

工具清單見 [docs/MCP-TOOLS.zh-TW.md](docs/MCP-TOOLS.zh-TW.md)。

## 授權

本專案以 GNU AGPL v3.0 或更新版本（`AGPL-3.0-or-later`）授權。

Minecraft 是 Mojang Studios / Microsoft 的商標。本專案不是官方的 Minecraft 產品，與 Mojang 及 Microsoft 沒有任何關聯；不包含也不散布任何 Minecraft 的程式碼或資源。
