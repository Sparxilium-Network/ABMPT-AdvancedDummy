// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Movement;
import net.sparxilium.abmpt.advanceddummy.game.PathFinder;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 走路、跳、蹲、跑、撿東西：按鍵移動，伺服器看到的是正常的移動（觸發壓力板、區域插件、反作弊）。 */
public final class MoveTools {
    private static final int MAX_NODES = 40_000;
    private static final int MAX_REPLANS = 3;
    private final MessageLog log;

    public MoveTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("move-to",
                "Walk to x/z (optionally y) by pressing the movement keys like a player (not a teleport: pressure plates, region "
                        + "plugins and anti-cheat see normal movement). Finds a path around obstacles (walks, jumps up one block, drops "
                        + "up to three; avoids lava, fire, cactus and similar) within the loaded area; with dig true it also breaks "
                        + "leaves, logs, dirt and other soft blocks in the way. Stops when it arrives, is stuck, a screen opens or the "
                        + "time runs out; re-plans up to 3 times when stuck. If no full path is found it walks to the closest reachable "
                        + "point and says so. Returns the result, final position and messages.",
                formatParam(withBot(Schema.object()
                        .number("x", "Target x.", true)
                        .number("z", "Target z.", true)
                        .integer("y", "Target feet y (optional; without it any height at x/z counts).", false)
                        .bool("sprint", "Sprint. Default false.", false)
                        .bool("dig", "Break soft blocks (leaves, logs, dirt, sand...; not containers or hard stone) that block the "
                                + "way. Default false.", false)
                        .bool("path", "Find a path around obstacles. Default true; false walks in a straight line.", false)
                        .number("tolerance", "Stop this close (blocks). Default 0.5.", false)
                        .integer("timeoutMs", "Default 30000, max 120000.", false))).build(),
                a -> moveTo(new Args(a))));
        p.register(new Tool("press-keys",
                "Hold movement keys for a time like a player: forward, back, left, right (strafe), jump, sneak, sprint (with "
                        + "forward). For example jump once: keys [jump], durationMs 100; sneak for a second: [sneak], 1000. Turn first "
                        + "with look. Returns the position change and messages.",
                formatParam(withBot(Schema.object()
                        .stringArray("keys", "Keys to hold together.", true, "forward", "back", "left", "right", "jump", "sneak", "sprint")
                        .integer("durationMs", "Default 500, max 30000.", false))).build(),
                a -> pressKeys(new Args(a))));
        p.register(new Tool("pickup-nearby",
                "Walk to dropped items nearby, nearest first, so the game picks them up (with path-finding, like move-to). Returns "
                        + "what went into the inventory and which items could not be reached.",
                formatParam(withBot(Schema.object()
                        .integer("radius", "Search radius in blocks. Default 8, max 24.", false)
                        .string("item", "Only this item id, e.g. oak_log.", false)
                        .integer("max", "At most this many dropped stacks. Default 20.", false)
                        .bool("dig", "Break soft blocks in the way, as in move-to. Default false.", false)
                        .integer("timeoutMs", "Default 60000, max 180000.", false))).build(),
                a -> pickup(new Args(a))));
    }

    // ---- move-to ----

    private ToolResult moveTo(Args a) throws Exception {
        if (!a.has("x") || !a.has("z")) throw new ToolException("x and z are required.");
        double x = a.optDouble("x", 0, -3.0e7, 3.0e7);
        double z = a.optDouble("z", 0, -3.0e7, 3.0e7);
        Integer y = a.has("y") ? a.integer("y", -2048, 2048) : null;
        boolean sprint = a.optBool("sprint", false);
        boolean dig = a.optBool("dig", false);
        boolean path = a.optBool("path", true);
        double tolerance = a.optDouble("tolerance", 0.5, 0.1, 10);
        long timeout = a.optLong("timeoutMs", 30_000, 100, 120_000);
        boolean tagged = tagged(a);
        Object[] begin = begin();
        String result = walk(x, z, y, tolerance, sprint, dig, path, System.currentTimeMillis() + timeout);
        return ToolResult.text("Result: " + result + "\n" + position((double[]) begin[1]) + "\n" + messages(log, (Long) begin[0], tagged));
    }

    /** 走到目標，回傳結果說明。不在 client 執行緒呼叫。 */
    private String walk(double gx, double gz, Integer gy, double tol, boolean sprint, boolean dig, boolean usePath, long deadline) throws Exception {
        if (!usePath) return follow(List.of(new Vec3(gx, Double.NaN, gz)), tol, sprint, deadline);
        int replans = 0;
        int dug = 0;
        while (true) {
            PathFinder.Result r = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                return PathFinder.find(mc.level, BlockPos.containing(mc.player.position().add(0, 0.2, 0)), gx, gz, gy, tol, dig, MAX_NODES);
            });
            if (r.steps().isEmpty()) {
                if (r.complete()) return finish(follow(List.of(new Vec3(gx, Double.NaN, gz)), tol, sprint, deadline), dug);
                String straight = follow(List.of(new Vec3(gx, Double.NaN, gz)), tol, sprint, deadline);
                return "no path found (searched " + r.explored() + " positions" + (dig ? "" : "; dig true may help")
                        + "); walked straight instead: " + straight;
            }
            String res = "arrived";
            List<Vec3> seg = new ArrayList<>();
            boolean failed = false;
            for (PathFinder.Step s : r.steps()) {
                if (!s.dig().isEmpty()) {
                    res = follow(seg, 0.3, false, deadline);
                    seg.clear();
                    if (!res.equals("arrived")) {
                        failed = true;
                        break;
                    }
                    for (BlockPos b : s.dig()) {
                        String err = BlockTools.digInPath(b);
                        if (err != null) return "stopped: could not dig the way: " + err + (dug > 0 ? " (dug " + dug + " block(s) before)" : "");
                        dug++;
                    }
                }
                seg.add(Vec3.atBottomCenterOf(s.feet()));
            }
            if (!failed) {
                if (r.complete() && !seg.isEmpty()) {
                    Vec3 lastPoint = seg.removeLast();
                    seg.add(new Vec3(gx, lastPoint.y, gz));
                }
                res = follow(seg, r.complete() ? tol : 0.35, sprint, deadline);
            }
            if (res.equals("arrived")) {
                return r.complete() ? finish("arrived", dug)
                        : finish("partial: reached the closest reachable point (" + (dig ? "" : "no full path without digging, or ")
                        + "outside the loaded area / search limit); call move-to again from here", dug);
            }
            if (res.equals("stuck") && replans < MAX_REPLANS && System.currentTimeMillis() < deadline) {
                replans++;
                continue;
            }
            return finish(res + (replans > 0 ? " (re-planned " + replans + " time(s))" : ""), dug);
        }
    }

    private static String finish(String result, int dug) {
        return dug > 0 ? result + "; dug " + dug + " block(s) on the way" : result;
    }

    /** 走過路線上的點，回傳 Movement 的結果。 */
    private static String follow(List<Vec3> points, double tol, boolean sprint, long deadline) throws Exception {
        if (points.isEmpty()) return "arrived";
        long left = deadline - System.currentTimeMillis();
        if (left <= 0) return "timeout";
        CompletableFuture<String> done = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (mc.gui.screen() != null) throw new ToolException("Close the open screen first (close-window); keys do not move the player behind a screen.");
            return Movement.INSTANCE.follow(points, tol, sprint, Math.max(1, left / 50));
        });
        try {
            return done.get(left + 2000, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            return "timeout";
        } finally {
            onClient(() -> {
                Movement.INSTANCE.stop("stopped");
                return null;
            });
        }
    }

    // ---- press-keys ----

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
        boolean tagged = tagged(a);
        Object[] begin = begin();
        CompletableFuture<String> done = onClient(() -> Movement.INSTANCE.hold(keys, Math.max(1, duration / 50)));
        String result;
        try {
            result = done.get(duration + 2000, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            result = "timeout";
        } finally {
            onClient(() -> {
                Movement.INSTANCE.stop("stopped");
                return null;
            });
        }
        return ToolResult.text("Result: " + result + "\n" + position((double[]) begin[1]) + "\n" + messages(log, (Long) begin[0], tagged));
    }

    // ---- pickup-nearby ----

    private record Drop(int id, String item, Vec3 pos) {}

    private ToolResult pickup(Args a) throws Exception {
        int radius = (int) a.optLong("radius", 8, 1, 24);
        String filter = a.has("item") ? normalize(a.string("item")) : null;
        int max = (int) a.optLong("max", 20, 1, 100);
        boolean dig = a.optBool("dig", false);
        long timeout = a.optLong("timeoutMs", 60_000, 1000, 180_000);
        boolean tagged = tagged(a);
        long deadline = System.currentTimeMillis() + timeout;
        Object[] begin = begin();
        Map<String, Integer> before = onClient(() -> inventoryCounts(Minecraft.getInstance()));
        Set<Integer> tried = new HashSet<>();
        List<String> failed = new ArrayList<>();
        int found = 0;
        while (tried.size() < max && System.currentTimeMillis() < deadline) {
            Drop next = onClient(() -> nearestDrop(Minecraft.getInstance(), radius, filter, tried));
            if (next == null) break;
            found++;
            tried.add(next.id());
            String res = walk(next.pos().x, next.pos().z, (int) Math.floor(next.pos().y + 0.01), 0.6, false, dig, true, deadline);
            // 掉落物剛丟出來有撿取延遲，多等一下
            boolean gone = false;
            for (int i = 0; i < 12 && !gone; i++) {
                sleep(100);
                gone = onClient(() -> {
                    Entity e = Minecraft.getInstance().level.getEntity(next.id());
                    return e == null || e.isRemoved();
                });
            }
            if (!gone) failed.add(next.item() + String.format(Locale.ROOT, " at %.1f %.1f %.1f", next.pos().x, next.pos().y, next.pos().z) + " (" + res + ")");
        }
        Map<String, Integer> after = onClient(() -> inventoryCounts(Minecraft.getInstance()));
        StringBuilder sb = new StringBuilder();
        if (found == 0) {
            sb.append("No dropped items").append(filter != null ? " of " + filter : "").append(" within ").append(radius).append(" blocks.\n");
        } else {
            Map<String, Integer> gained = new TreeMap<>();
            for (var e : after.entrySet()) {
                int d = e.getValue() - before.getOrDefault(e.getKey(), 0);
                if (d > 0) gained.put(e.getKey(), d);
            }
            sb.append("Picked up: ").append(gained.isEmpty() ? "nothing" : String.join(", ",
                    gained.entrySet().stream().map(e -> e.getKey() + " x" + e.getValue()).toList())).append('\n');
            if (!failed.isEmpty()) sb.append("Not picked up: ").append(String.join("; ", failed)).append('\n');
            if (System.currentTimeMillis() >= deadline) sb.append("Stopped: time ran out.\n");
        }
        return ToolResult.text(sb + position((double[]) begin[1]) + "\n" + messages(log, (Long) begin[0], tagged));
    }

    private static Drop nearestDrop(Minecraft mc, int radius, String filter, Set<Integer> tried) throws ToolException {
        requireInWorld(mc);
        var p = mc.player;
        Drop best = null;
        double bestD = Double.MAX_VALUE;
        for (ItemEntity e : mc.level.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(radius))) {
            if (e.isRemoved() || tried.contains(e.getId())) continue;
            String id = Items.id(e.getItem());
            if (filter != null && !id.equals(filter)) continue;
            double d = e.distanceToSqr(p);
            if (d > radius * radius || d >= bestD) continue;
            bestD = d;
            best = new Drop(e.getId(), Items.brief(e.getItem()), e.position());
        }
        return best;
    }

    private static Map<String, Integer> inventoryCounts(Minecraft mc) {
        Map<String, Integer> m = new LinkedHashMap<>();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) m.merge(Items.id(s), s.getCount(), Integer::sum);
        }
        return m;
    }

    private static String normalize(String id) {
        String s = id.trim().toLowerCase(Locale.ROOT);
        return s.contains(":") ? s : "minecraft:" + s;
    }

    // ---- 共用 ----

    /** 記下目前的訊息游標與位置。 */
    private Object[] begin() throws Exception {
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (mc.gui.screen() != null) throw new ToolException("Close the open screen first (close-window); keys do not move the player behind a screen.");
            var p = mc.player;
            return new Object[] {log.lastId(), new double[] {p.getX(), p.getY(), p.getZ()}};
        });
    }

    private static String position(double[] from) throws Exception {
        sleep(150);
        return onClient(() -> {
            var p = Minecraft.getInstance().player;
            if (p == null) return "Disconnected.";
            double dx = p.getX() - from[0], dy = p.getY() - from[1], dz = p.getZ() - from[2];
            return String.format(Locale.ROOT, "position: %.2f %.2f %.2f (moved %.2f %.2f %.2f, %.2f blocks), onGround: %s, yaw: %.1f",
                    p.getX(), p.getY(), p.getZ(), dx, dy, dz, Math.sqrt(dx * dx + dy * dy + dz * dz), p.onGround(), p.getYRot());
        });
    }
}
