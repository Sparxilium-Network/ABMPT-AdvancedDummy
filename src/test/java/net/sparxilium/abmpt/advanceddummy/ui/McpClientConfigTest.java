// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpClientConfigTest {
    private static final String TOKEN = "abmpt-advanced_test";

    /** JSON 片段（結尾有逗號）包進大括號後要能解析。 */
    private static JsonObject entry(McpClientConfig c) {
        String s = c.format("http://127.0.0.1:3410/mcp", TOKEN).strip();
        s = s.substring(0, s.length() - 1); // 去掉結尾逗號
        return JsonParser.parseString("{" + s + "}").getAsJsonObject().getAsJsonObject("abmpt-advanced-dummy");
    }

    @Test
    void claudeIsHttpEntry() {
        JsonObject e = entry(McpClientConfig.CLAUDE);
        assertEquals("http", e.get("type").getAsString());
        assertEquals("http://127.0.0.1:3410/mcp", e.get("url").getAsString());
        assertEquals("Bearer " + TOKEN, e.getAsJsonObject("headers").get("Authorization").getAsString());
    }

    @Test
    void geminiUsesHttpUrlAndMillisecondTimeout() {
        JsonObject e = entry(McpClientConfig.GEMINI);
        assertEquals("http://127.0.0.1:3410/mcp", e.get("httpUrl").getAsString());
        assertEquals("Bearer " + TOKEN, e.getAsJsonObject("headers").get("Authorization").getAsString());
        assertEquals(120000, e.get("timeout").getAsInt());
    }

    @Test
    void antigravityIsCompleteMcpConfigJson() {
        String s = McpClientConfig.ANTIGRAVITY.format("http://127.0.0.1:3410/mcp", TOKEN);
        JsonObject root = JsonParser.parseString(s).getAsJsonObject();
        assertEquals(1, root.size());
        JsonObject e = root.getAsJsonObject("mcpServers").getAsJsonObject("abmpt-advanced-dummy");
        assertEquals("http://127.0.0.1:3410/mcp", e.get("serverUrl").getAsString());
        assertEquals("Bearer " + TOKEN, e.getAsJsonObject("headers").get("Authorization").getAsString());
        assertEquals(120, e.get("timeoutSeconds").getAsInt());
        assertEquals(false, e.get("disabled").getAsBoolean());
        // Antigravity 不支援 Gemini CLI 的 httpUrl／毫秒 timeout
        assertTrue(!e.has("httpUrl") && !e.has("url") && !e.has("timeout"));
    }

    @Test
    void codexMatchesConfigToml() {
        String s = McpClientConfig.CODEX.format("http://127.0.0.1:3411/mcp", TOKEN);
        assertTrue(s.startsWith("[mcp_servers.abmpt-advanced-dummy]\n"));
        assertTrue(s.contains("url = \"http://127.0.0.1:3411/mcp\"\n"));
        assertTrue(s.contains("http_headers = { \"Authorization\" = \"Bearer " + TOKEN + "\" }\n"));
        assertTrue(s.contains("enabled = true\n"));
        assertTrue(s.contains("startup_timeout_sec = 30\n"));
        assertTrue(s.contains("tool_timeout_sec = 120\n"));
    }
}
