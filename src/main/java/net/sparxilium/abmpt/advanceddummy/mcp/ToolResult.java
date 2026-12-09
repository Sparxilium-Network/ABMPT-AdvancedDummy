// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** tools/call 的結果：文字與圖片內容，以及是否為錯誤。 */
public final class ToolResult {
    private final List<JsonObject> content = new ArrayList<>();
    private boolean isError;

    public static ToolResult text(String text) {
        return new ToolResult().addText(text);
    }

    /** 和 TestDummy 一致：錯誤以 {@code Error:} 開頭。 */
    public static ToolResult error(String message) {
        ToolResult r = new ToolResult().addText(message.startsWith("Error:") ? message : "Error: " + message);
        r.isError = true;
        return r;
    }

    public ToolResult addText(String text) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "text");
        o.addProperty("text", text);
        content.add(o);
        return this;
    }

    public ToolResult addImage(String base64, String mimeType) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "image");
        o.addProperty("data", base64);
        o.addProperty("mimeType", mimeType);
        content.add(o);
        return this;
    }

    public ToolResult markError() {
        isError = true;
        return this;
    }

    public boolean isError() {
        return isError;
    }

    public JsonObject toJson() {
        JsonObject r = new JsonObject();
        JsonArray arr = new JsonArray();
        content.forEach(arr::add);
        r.add("content", arr);
        if (isError) r.addProperty("isError", true);
        return r;
    }
}
