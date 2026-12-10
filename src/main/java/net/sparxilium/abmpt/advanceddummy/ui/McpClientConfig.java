// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.ui;

/** 設定畫面「複製 MCP 設定」的各家 AI 用戶端格式（網址依綁定位址）。 */
public enum McpClientConfig {
    /** Claude Code：貼進 .mcp.json 的 mcpServers。 */
    CLAUDE("claude") {
        @Override
        public String format(String url, String token) {
            return """
                    "abmpt-advanced-dummy": {
                      "type": "http",
                      "url": "%s",
                      "headers": { "Authorization": "Bearer %s" }
                    },""".formatted(url, token);
        }
    },
    /** Codex：貼進 ~/.codex/config.toml。 */
    CODEX("codex") {
        @Override
        public String format(String url, String token) {
            return """
                    [mcp_servers.abmpt-advanced-dummy]
                    url = "%s"
                    http_headers = { "Authorization" = "Bearer %s" }
                    enabled = true
                    startup_timeout_sec = 30
                    tool_timeout_sec = 120
                    """.formatted(url, token);
        }
    },
    /** Gemini CLI：貼進 settings.json 的 mcpServers（timeout 單位是毫秒）。 */
    GEMINI("gemini") {
        @Override
        public String format(String url, String token) {
            return """
                    "abmpt-advanced-dummy": {
                      "httpUrl": "%s",
                      "headers": { "Authorization": "Bearer %s" },
                      "timeout": 120000
                    },""".formatted(url, token);
        }
    };

    /** 翻譯鍵的後綴。 */
    public final String key;

    McpClientConfig(String key) {
        this.key = key;
    }

    public abstract String format(String url, String token);
}
