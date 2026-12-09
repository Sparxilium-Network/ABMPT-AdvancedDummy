// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Movement;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 走路、跳、蹲、跑：按鍵移動，伺服器看到的是正常的移動（觸發壓力板、區域插件、反作弊）。 */
public final class MoveTools {
    private final MessageLog log;

    public MoveTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("move-to",
                "Walk in a straight line to x/z by pressing the movement keys like a player (not a teleport: pressure plates, "
                        + "region plugins and anti-cheat see normal movement). Turns toward the target, jumps over one-block steps, "
                        + "and stops when it arrives, is stuck for 2 seconds, a screen opens or the time runs out. There is no "
                        + "path-finding: go around obstacles with several calls. Returns the result, final position and messages.",
                formatParam(withBot(Schema.object()
                        .number("x", "Target x.", true)
                        .number("z", "Target z.", true)
                        .bool("sprint", "Sprint. Default false.", false)
                        .number("tolerance", "Stop this close (blocks). Default 0.5.", false)
                        .integer("timeoutMs", "Default 20000, max 120000.", false))).build(),
                a -> moveTo(new Args(a))));
        p.register(new Tool("press-keys",
                "Hold movement keys for a time like a player: forward, back, left, right (strafe), jump, sneak, sprint (with "
                        + "forward). For example jump once: keys [jump], durationMs 100; sneak for a second: [sneak], 1000. Turn first "
                        + "with look. Returns the position change and messages.",
                formatParam(withBot(Schema.object()
                        .stringArray("keys", "Keys to hold together.", true, "forward", "back", "left", "right", "jump", "sneak", "sprint")
                        .integer("durationMs", "Default 500, max 30000.", false))).build(),
                a -> pressKeys(new Args(a))));
    }

    private ToolResult moveTo(Args a) throws Exception {
        double x = a.optDouble("x", 0, -3.0e7, 3.0e7);
        double z = a.optDouble("z", 0, -3.0e7, 3.0e7);
        if (!a.has("x") || !a.has("z")) throw new ToolException("x and z are required.");
        boolean sprint = a.optBool("sprint", false);
        double tolerance = a.optDouble("tolerance", 0.5, 0.1, 10);
        long timeout = a.optLong("timeoutMs", 20_000, 100, 120_000);
        return run(a, () -> Movement.INSTANCE.moveTo(x, z, tolerance, sprint, timeout / 50), timeout + 2000);
    }

    private ToolResult pressKeys(Args a) throws Exception {
        List<String> names = a.optStringList("keys");
        if (names == null || names.isEmpty()) throw new ToolException("keys is required.");
        Set<Movement.Key> keys = EnumSet.noneOf(Movement.Key.class);
        for (String n : names) {
            try {
                keys.add(Movement.Key.valueOf(n.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new ToolException("Unknown key " + n);
            }
        }
        long duration = a.optLong("durationMs", 500, 50, 30_000);
        return run(a, () -> Movement.INSTANCE.hold(keys, Math.max(1, duration / 50)), duration + 2000);
    }

    private interface Start {
        CompletableFuture<String> start() throws Exception;
    }

    private ToolResult run(Args a, Start start, long maxWaitMs) throws Exception {
        boolean tagged = tagged(a);
        Object[] begin = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (mc.gui.screen() != null) throw new ToolException("Close the open screen first (close-window); keys do not move the player behind a screen.");
            var p = mc.player;
            return new Object[] {log.lastId(), new double[] {p.getX(), p.getY(), p.getZ()}, start.start()};
        });
        long cursor = (Long) begin[0];
        double[] from = (double[]) begin[1];
        @SuppressWarnings("unchecked")
        CompletableFuture<String> done = (CompletableFuture<String>) begin[2];
        String result;
        try {
            result = done.get(maxWaitMs, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            result = "timeout";
        } finally {
            onClient(() -> {
                Movement.INSTANCE.stop("stopped");
                return null;
            });
        }
        sleep(150);
        String pos = onClient(() -> {
            var p = Minecraft.getInstance().player;
            if (p == null) return "Disconnected.";
            double dx = p.getX() - from[0], dy = p.getY() - from[1], dz = p.getZ() - from[2];
            return String.format(Locale.ROOT, "position: %.2f %.2f %.2f (moved %.2f %.2f %.2f, %.2f blocks), onGround: %s, yaw: %.1f",
                    p.getX(), p.getY(), p.getZ(), dx, dy, dz, Math.sqrt(dx * dx + dy * dy + dz * dz), p.onGround(), p.getYRot());
        });
        return ToolResult.text("Result: " + result + "\n" + pos + "\n" + messages(log, cursor, tagged));
    }
}
