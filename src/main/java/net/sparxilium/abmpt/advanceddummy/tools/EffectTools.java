// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.sparxilium.abmpt.advanceddummy.game.EffectLog;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 伺服器播放的音效與粒子（TestDummy 沒有的功能）。 */
public final class EffectTools {
    public void register(McpProtocol p) {
        p.register(new Tool("read-effects",
                "Sounds and particles the server sent (not the client's own footsteps or ambience), oldest first, to check that a "
                        + "plugin played them. Each entry: id, time, sound/particle id, details (sound category, volume, pitch / "
                        + "particle count, spread, speed), position, distance and the entity a sound follows. Pass sinceId = lastId "
                        + "from an earlier call (or 0) to see only new ones; with timeoutMs waits until a matching one arrives.",
                withBot(Schema.object()
                        .integer("sinceId", "Only entries after this id. Default: the last 50 entries.", false)
                        .stringArray("types", "Default both.", false, "sound", "particle")
                        .string("match", "Java regular expression on the id, e.g. \"entity\\\\.player\\\\.levelup|heart\".", false)
                        .number("maxDistance", "Only entries within this many blocks of the player.", false)
                        .integer("limit", "Default 50, max 500.", false)
                        .integer("timeoutMs", "Wait up to this long for a matching entry (max 60000). Default 0.", false)).build(),
                a -> read(new Args(a))));
    }

    private ToolResult read(Args a) throws Exception {
        List<String> types = a.optStringList("types");
        String match = a.optString("match", null);
        Pattern pattern;
        try {
            pattern = match == null ? null : Pattern.compile(match);
        } catch (PatternSyntaxException e) {
            throw new ToolException("Invalid regular expression: " + e.getDescription());
        }
        double maxDistance = a.optDouble("maxDistance", Double.MAX_VALUE, 0, Double.MAX_VALUE);
        int limit = (int) a.optLong("limit", 50, 1, 500);
        long timeout = a.optLong("timeoutMs", 0, 0, 60_000);
        EffectLog effects = EffectLog.INSTANCE;
        long last = effects.lastId();
        long sinceId = a.has("sinceId") ? a.optLong("sinceId", 0, 0, Long.MAX_VALUE) : Math.max(0, last - 50);
        double[] eye = onClient(() -> {
            var pl = Minecraft.getInstance().player;
            return pl == null ? null : new double[] {pl.getX(), pl.getEyeY(), pl.getZ()};
        });
        Predicate<EffectLog.Entry> filter = e -> (types == null || types.contains(e.type()))
                && (pattern == null || pattern.matcher(e.name()).find())
                && (maxDistance == Double.MAX_VALUE || (eye != null && !Double.isNaN(e.x()) && dist(eye, e) <= maxDistance));
        List<EffectLog.Entry> found = timeout > 0 ? effects.await(sinceId, filter, timeout) : effects.since(sinceId, filter);
        StringBuilder sb = new StringBuilder("lastId=").append(effects.lastId());
        if (found.size() > limit) {
            sb.append(" (").append(found.size() - limit).append(" older entries skipped)");
            found = found.subList(found.size() - limit, found.size());
        }
        sb.append('\n');
        if (found.isEmpty()) sb.append(timeout > 0 ? "(none within " + timeout + " ms)\n" : "(none)\n");
        for (EffectLog.Entry e : found) {
            sb.append('#').append(e.id()).append(' ').append(TIME.format(e.time())).append(" [").append(e.type()).append("] ")
              .append(e.name()).append(" (").append(e.detail()).append(')');
            if (!Double.isNaN(e.x())) {
                sb.append(String.format(Locale.ROOT, " at %.1f %.1f %.1f", e.x(), e.y(), e.z()));
                if (eye != null) sb.append(String.format(Locale.ROOT, ", %.1f blocks away", dist(eye, e)));
            }
            if (e.entityId() >= 0) sb.append(", from entity ").append(e.entityId()).append(entityType(e.entityId()));
            sb.append('\n');
        }
        return ToolResult.text(sb.toString());
    }

    private static double dist(double[] eye, EffectLog.Entry e) {
        double dx = e.x() - eye[0], dy = e.y() - eye[1], dz = e.z() - eye[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static String entityType(int id) throws Exception {
        return onClient(() -> {
            var level = Minecraft.getInstance().level;
            Entity e = level == null ? null : level.getEntity(id);
            return e == null ? "" : " (" + EntityTools.type(e) + ")";
        });
    }
}
