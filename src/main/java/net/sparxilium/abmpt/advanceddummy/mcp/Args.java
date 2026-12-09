// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** 讀取工具參數的輔助函式；型別不符時丟出 {@link ToolException}。 */
public final class Args {
    private final JsonObject o;

    public Args(JsonObject o) {
        this.o = o;
    }

    public boolean has(String k) {
        return o.has(k) && !o.get(k).isJsonNull();
    }

    public String string(String k) throws ToolException {
        String v = optString(k, null);
        if (v == null) throw new ToolException("Missing required argument: " + k);
        return v;
    }

    public String optString(String k, String def) throws ToolException {
        if (!has(k)) return def;
        JsonElement e = o.get(k);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw new ToolException(k + " must be a string");
        return e.getAsString();
    }

    public long optLong(String k, long def, long min, long max) throws ToolException {
        if (!has(k)) return def;
        JsonElement e = o.get(k);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new ToolException(k + " must be a number");
        double d = e.getAsDouble();
        if (d != Math.rint(d)) throw new ToolException(k + " must be an integer");
        long v = (long) d;
        if (v < min || v > max) throw new ToolException(k + " must be between " + min + " and " + max);
        return v;
    }

    public int integer(String k, int min, int max) throws ToolException {
        if (!has(k)) throw new ToolException("Missing required argument: " + k);
        return (int) optLong(k, 0, min, max);
    }

    public double optDouble(String k, double def, double min, double max) throws ToolException {
        if (!has(k)) return def;
        JsonElement e = o.get(k);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new ToolException(k + " must be a number");
        double v = e.getAsDouble();
        if (v < min || v > max) throw new ToolException(k + " must be between " + min + " and " + max);
        return v;
    }

    public boolean optBool(String k, boolean def) throws ToolException {
        if (!has(k)) return def;
        JsonElement e = o.get(k);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) throw new ToolException(k + " must be a boolean");
        return e.getAsBoolean();
    }

    public List<String> optStringList(String k) throws ToolException {
        if (!has(k)) return null;
        JsonElement e = o.get(k);
        if (!e.isJsonArray()) throw new ToolException(k + " must be an array of strings");
        List<String> r = new ArrayList<>();
        for (JsonElement x : e.getAsJsonArray()) {
            if (!x.isJsonPrimitive() || !x.getAsJsonPrimitive().isString()) throw new ToolException(k + " must be an array of strings");
            r.add(x.getAsString());
        }
        return r;
    }

    public List<Integer> optIntList(String k, int min, int max) throws ToolException {
        if (!has(k)) return null;
        JsonElement e = o.get(k);
        if (!e.isJsonArray()) throw new ToolException(k + " must be an array of integers");
        List<Integer> r = new ArrayList<>();
        for (JsonElement x : e.getAsJsonArray()) {
            if (!x.isJsonPrimitive() || !x.getAsJsonPrimitive().isNumber()) throw new ToolException(k + " must be an array of integers");
            double d = x.getAsDouble();
            if (d != Math.rint(d) || d < min || d > max) throw new ToolException(k + " values must be integers " + min + "-" + max);
            r.add((int) d);
        }
        return r;
    }
}
