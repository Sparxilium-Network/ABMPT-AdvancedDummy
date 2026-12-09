# MCP 傳輸與安全

2026-12-10 ｜ 基於 commit：57fbbf5

- 不用官方 MCP Java SDK（使用者同意）。實測 `io.modelcontextprotocol.sdk:mcp:2.2.0` 的相依：SDK 1.2 MB、Jackson 3 約 2.7 MB、Reactor 約 1.9 MB（還是 `reactor-core 3.9.0-RC1`）、JSON Schema 驗證器約 0.9 MB，加上 Streamable HTTP 需要的 Jetty 12 與 Servlet 約 3.5 MB，合計約 9.6 MB，而且可能和其他模組的 Jackson／Reactor 衝突。自寫版只用 Minecraft 附帶的 Gson 與 Netty；MCP 部分只有幾十 KB（目前整個模組 jar 約 430 KB，其中約 230 KB 是內嵌的 No Chat Reports）。
- HTTP 用 Netty（Minecraft 附帶 `netty-codec-http` 4.2.x），不用 `com.sun.net.httpserver`：Mojang 啟動器內建的 Java runtime 不保證有 `jdk.httpserver` 模組。
- 協定：只做 tools（initialize、ping、tools/list、tools/call）；支援 2025-11-25、2025-06-18、2025-03-26，用戶端要求不支援的版本時回最新的。無 session Streamable HTTP：POST 一則訊息、直接回 JSON；通知回 202；GET 回 405。
- 安全：只綁 127.0.0.1（使用者決定，區網之後再談）；Bearer token 第一次啟動時以 SecureRandom 產生 32 bytes hex，存在 `config/abmpt-advanceddummy/token`；比對用 SHA-256 + `MessageDigest.isEqual`；`Host` 必須是本機加本服務埠號、`Origin` 有的話必須是本機（防 DNS rebinding）；body 上限 1 MB；token 不寫 log（log 只寫 token 檔案路徑）。
- 工具在虛擬執行緒執行，遊戲狀態一律透過 `ClientThread.call` 排到 client 主執行緒（逾時 10 秒）。
