// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class McpProtocolTest {
    private McpProtocol protocol() {
        McpProtocol p = new McpProtocol("test", "1.0", "hello", s -> {});
        p.register(new Tool("echo", "Echo", Schema.object().string("text", "t", true).build(),
                a -> ToolResult.text(new Args(a).string("text"))));
        p.register(new Tool("boom", "Fails", Schema.object().build(), a -> {
            throw new IllegalStateException("x");
        }));
        return p;
    }

    private static JsonObject req(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    @Test
    void initializeNegotiatesVersion() {
        JsonObject r = protocol().handle(req("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}"));
        assertEquals("2025-06-18", r.getAsJsonObject("result").get("protocolVersion").getAsString());
        assertEquals("hello", r.getAsJsonObject("result").get("instructions").getAsString());
        JsonObject r2 = protocol().handle(req("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"1999-01-01\"}}"));
        assertEquals(McpProtocol.SUPPORTED_VERSIONS.getFirst(), r2.getAsJsonObject("result").get("protocolVersion").getAsString());
    }

    @Test
    void notificationsReturnNull() {
        assertNull(protocol().handle(req("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}")));
    }

    @Test
    void toolsListAndCall() {
        McpProtocol p = protocol();
        JsonObject list = p.handle(req("{\"jsonrpc\":\"2.0\",\"id\":\"a\",\"method\":\"tools/list\"}"));
        assertEquals(2, list.getAsJsonObject("result").getAsJsonArray("tools").size());
        assertEquals("a", list.get("id").getAsString());

        JsonObject ok = p.handle(req("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{\"text\":\"hi\"}}}"));
        JsonObject res = ok.getAsJsonObject("result");
        assertFalse(res.has("isError"));
        assertEquals("hi", res.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());

        JsonObject missing = p.handle(req("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{}}}"));
        assertTrue(missing.getAsJsonObject("result").get("isError").getAsBoolean());
        assertTrue(missing.getAsJsonObject("result").getAsJsonArray("content").get(0).getAsJsonObject()
                .get("text").getAsString().startsWith("Error:"));

        JsonObject boom = p.handle(req("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"boom\"}}"));
        assertTrue(boom.getAsJsonObject("result").get("isError").getAsBoolean());

        JsonObject unknown = p.handle(req("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"nope\"}}"));
        assertEquals(-32602, unknown.getAsJsonObject("error").get("code").getAsInt());
    }

    @Test
    void unknownMethod() {
        JsonObject r = protocol().handle(req("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"resources/list\"}"));
        assertEquals(-32601, r.getAsJsonObject("error").get("code").getAsInt());
    }
}
