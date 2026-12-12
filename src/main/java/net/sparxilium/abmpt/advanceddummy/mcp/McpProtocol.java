// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 精簡的 MCP（JSON-RPC 2.0）處理：initialize、ping、tools/list、tools/call。
 * 不依賴 Minecraft，可以單獨做單元測試。傳輸層見 {@link McpHttpServer}。
 */
public final class McpProtocol {
    /** 支援的協定版本，新的在前；用戶端要求的版本不在清單中時回覆第一個。 */
    public static final List<String> SUPPORTED_VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26");

    private final String serverName;
    private final String serverVersion;
    private final String instructions;
    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final Consumer<String> errorLog;
    private volatile BiConsumer<String, JsonObject> callListener;
    private volatile java.util.function.BiFunction<String, JsonObject, String> callGate;

    public McpProtocol(String serverName, String serverVersion, String instructions, Consumer<String> errorLog) {
        this.serverName = serverName;
        this.serverVersion = serverVersion;
        this.instructions = instructions;
        this.errorLog = errorLog;
    }

    /** 每次工具呼叫（執行前）通知，給動作紀錄與輸入鎖定使用。 */
    public void setCallListener(BiConsumer<String, JsonObject> listener) {
        this.callListener = listener;
    }

    /** 呼叫工具前的檢查：回傳 null 表示放行，否則回傳拒絕的原因（工具不會執行，也不會通知 listener）。 */
    public void setCallGate(java.util.function.BiFunction<String, JsonObject, String> gate) {
        this.callGate = gate;
    }

    public void register(Tool tool) {
        if (tools.putIfAbsent(tool.name(), tool) != null) {
            throw new IllegalArgumentException("duplicate tool " + tool.name());
        }
    }

    /**
     * 處理一則 JSON-RPC 訊息。通知（沒有 id）與回應回傳 {@code null}，HTTP 層應回 202。
     */
    public JsonObject handle(JsonElement message) {
        if (message == null || !message.isJsonObject()) {
            return error(JsonNull.INSTANCE, -32600, "Invalid Request");
        }
        JsonObject req = message.getAsJsonObject();
        JsonElement id = req.get("id");
        boolean notification = id == null;
        if (!req.has("method")) {
            return null; // 用戶端送來的回應，本伺服器不發出請求，直接忽略
        }
        String method = req.get("method").getAsString();
        JsonObject params = req.has("params") && req.get("params").isJsonObject()
                ? req.getAsJsonObject("params") : new JsonObject();
        if (notification) {
            return null;
        }
        try {
            return switch (method) {
                case "initialize" -> result(id, initialize(params));
                case "ping" -> result(id, new JsonObject());
                case "tools/list" -> result(id, listTools());
                case "tools/call" -> callTool(id, params);
                default -> error(id, -32601, "Method not found: " + method);
            };
        } catch (RuntimeException e) {
            errorLog.accept("MCP " + method + " failed: " + e);
            return error(id, -32603, "Internal error");
        }
    }

    private JsonObject initialize(JsonObject params) {
        String requested = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : null;
        String version = SUPPORTED_VERSIONS.contains(requested) ? requested : SUPPORTED_VERSIONS.getFirst();
        JsonObject r = new JsonObject();
        r.addProperty("protocolVersion", version);
        JsonObject caps = new JsonObject();
        caps.add("tools", new JsonObject());
        r.add("capabilities", caps);
        JsonObject info = new JsonObject();
        info.addProperty("name", serverName);
        info.addProperty("title", "ABMPT Advanced Dummy"); // 給用戶端顯示的名稱
        info.addProperty("version", serverVersion);
        r.add("serverInfo", info);
        if (instructions != null) r.addProperty("instructions", instructions);
        return r;
    }

    private JsonObject listTools() {
        JsonArray arr = new JsonArray();
        for (Tool t : tools.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("name", t.name());
            o.addProperty("description", t.description());
            o.add("inputSchema", t.inputSchema());
            arr.add(o);
        }
        JsonObject r = new JsonObject();
        r.add("tools", arr);
        return r;
    }

    private JsonObject callTool(JsonElement id, JsonObject params) {
        if (!params.has("name")) return error(id, -32602, "Missing tool name");
        String name = params.get("name").getAsString();
        Tool tool = tools.get(name);
        if (tool == null) return error(id, -32602, "Unknown tool: " + name);
        JsonObject args = params.has("arguments") && params.get("arguments").isJsonObject()
                ? params.getAsJsonObject("arguments") : new JsonObject();
        var gate = callGate;
        if (gate != null) {
            String refused = gate.apply(name, args);
            if (refused != null) return result(id, ToolResult.error(refused).toJson());
        }
        BiConsumer<String, JsonObject> listener = callListener;
        if (listener != null) {
            try {
                listener.accept(name, args);
            } catch (RuntimeException e) {
                errorLog.accept("Activity listener failed: " + e);
            }
        }
        ToolResult tr;
        try {
            tr = tool.handler().call(args);
        } catch (ToolException e) {
            tr = ToolResult.error(e.getMessage());
        } catch (Exception e) {
            errorLog.accept("Tool " + name + " failed: " + e);
            tr = ToolResult.error("Internal error in " + name + ": " + e.getClass().getSimpleName()
                    + (e.getMessage() != null ? ": " + e.getMessage() : ""));
        }
        return result(id, tr.toJson());
    }

    static JsonObject result(JsonElement id, JsonObject result) {
        JsonObject r = new JsonObject();
        r.addProperty("jsonrpc", "2.0");
        r.add("id", id);
        r.add("result", result);
        return r;
    }

    public static JsonObject error(JsonElement id, int code, String message) {
        JsonObject r = new JsonObject();
        r.addProperty("jsonrpc", "2.0");
        r.add("id", id == null ? JsonNull.INSTANCE : id);
        JsonObject e = new JsonObject();
        e.add("code", new JsonPrimitive(code));
        e.addProperty("message", message);
        r.add("error", e);
        return r;
    }
}
