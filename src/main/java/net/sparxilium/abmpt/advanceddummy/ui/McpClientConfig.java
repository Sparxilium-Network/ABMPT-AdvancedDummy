// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.ui;

/** 設定畫面「複製 MCP 設定」的各家 AI 用戶端格式（只用 127.0.0.1）。 */
public enum McpClientConfig {
    /** Claude Code：貼進 .mcp.json 的 mcpServers。 */
    CLAUDE("claude") {
        @Override
        public String format(int port, String token) {
            return """
                    "abmpt-advanced-dummy": {
                      "type": "http",
                      "url": "http://127.0.0.1:%d/mcp",
                      "headers": { "Authorization": "Bearer %s" }
                    },""".formatted(port, token);
        }
    },
    /** Codex：貼進 ~/.codex/config.toml。 */
    CODEX("codex") {
        @Override
        public String format(int port, String token) {
            return """
                    [mcp_servers.abmpt-advanced-dummy]
                    url = "http://127.0.0.1:%d/mcp"
                    http_headers = { "Authorization" = "Bearer %s" }
                    enabled = true
                    startup_timeout_sec = 30
                    tool_timeout_sec = 120
                    """.formatted(port, token);
        }
    },
    /** Gemini CLI：貼進 settings.json 的 mcpServers（timeout 單位是毫秒）。 */
    GEMINI("gemini") {
        @Override
        public String format(int port, String token) {
            return """
                    "abmpt-advanced-dummy": {
                      "httpUrl": "http://127.0.0.1:%d/mcp",
                      "headers": { "Authorization": "Bearer %s" },
                      "timeout": 120000
                    },""".formatted(port, token);
        }
    };

    /** 翻譯鍵的後綴。 */
    public final String key;

    McpClientConfig(String key) {
        this.key = key;
    }

    public abstract String format(int port, String token);
}
