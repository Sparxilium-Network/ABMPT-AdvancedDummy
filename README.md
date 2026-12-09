# ABMPT-AdvancedDummy

> 最後修改：2026-12-09 ｜ 基於 commit：b6f67be

> [!WARNING]
> **概念驗證（POC）階段，請勿用於生產環境。** 模組會讓本機的 AI 透過 MCP 以你的玩家身分操作遊戲（聊天、執行指令、點擊 GUI、截圖）。服務只綁定 `127.0.0.1` 並需要 token，但任何拿到 token 的本機程式都能操作這個客戶端。請只在開發用的測試環境中使用。

在真正的 Minecraft 客戶端（Fabric）裡提供 MCP 服務，讓 AI（Claude Code、Codex CLI、Gemini CLI 等）以真實玩家的身分驗收插件。工具名稱與參數沿用 [ABMPT-TestDummy](https://github.com/Sparxilium-Network/ABMPT-TestDummy)，同一份驗收劇本兩邊都能跑；另外提供 TestDummy 做不到的功能，例如截圖。

- 支援版本：Minecraft **26.3**、Fabric Loader 0.20.1 以上、Fabric API。伺服器版本不同時由伺服器端的 ViaVersion 處理。
- 內嵌 [No Chat Reports](https://modrinth.com/mod/no-chat-reports)（WTFPL，Jar-in-Jar）：不送出聊天簽章、關閉遙測。已自行安裝 No Chat Reports 時，Fabric Loader 會改用版本較新的那份（版本相同時用你自己裝的），不會重複載入。
- 預設以背景模式執行：視窗失焦或最小化時不會跳出暫停畫面、不會鎖住滑鼠、沒有聲音，也不顯示右上角提示（成就、教學、配方、系統提示；內容仍記進訊息紀錄）。
- 帳號由你的啟動器處理，模組不接觸任何帳號憑證。

## 安裝

1. 用你的啟動器建立 Minecraft 26.3 的 Fabric 實例，安裝 Fabric API。
2. 把 `abmpt-advanceddummy-<版本>.jar` 放進實例的 `mods/`。
3. 啟動遊戲。第一次啟動會產生 `config/abmpt-advanceddummy/token`（連線用的 token）與 `config.properties`。

## 設定 AI 用戶端

MCP 位址是 `http://127.0.0.1:3410/mcp`，以 `Authorization: Bearer <token>` 驗證。Claude Code 的 `.mcp.json` 範例：

```json
{
  "mcpServers": {
    "advanceddummy": {
      "type": "http",
      "url": "http://127.0.0.1:3410/mcp",
      "headers": { "Authorization": "Bearer ${ABMPT_ADVANCEDDUMMY_TOKEN}" }
    }
  }
}
```

token 請放在環境變數，不要寫進會進版本控制的檔案。

`config/abmpt-advanceddummy/config.properties`：

| 設定 | 預設 | 說明 |
|---|---|---|
| `port` | `3410` | MCP 埠號（只綁定 127.0.0.1） |
| `backgroundMode` | `true` | 失焦／最小化時不暫停、不鎖滑鼠、靜音 |

工具清單見 [docs/MCP-TOOLS.md](docs/MCP-TOOLS.md)。

## 授權

本專案以 GNU AGPL v3.0 或更新版本（`AGPL-3.0-or-later`）授權。

Minecraft 是 Mojang Studios / Microsoft 的商標。本專案不是官方的 Minecraft 產品，與 Mojang 及 Microsoft 沒有任何關聯；不包含也不散布任何 Minecraft 的程式碼或資源。
