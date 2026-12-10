# MCP 傳輸與安全

2026-12-10 ｜ 基於 commit：57fbbf5

- 不用官方 MCP Java SDK（使用者同意）。實測 `io.modelcontextprotocol.sdk:mcp:2.2.0` 的相依：SDK 1.2 MB、Jackson 3 約 2.7 MB、Reactor 約 1.9 MB（還是 `reactor-core 3.9.0-RC1`）、JSON Schema 驗證器約 0.9 MB，加上 Streamable HTTP 需要的 Jetty 12 與 Servlet 約 3.5 MB，合計約 9.6 MB，而且可能和其他模組的 Jackson／Reactor 衝突。自寫版只用 Minecraft 附帶的 Gson 與 Netty；MCP 部分只有幾十 KB（目前整個模組 jar 約 430 KB，其中約 230 KB 是內嵌的 No Chat Reports）。
- HTTP 用 Netty（Minecraft 附帶 `netty-codec-http` 4.2.x），不用 `com.sun.net.httpserver`：Mojang 啟動器內建的 Java runtime 不保證有 `jdk.httpserver` 模組。
- 協定：只做 tools（initialize、ping、tools/list、tools/call）；支援 2025-11-25、2025-06-18、2025-03-26，用戶端要求不支援的版本時回最新的。無 session Streamable HTTP：POST 一則訊息、直接回 JSON；通知回 202；GET 回 405。
- 安全：只綁 127.0.0.1（使用者決定，區網之後再談）；Bearer token 第一次啟動時以 SecureRandom 產生，格式 `abmpt-advanced_` + 32 bytes hex（2026-12-10 使用者指定前綴，方便辨認與秘密掃描；舊的純 hex token 不自動更換、仍有效），存在 `config/abmpt-advanceddummy/token`；比對用 SHA-256 + `MessageDigest.isEqual`；`Host` 必須是本機加本服務埠號、`Origin` 有的話必須是本機（防 DNS rebinding）；body 上限 1 MB；token 不寫 log（log 只寫 token 檔案路徑）。
- 遊戲內設定畫面（使用者要求，2026-12-10）：放在原版「選項」畫面的按鈕（不依賴 Mod Menu）；MCP 開關與埠號按「套用」當場重新啟動服務（`McpService`；`McpHttpServer.stop` 等到 socket 與事件迴圈都關閉，否則同一個埠馬上重新綁定會失敗，有單元測試）；「複製 MCP 設定」把含 token 的 `.mcp.json` 片段放進剪貼簿（使用者選擇可以複製，token 不顯示在畫面上）；封鎖 Mojang 服務改了要重開。MCP 工具不能操作這個畫面（安全）。
- 工具在虛擬執行緒執行，遊戲狀態一律透過 `ClientThread.call` 排到 client 主執行緒（逾時 10 秒）。

## MCP 用戶端設定複製（2026-12-10，509dbf5）
- 使用者提供 Codex 的 TOML 格式，要求複製更容易，Gemini CLI 也做。設定畫面有三列：Claude Code（`.mcp.json` 的 JSON）、Codex（`[mcp_servers.abmpt-advanced-dummy]`、`http_headers`、`startup_timeout_sec = 30`、`tool_timeout_sec = 120`）、Gemini CLI（`httpUrl`、`headers`、`timeout` 120000）。格式在 `ui/McpClientConfig`，有單元測試。
- 複製的內容含 token，只放剪貼簿，不寫 log。

## 綁定位址與來源白名單（2026-12-10，基於 eeb3e47）
- 使用者問能不能自訂 MCP 綁定的 IP（例如 192.168.1.1）。原本的決定是「只綁 127.0.0.1，區網之後再談」，這次使用者決定：
  - 綁定位址**自由輸入**（`config.properties` 的 `bindAddress`，設定畫面輸入框）。只接受 IP 字面值，不查 DNS。
  - **允許 0.0.0.0**，但設定畫面紅字警告、log 也寫警告。
  - **來源 IP 白名單**（`allowedClients`，IP 或 CIDR，逗號分隔，預設空）。這台電腦一律允許：loopback、綁定位址、自己網卡上的位址。
  - **維持 HTTP**，顯示「token 以明文傳送」警告（自簽 HTTPS 各家 AI 用戶端都要另外設定，不做）。
- 做法：`HttpGuard.clientOk` 在 Netty `channelActive` 檢查來源，不符合就關閉連線（不讀任何資料），同一個位址只記一次 log。綁定非本機位址時 `Host`／`Origin` 也接受 IP 字面值（主機名稱一律拒絕，仍可防 DNS rebinding）。綁定本機時檢查和以前相同。
- 複製 MCP 設定的網址改用綁定位址；綁定 0.0.0.0 時用 127.0.0.1。
- 設定畫面一樣只給使用者操作，AI 不能改綁定位址或白名單。
- 實測（開發用客戶端，3411）：綁區網位址時沒有 token 回 401、有 token 正常、`Host: evil.example` 回 403、127.0.0.1 沒在監聽；綁 192.0.2.1（不在本機）啟動失敗並回報原因；綁 0.0.0.0 時 127.0.0.1 與區網位址都能連，log 有警告。單元測試涵蓋白名單、CIDR、Host 檢查與設定解析。
- 未驗證：真正從另一台電腦連線被拒（本機的 WSL 連線經由本機虛擬網卡轉送，來源算這台電腦）；設定畫面新輸入框與紅字的外觀。

## Google Antigravity（2026-12-10，基於 effe049）
- 使用者回報 Gemini CLI 格式在 Antigravity 不能用（另一個工作階段已手動修好並驗證 42 個工具可用）。官方文件（antigravity.google/docs/mcp）：workspace 設定 `<workspace>/.agents/mcp_config.json`、全域 `~/.gemini/config/mcp_config.json`；遠端用 `serverUrl`（`httpUrl`、`sseUrl` 不支援）、`headers`、`timeoutSeconds`（秒）、`disabled`；只支援 Streamable HTTP。
- 使用者決定：只新增「Antigravity」複製列（完整 mcp_config.json，timeoutSeconds 120、disabled false），不做匯出到 workspace、不做合併寫檔、不做連線測試；不帶 `tools.<name>.eager`；權限只寫手動指引（allow 規則 `mcp(abmpt-advanced-dummy/*)`，官方沒有 workspace 層級權限檔，不寫任何全域設定）。Gemini CLI 列保留原格式。
- README 寫明三種放法：新 workspace 存成 `.agents/mcp_config.json`、既有檔案合併項目、全域檔合併（不建議）。
- 四個複製列改成兩欄，避免第四列碰到右下角的「套用」。
