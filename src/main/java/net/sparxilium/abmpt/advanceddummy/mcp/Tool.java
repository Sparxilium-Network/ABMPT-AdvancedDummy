// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import com.google.gson.JsonObject;

/** 一個 MCP 工具：名稱、說明、參數 JSON Schema 與處理函式。 */
public record Tool(String name, String description, JsonObject inputSchema, Handler handler) {
    @FunctionalInterface
    public interface Handler {
        ToolResult call(JsonObject args) throws Exception;
    }
}
