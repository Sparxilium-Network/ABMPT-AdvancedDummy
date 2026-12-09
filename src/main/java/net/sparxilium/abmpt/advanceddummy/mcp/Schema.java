// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** 產生工具參數用的 JSON Schema（object）。 */
public final class Schema {
    private final JsonObject properties = new JsonObject();
    private final JsonArray required = new JsonArray();

    public static Schema object() {
        return new Schema();
    }

    public Schema string(String name, String description, boolean req) {
        return prop(name, "string", description, req);
    }

    public Schema integer(String name, String description, boolean req) {
        return prop(name, "integer", description, req);
    }

    public Schema number(String name, String description, boolean req) {
        return prop(name, "number", description, req);
    }

    public Schema bool(String name, String description, boolean req) {
        return prop(name, "boolean", description, req);
    }

    public Schema enumeration(String name, String description, boolean req, String... values) {
        JsonObject p = new JsonObject();
        p.addProperty("type", "string");
        p.addProperty("description", description);
        JsonArray e = new JsonArray();
        for (String v : values) e.add(v);
        p.add("enum", e);
        properties.add(name, p);
        if (req) required.add(name);
        return this;
    }

    public Schema stringArray(String name, String description, boolean req, String... allowed) {
        JsonObject p = new JsonObject();
        p.addProperty("type", "array");
        p.addProperty("description", description);
        JsonObject items = new JsonObject();
        items.addProperty("type", "string");
        if (allowed.length > 0) {
            JsonArray e = new JsonArray();
            for (String v : allowed) e.add(v);
            items.add("enum", e);
        }
        p.add("items", items);
        properties.add(name, p);
        if (req) required.add(name);
        return this;
    }

    public Schema integerArray(String name, String description, boolean req) {
        JsonObject p = new JsonObject();
        p.addProperty("type", "array");
        p.addProperty("description", description);
        JsonObject items = new JsonObject();
        items.addProperty("type", "integer");
        p.add("items", items);
        properties.add(name, p);
        if (req) required.add(name);
        return this;
    }

    private Schema prop(String name, String type, String description, boolean req) {
        JsonObject p = new JsonObject();
        p.addProperty("type", type);
        p.addProperty("description", description);
        properties.add(name, p);
        if (req) required.add(name);
        return this;
    }

    public JsonObject build() {
        JsonObject s = new JsonObject();
        s.addProperty("type", "object");
        s.add("properties", properties);
        if (!required.isEmpty()) s.add("required", required);
        return s;
    }
}
