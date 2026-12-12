// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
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
                        + "leaves, logs, dirt and other soft blocks in the way. Opens wooden doors and fence gates on the way and "
                        + "closes them behind (doors false: treat them as walls). Safety options: avoidWater, maxDrop, avoidMobs. "
                        + "Stops when it arrives, is stuck, a screen opens or the "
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
                        .bool("doors", "Open wooden doors and fence gates in the way (not iron doors). Default true.", false)
                        .bool("closeDoors", "Close the doors and gates it opened once through. Default true.", false)
                        .bool("avoidWater", "Never step into water. Default false.", false)
                        .integer("maxDrop", "Drop down at most this many blocks at a time (0-3). Default 3.", false)
                        .integer("avoidMobs", "Keep this many blocks away from hostile mobs where possible (0-16; positions are "
                                + "taken when planning, and it may still pass close if there is no other way). Default 0 (off).", false)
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
        Safety safety = new Safety(dig, a.optBool("doors", true), a.optBool("closeDoors", true), a.optBool("avoidWater", false),
                (int) a.optLong("maxDrop", 3, 0, 3), (int) a.optLong("avoidMobs", 0, 0, 16));
        boolean tagged = tagged(a);
        Object[] begin = begin();
        String result = walk(x, z, y, tolerance, sprint, safety, path, System.currentTimeMillis() + timeout);
        return ToolResult.text("Result: " + result + "\n" + position((double[]) begin[1]) + "\n" + messages(log, (Long) begin[0], tagged));
    }

    /** move-to 的尋路與安全選項。 */
    record Safety(boolean dig, boolean doors, boolean closeDoors, boolean avoidWater, int maxDrop, int avoidMobs) {
        static Safety basic(boolean dig) {
            return new Safety(dig, true, true, false, 3, 0);
        }

        /** 規劃當下的尋路選項（怪物位置在這時取樣）。需在 client 執行緒呼叫。 */
        PathFinder.Options options(Minecraft mc) {
            List<Vec3> mobs = new ArrayList<>();
            if (avoidMobs > 0) {
                for (Entity e : mc.level.getEntitiesOfClass(Entity.class, mc.player.getBoundingBox().inflate(48),
                        e -> e instanceof Enemy && e.isAlive())) mobs.add(e.position());
            }
            return new PathFinder.Options(dig, doors, avoidWater, maxDrop, mobs, avoidMobs);
        }
    }

    /** 走到目標，回傳結果說明。不在 client 執行緒呼叫。 */
    static String walk(double gx, double gz, Integer gy, double tol, boolean sprint, Safety safety, boolean usePath, long deadline) throws Exception {
        if (!usePath) return follow(List.of(new Vec3(gx, Double.NaN, gz)), tol, sprint, deadline);
        int replans = 0;
        Counts counts = new Counts();
        while (true) {
            Object[] planned = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                PathFinder.Options o = safety.options(mc);
                PathFinder.Result res = PathFinder.find(mc.level, BlockPos.containing(mc.player.position().add(0, 0.2, 0)), gx, gz, gy, tol, o, MAX_NODES);
                int near = 0;
                for (PathFinder.Step st : res.steps()) if (o.nearMob(st.feet())) near++;
                return new Object[] {res, near, o.mobs().size()};
            });
            PathFinder.Result r = (PathFinder.Result) planned[0];
            counts.nearMobs = (Integer) planned[1];
            counts.mobs = (Integer) planned[2];
            if (r.steps().isEmpty()) {
                if (r.complete()) return finish(follow(List.of(new Vec3(gx, Double.NaN, gz)), tol, sprint, deadline), counts);
                String straight = follow(List.of(new Vec3(gx, Double.NaN, gz)), tol, sprint, deadline);
                return "no path found (searched " + r.explored() + " positions" + (safety.dig() ? "" : "; dig true may help")
                        + (safety.avoidWater() || safety.maxDrop() < 3 ? "; the safety options may rule out every way" : "")
                        + "); walked straight instead: " + straight;
            }
            String res = "arrived";
            List<Vec3> seg = new ArrayList<>();
            List<PathFinder.Step> steps = r.steps();
            boolean failed = false;
            for (int i = 0; i < steps.size() && !failed; i++) {
                PathFinder.Step s = steps.get(i);
                if (!s.dig().isEmpty() || !s.open().isEmpty()) {
                    res = follow(seg, 0.3, false, deadline);
                    seg.clear();
                    if (!res.equals("arrived")) {
                        failed = true;
                        break;
                    }
                    for (BlockPos b : s.dig()) {
                        String err = BlockTools.digInPath(b);
                        if (err != null) return finish("stopped: could not dig the way: " + err, counts);
                        counts.dug++;
                    }
                    for (BlockPos b : s.open()) {
                        String err = BlockTools.toggleOpenable(b, true);
                        if (err != null) return finish("stopped: " + err, counts);
                        counts.opened++;
                    }
                }
                seg.add(Vec3.atBottomCenterOf(s.feet()));
                if (!s.open().isEmpty()) {
                    // 穿過門口：走到門的位置與下一步（下一步沒有要挖或開門時），再把門關上
                    boolean next = i + 1 < steps.size() && steps.get(i + 1).dig().isEmpty() && steps.get(i + 1).open().isEmpty();
                    if (next) seg.add(Vec3.atBottomCenterOf(steps.get(++i).feet()));
                    res = follow(seg, 0.3, false, deadline);
                    seg.clear();
                    if (!res.equals("arrived")) {
                        failed = true;
                        break;
                    }
                    if (safety.closeDoors() && next) {
                        for (BlockPos b : s.open()) {
                            String err = BlockTools.toggleOpenable(b, false);
                            if (err != null) counts.notClosed.add(err);
                            else counts.closed++;
                        }
                    }
                }
            }
            if (!failed) {
                if (r.complete() && !seg.isEmpty()) {
                    Vec3 lastPoint = seg.removeLast();
                    seg.add(new Vec3(gx, lastPoint.y, gz));
                }
                res = follow(seg, r.complete() ? tol : 0.35, sprint, deadline);
            }
            if (res.equals("arrived")) {
                return r.complete() ? finish("arrived", counts)
                        : finish("partial: reached the closest reachable point (" + (safety.dig() ? "" : "no full path without digging, or ")
                        + "outside the loaded area / search limit" + limits(safety) + "); call move-to again from here", counts);
            }
            if (res.equals("stuck") && replans < MAX_REPLANS && System.currentTimeMillis() < deadline) {
                replans++;
                continue;
            }
            return finish(res + (replans > 0 ? " (re-planned " + replans + " time(s))" : ""), counts);
        }
    }

    /** 可能讓路線走不通的選項。 */
    private static String limits(Safety s) {
        List<String> l = new ArrayList<>();
        if (s.avoidWater()) l.add("avoidWater");
        if (s.maxDrop() < 3) l.add("maxDrop " + s.maxDrop());
        if (!s.doors()) l.add("doors false");
        return l.isEmpty() ? "" : "; " + String.join(", ", l) + " may rule out the way";
    }

    /** 一次 move-to 途中做的事。 */
    private static final class Counts {
        int dug, opened, closed, nearMobs, mobs;
        final List<String> notClosed = new ArrayList<>();
    }

    private static String finish(String result, Counts c) {
        StringBuilder sb = new StringBuilder(result);
        if (c.dug > 0) sb.append("; dug ").append(c.dug).append(" block(s) on the way");
        if (c.opened > 0) sb.append("; opened ").append(c.opened).append(" door(s)/gate(s)").append(c.closed > 0 ? ", closed " + c.closed : "");
        if (!c.notClosed.isEmpty()) sb.append("; left open: ").append(String.join("; ", c.notClosed));
        if (c.nearMobs > 0) sb.append("; the planned path passed within the avoidMobs distance of a monster at ").append(c.nearMobs)
                .append(" step(s) (no way around)");
        return sb.toString();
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
        Collected c = collect(radius, filter, max, dig, deadline);
        int found = c.found();
        List<String> failed = c.failed();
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

    record Collected(int found, List<String> failed) {}

    /** 由近到遠走到 radius 內的掉落物旁讓遊戲撿起。不在 client 執行緒呼叫。 */
    static Collected collect(int radius, String filter, int max, boolean dig, long deadline) throws Exception {
        return collect(radius, filter, max, Safety.basic(dig), null, deadline);
    }

    /** where 不為 null 時只撿位置符合的掉落物；safety 是走路的選項。 */
    static Collected collect(int radius, String filter, int max, Safety safety, java.util.function.Predicate<Vec3> where, long deadline)
            throws Exception {
        Set<Integer> tried = new HashSet<>();
        List<String> failed = new ArrayList<>();
        int found = 0;
        while (tried.size() < max && System.currentTimeMillis() < deadline) {
            Drop next = onClient(() -> nearestDrop(Minecraft.getInstance(), radius, filter, tried, where));
            if (next == null) break;
            found++;
            tried.add(next.id());
            String res = walk(next.pos().x, next.pos().z, (int) Math.floor(next.pos().y + 0.01), 0.6, false, safety, true, deadline);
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
        return new Collected(found, failed);
    }

    private static Drop nearestDrop(Minecraft mc, int radius, String filter, Set<Integer> tried, java.util.function.Predicate<Vec3> where)
            throws ToolException {
        requireInWorld(mc);
        var p = mc.player;
        Drop best = null;
        double bestD = Double.MAX_VALUE;
        for (ItemEntity e : mc.level.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(radius))) {
            if (e.isRemoved() || tried.contains(e.getId())) continue;
            String id = Items.id(e.getItem());
            if (filter != null && !id.equals(filter)) continue;
            if (where != null && !where.test(e.position())) continue;
            double d = e.distanceToSqr(p);
            if (d > radius * radius || d >= bestD) continue;
            bestD = d;
            best = new Drop(e.getId(), Items.brief(e.getItem()), e.position());
        }
        return best;
    }

    static Map<String, Integer> inventoryCounts(Minecraft mc) {
        Map<String, Integer> m = new LinkedHashMap<>();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) m.merge(Items.id(s), s.getCount(), Integer::sum);
        }
        return m;
    }

    static String normalize(String id) {
        String s = id.trim().toLowerCase(Locale.ROOT);
        return s.contains(":") ? s : "minecraft:" + s;
    }

    // ---- 共用 ----

    /** 記下目前的訊息游標與位置。 */
    Object[] begin() throws Exception {
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (mc.gui.screen() != null) throw new ToolException("Close the open screen first (close-window); keys do not move the player behind a screen.");
            var p = mc.player;
            return new Object[] {log.lastId(), new double[] {p.getX(), p.getY(), p.getZ()}};
        });
    }

    static String position(double[] from) throws Exception {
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
