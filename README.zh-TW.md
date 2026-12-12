<div align="center">

<img src="src/main/resources/assets/abmpt-advanceddummy/icon.png" alt="ABMPT-AdvancedDummy" width="128" height="128">

# ABMPT-AdvancedDummy

[English](README.md) ｜ 繁體中文

</div>

> 最後修改：2026-12-13 ｜ 基於 commit：1686031

> [!WARNING]
> **概念驗證（POC）階段，請勿用於生產環境。** 模組會讓本機的 AI 透過 MCP 以你的玩家身分操作遊戲（聊天、執行指令、點擊 GUI、截圖）。服務預設只綁定 `127.0.0.1` 並需要 token，但任何拿到 token 的本機程式都能操作這個客戶端。改綁網路位址時 token 以明文 HTTP 傳送，只在信任的網路這樣做。請只在開發用的測試環境中使用。

在真正的 Minecraft 客戶端（NeoForge）裡提供 MCP 服務，讓 AI（Claude Code、Codex CLI、Gemini CLI 等）以真實玩家的身分驗收插件。工具名稱與參數沿用 [ABMPT-TestDummy](https://github.com/Sparxilium-Network/ABMPT-TestDummy)，同一份驗收劇本兩邊都能跑；另外提供 TestDummy 做不到的功能：以純文字讀取與操作任何畫面（伺服器 Dialog、鐵砧改名、確認、斷線、死亡、書本）、用按鍵沿著找到的路線走路（會開木門，可選擇避開水、大落差與怪物，或挖開樹葉等軟方塊）與撿起掉落物、像玩家一樣一格一格挖掉或蓋出整個範圍（自動選工具、補方塊）、只要一次呼叫就在背景挖空最多 64 × 64 的範圍（先填掉水和岩漿、留牆不讓水流進來、不會卡住、途中撿起掉落物）、用隔空放置放方塊（不需要旁邊有方塊或看得到；可關掉改成和真人完全一樣）、和箱子之間精確數量地搬物品、讀取遊戲時間、天氣與能不能睡覺、整理周圍地形摘要（地面高度、水、岩漿、落差、會生怪的暗處）、用配方書或手動合成、以文字讀取熔爐、釀造台、附魔台等特殊介面、說明方塊放不下去的原因、記錄伺服器播放的音效與粒子、物品完整 components、玩家效果與屬性、更多 GUI 點擊方式，以及截圖。

- 支援版本：Minecraft **26.3**、NeoForge 26.3.0 以上（26.3.x）。伺服器版本不同時由伺服器端的 ViaVersion 處理。舊的 Fabric 版保留在 `legacy/fabric` 分支，不再維護。
- 聊天不簽章（內建，取代 No Chat Reports）：完全不取聊天簽章金鑰，聊天與指令都不帶簽章送出；隱藏聊天訊息旁的「不安全」「已修改」標記與「無法驗證聊天訊息」提示。強制安全聊天的伺服器（正版模式且 `enforce-secure-profile=true`）可能會拒絕這個客戶端的聊天。
- 預設以背景模式執行：視窗失焦或最小化時不會跳出暫停畫面、不會自動鎖住滑鼠（你自己點擊遊戲或按鍵時照常鎖定）、失焦時沒有聲音，也不顯示右上角提示（成就、教學、配方、系統提示；內容仍記進訊息紀錄）。每一項都能在設定裡分別開關，靜音也可以改成一律或不靜音。
- 啟動時略過無障礙引導畫面，直接到標題畫面；按「多人遊戲」時略過「第三方線上遊戲」警告，直接到伺服器列表（都不改 `options.txt`）。
- 帳號由你的啟動器處理，模組不接觸任何帳號憑證。

## 安裝

1. 用你的啟動器建立 Minecraft 26.3 的 NeoForge 實例。
2. 把 `abmpt-advanceddummy-<版本>.jar` 放進實例的 `mods/`。
3. 啟動遊戲。第一次啟動會產生 `config/abmpt-advanceddummy/token`（連線用的 token）、`config.properties` 與 `activity.properties`。
4. **MCP 預設關閉。**開啟「選項 → ABMPT-AdvancedDummy…」（或「模組 → ABMPT-AdvancedDummy → 設定」），打開 MCP 後按「套用」。

## 設定 AI 用戶端

MCP 位址是 `http://127.0.0.1:3410/mcp`（或你設定的綁定位址，見下方），以 `Authorization: Bearer <token>` 驗證。token 的格式是 `abmpt-advanced_` 加上 64 個十六進位字元（較早版本產生的純十六進位 token 仍然有效）。

最簡單的做法：遊戲內「選項 → ABMPT-AdvancedDummy…」按你用的 AI 用戶端那一列，會把含 token 的整段設定複製到剪貼簿：

| 列 | 貼到哪裡 |
|---|---|
| Claude Code | `.mcp.json` 的 `mcpServers` |
| Codex | `~/.codex/config.toml`（`[mcp_servers.abmpt-advanced-dummy]` 區段，含 `tool_timeout_sec = 120`） |
| Gemini CLI | Gemini CLI `settings.json` 的 `mcpServers`（`httpUrl`、`timeout` 120000 毫秒）；不適用於 Antigravity |
| Antigravity | Google Antigravity 完整的 `mcp_config.json`（`serverUrl`、`timeoutSeconds` 120），見下方 |

或者自己寫，把 token 放在環境變數：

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

#### Google Antigravity

Antigravity 不吃 Gemini CLI 的格式：網址要用 `serverUrl`（不是 `httpUrl`），逾時是 `timeoutSeconds`，單位是秒（不是毫秒的 `timeout`）。**Antigravity** 那一列會複製完整的 `mcp_config.json`：

```json
{
  "mcpServers": {
    "abmpt-advanced-dummy": {
      "serverUrl": "http://127.0.0.1:3410/mcp",
      "headers": {
        "Authorization": "Bearer <token>"
      },
      "timeoutSeconds": 120,
      "disabled": false
    }
  }
}
```

位址、埠號與 token 都是目前 MCP 服務的實際值。放的位置三選一：

1. **單一 workspace、還沒有設定檔（建議）**：在 workspace 根目錄建立 `.agents` 資料夾，把複製的內容存成 `.agents/mcp_config.json`。只對這個 workspace 有效。
2. **單一 workspace、已經有 `.agents/mcp_config.json`**：不要覆蓋。只把 `"abmpt-advanced-dummy": { … }` 這一項貼進既有的 `mcpServers` 物件（前一項後面要補逗號），其他伺服器保留。
3. **所有 workspace**：用同樣的方式合併進全域的 `~/.gemini/config/mcp_config.json`（Windows 是 `%USERPROFILE%\.gemini\config\mcp_config.json`）。會影響所有專案，建議優先用 1 或 2。

接著在 Antigravity 重新載入 MCP 伺服器（或重開），應該會列出 42 個工具。檔案裡有 token，記得把 `.agents/mcp_config.json` 加進 workspace 的 `.gitignore`。

**授權提示**：Antigravity 預設每次呼叫 MCP 工具都會詢問。只想對這個伺服器不再詢問，在 Antigravity 自己的權限設定加入 allow 規則 `mcp(abmpt-advanced-dummy/*)`（App：Settings → General → Global Permissions；CLI：它的權限設定）。Antigravity 沒有文件記載 workspace 層級的權限檔，所以這個模組不會寫入。不要用 `mcp(*)` 這類更寬的規則，那會連其他 MCP 伺服器一起放行。

### 遊戲內設定

標題畫面圖示列最後面的 ABMPT 圖示按鈕（在模組、好友、語言、協助工具旁邊）、「選項」畫面最下面的「ABMPT-AdvancedDummy…」，或 NeoForge 模組清單的「設定」按鈕，都會開啟扁平深色的設定畫面，左側分四類。**MCP 服務**：狀態（執行中的位址，或埠被占用等原因）、MCP 開關、埠號、綁定位址、允許的來源、Claude Code／Codex／Gemini CLI／Google Antigravity 的複製按鈕。**AI 動作**：動作紀錄、在聊天欄說明動作、輸入鎖定（見下方）。**客戶端**：背景模式、封鎖 Mojang 服務。**視窗**：何時替換視窗圖示與標題、自訂圖示（見下方）。點一下設定列就會切換或輪替，「套用」與「完成」在右下角。除了封鎖 Mojang 服務要重新啟動遊戲，其他按「套用」或「完成」當場生效。這個畫面只給使用者操作，MCP 工具可以讀但不能改。

設定存在 `config/abmpt-advanceddummy/config.properties`：

| 設定 | 預設 | 說明 |
|---|---|---|
| `mcpEnabled` | `false` | 是否啟動 MCP 服務 |
| `port` | `3410` | MCP 埠號 |
| `bindAddress` | `127.0.0.1` | MCP 服務監聽的 IP 位址（只接受 IP，不接受主機名稱）。`127.0.0.1` 只有這台電腦連得到；區網位址（例如 `192.168.1.20`）讓 `allowedClients` 裡的其他電腦也能連；`0.0.0.0` 監聽所有網卡，包含 VPN 與虛擬網卡。不是本機位址時，因為 token 以明文 HTTP 傳送，設定畫面會顯示紅字警告、log 也會寫警告。位址不在這台電腦上時，狀態列會顯示錯誤 |
| `allowedClients` | （空） | 其他可以連線的電腦：IP 或網段（CIDR），以逗號分隔，例如 `192.168.1.50, 192.168.1.0/24`。這台電腦一律允許（本機、綁定位址與自己網卡的位址，經由本機轉送的 WSL 連線也算）。其他連線一建立就關閉，每個位址記一次 log |
| `backgroundMode` | `true` | 背景模式總開關；各項在 `background.properties` |

`background.properties`（只在 `backgroundMode` 開啟時生效）：

| 設定 | 預設 | 說明 |
|---|---|---|
| `noPause` | `true` | 失焦或最小化時不跳出暫停畫面 |
| `sound` | `UNFOCUSED` | 靜音：`ALWAYS` 一律、`UNFOCUSED` 只在失焦時（切回遊戲就有聲音）、`OFF` 不靜音。不改遊戲的音量設定；伺服器播放的音效仍會被 `read-effects` 記錄 |
| `hideToasts` | `true` | 不顯示右上角提示（仍記進訊息紀錄） |
| `noAutoGrab` | `true` | 連上伺服器或關閉畫面時不自動鎖定滑鼠；你自己點擊或按鍵時照常鎖定 |

### AI 動作

設定存在 `config/abmpt-advanceddummy/activity.properties`：

| 設定 | 預設 | 說明 |
|---|---|---|
| `hud` | `FADE` | 右上角動作紀錄：最近 5 次工具呼叫（工具名稱與重點參數，不顯示連線位址）。`FADE` 每行 10 秒後淡出，`PINNED` 常駐，`OFF` 不顯示 |
| `chatTarget` | `OFF` | 在聊天欄以 `[AI] …` 說明每個動作。`LOCAL` 只顯示在自己的聊天欄；`SERVER` 真的送出聊天訊息（其他玩家看得到，也會出現在 `read-chat` 的結果；每秒最多一則，3 秒內不重複；`send-chat` 本身不說明） |
| `chatScope` | `ACTIONS` | `ACTIONS` 不說明讀取類工具（`read-chat`、`get-screen`、`bot-status` 等）；`ALL` 全部說明 |
| `lockMode` | `MANUAL` | 鎖定你的鍵盤、滑鼠點擊、滾輪與滑鼠移動，避免誤觸干擾測試。`MANUAL`：按 **MCP 模式**鍵（預設**右 Alt**，可在「控制」的 ABMPT-AdvancedDummy 分類修改）立刻進入 MCP 模式，再按一次退出，右上角常駐提示。`AUTO`：同 `MANUAL`，另外在每次 MCP 工具呼叫後鎖定 15 秒，按同一個鍵解除到下一次呼叫。`OFF`：不鎖定。不管哪一種，AI 都能使用工具。放開按鍵與按鈕一律放行，不會卡鍵。（舊版的 `inputLock=true／false` 視為 `AUTO`／`OFF`。） |

### 視窗圖示與標題

`config/abmpt-advanceddummy/window.properties`（設定畫面「視窗」分類也能改，一秒內生效）：

| 設定 | 預設 | 說明 |
|---|---|---|
| `icon` | `ALWAYS` | 何時讓視窗和工作列改用 ABMPT Advanced Dummy 的圖示（或你的自訂圖示）取代草方塊：`ALWAYS` 一律、`MCP_RUNNING` MCP 伺服器執行中或 MCP 模式中、`MCP_MODE` 只在 MCP 模式、`OFF` 不換 |
| `title` | `ALWAYS` | 何時在視窗標題後面加上 `· ABMPT Advanced Dummy`，MCP 伺服器執行中再加 `[MCP 執行中]`、MCP 模式中加 `[MCP 模式]`；選項同 `icon` |

舊版的 `brand=true`／`false` 兩項都讀成 `ALWAYS`／`OFF`。

**自訂圖示**：把 PNG 拖曳到設定畫面就會匯入，或直接放進 `config/abmpt-advanceddummy/` 命名為 `custom-icon.png`（「自訂圖示」那一列會開啟這個資料夾）。必須是正方形、16 到 1024 像素（最多 4 MB）；檔案無效時忽略並使用內建圖示。「內建圖示」那一列按「恢復」會刪除自訂圖示。

### 減少對外連線

`config/abmpt-advanceddummy/privacy.properties` 的 `blockMojangServices`（預設 `true`，改了要重新啟動）。和 MCP 無關，獨立運作。開啟時不連到 Mojang 的：

- 遙測、檢舉、Realms、好友與線上狀態（標題畫面的 Realms 與好友按鈕灰掉）
- 帳號屬性（改由本機決定：可以進伺服器、可以聊天）、玩家封鎖名單、伺服器封鎖名單

仍會連線的只有：服務位址查詢（discovery）、驗證簽章用的公鑰、自己的帳號資料（皮膚），以及連正版伺服器時的登入驗證與皮膚下載。

工具清單見 [docs/MCP-TOOLS.zh-TW.md](docs/MCP-TOOLS.zh-TW.md)。

## 授權

本專案以 GNU AGPL v3.0 或更新版本（`AGPL-3.0-or-later`）授權。

Minecraft 是 Mojang Studios / Microsoft 的商標。本專案不是官方的 Minecraft 產品，與 Mojang 及 Microsoft 沒有任何關聯；不包含也不散布任何 Minecraft 的程式碼或資源。
