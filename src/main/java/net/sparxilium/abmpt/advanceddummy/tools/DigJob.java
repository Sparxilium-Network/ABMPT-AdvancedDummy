// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import net.sparxilium.abmpt.advanceddummy.game.Digging;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Movement;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * batch-dig 的智慧模式（plan／background）與 job-status、job-stop。
 * <p>
 * 範圍以玩家腳的高度為底：往上清 up 層（1–4），往下挖 down 層（0–1）。走路最多往下掉 1 格，遊戲裡跳得上 1 格，
 * 所以永遠走得回去。範圍內的水和岩漿先用背包裡的方塊填掉再挖；範圍外有水或岩漿的那一格留著當牆；
 * 最底層下面是空的那一格留著當地板。受傷或工具快壞時停下。工作期間仍算 MCP 使用中（輸入維持鎖定），
 * 只放行只讀工具、send-chat、job-status 與 job-stop。
 */
final class DigJob {
    static final int MAX_WORK = 4096;
    static final int MAX_SIDE = 64;
    private static final int LOW_DURABILITY = 10;
    private static final int MAX_LISTED = 20;
    private static final int RETRY_AFTER = 8;
    private static final int MAX_FAILS_IN_A_ROW = 20;
    private static final long DEFAULT_TIMEOUT = 7_200_000;
    private static final long MAX_TIMEOUT = 14_400_000;
    /** 工作途中多久撿一次地上的東西。 */
    private static final long PICKUP_EVERY_MS = 120_000;
    private static final long PICKUP_MAX_MS = 30_000;
    /** 走路：不挖路、會開門、不進水、最多往下掉 1 格。 */
    private static final MoveTools.Safety SAFE = new MoveTools.Safety(false, true, true, true, 1, 0);
    /** 拿來填水、填岩漿的方塊，前面的優先。 */
    private static final List<String> FILLERS = List.of("minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:dirt",
            "minecraft:netherrack", "minecraft:stone", "minecraft:deepslate", "minecraft:andesite", "minecraft:diorite",
            "minecraft:granite", "minecraft:tuff", "minecraft:blackstone", "minecraft:basalt", "minecraft:cobblestone_slab");
    /** 工作進行中還能用的工具（另外加上所有只讀工具）。 */
    private static final Set<String> ALLOWED = Set.of("send-chat", "job-status", "job-stop");

    private static volatile Job current;
    private static int nextId = 1;

    private DigJob() {}

    static void register(McpProtocol p, MessageLog log) {
        p.register(new Tool("job-status",
                "Progress of the background job started with batch-dig mode background: running / finished / stopped and why, "
                        + "blocks dug and water/lava filled, what is left and a time estimate, walls kept, blocks it could not reach, "
                        + "tools used, inventory gained, health, position, and the messages received since the last job-status.",
                formatParam(withBot(Schema.object())).build(),
                a -> status(log, tagged(new Args(a)))));
        p.register(new Tool("job-stop",
                "Stop the background job now (it releases the keys and stops digging), then return its final status.",
                formatParam(withBot(Schema.object())).build(),
                a -> stop(log, tagged(new Args(a)))));
    }

    /** 給 McpProtocol 的呼叫關卡：工作進行中拒絕會動到角色的工具。 */
    static String refuse(String tool, JsonObject args) {
        Job j = current;
        if (j == null || !j.running) return null;
        if (ALLOWED.contains(tool) || Activity.readOnly(tool)) return null;
        if (tool.equals("batch-dig") && args != null && args.has("mode") && "plan".equals(args.get("mode").getAsString())) return null;
        return "A background job is running (job " + j.id + ", " + j.dug + " dug so far). Until it ends only reading tools, send-chat, "
                + "job-status and job-stop work; use job-stop to stop it.";
    }

    /** 每個 client tick（在 client 執行緒）：血量比上一個 tick 少就記下來，工作在下一次檢查時停下。 */
    static void tick(Minecraft mc) {
        Job j = current;
        if (j == null || !j.running || mc.player == null) return;
        float h = mc.player.getHealth();
        float last = j.tickHealth;
        if (last >= 0 && h < last - 0.01f && j.damaged == null) {
            j.damaged = "health " + Job.fmt(last) + " -> " + Job.fmt(h);
            j.requestStop("the player took damage (" + j.damaged + ")");
        }
        j.tickHealth = h;
    }

    // ---- 範圍與調查 ----

    record Region(int x1, int z1, int x2, int z2, int feet, int up, int down) {
        int bottom() {
            return feet - down;
        }

        int top() {
            return feet + up - 1;
        }

        boolean contains(BlockPos p) {
            return p.getX() >= x1 && p.getX() <= x2 && p.getZ() >= z1 && p.getZ() <= z2 && p.getY() >= bottom() && p.getY() <= top();
        }

        String text() {
            return "x " + x1 + ".." + x2 + ", z " + z1 + ".." + z2 + ", y " + bottom() + ".." + top() + " (feet y " + feet + ", up " + up
                    + ", down " + down + ")";
        }
    }

    /** 範圍內每一格的分類。 */
    static final class Survey {
        final List<BlockPos> dig = new ArrayList<>();
        final Set<BlockPos> waiting = new HashSet<>();
        final List<BlockPos> fluids = new ArrayList<>();
        final Map<BlockPos, String> kept = new LinkedHashMap<>();
        final Set<BlockPos> fallStops = new LinkedHashSet<>();
        final Map<String, Integer> blocks = new TreeMap<>();
        int water, lava, sources;
    }

    private static Region region(Minecraft mc, Args a) throws ToolException {
        if (a.has("y1") || a.has("y2")) throw new ToolException("mode plan/background use the player's feet as the bottom; give up/down "
                + "instead of y1/y2.");
        if (a.has("blocks")) throw new ToolException("blocks is for mode run only.");
        int x1 = a.integer("x1", -30_000_000, 30_000_000), z1 = a.integer("z1", -30_000_000, 30_000_000);
        int x2 = a.integer("x2", -30_000_000, 30_000_000), z2 = a.integer("z2", -30_000_000, 30_000_000);
        int up = (int) a.optLong("up", 4, 1, 4), down = (int) a.optLong("down", 0, 0, 1);
        int lx = Math.min(x1, x2), hx = Math.max(x1, x2), lz = Math.min(z1, z2), hz = Math.max(z1, z2);
        if (hx - lx + 1 > MAX_SIDE || hz - lz + 1 > MAX_SIDE) {
            throw new ToolException("The area is " + (hx - lx + 1) + " x " + (hz - lz + 1) + "; at most " + MAX_SIDE + " x " + MAX_SIDE + ".");
        }
        var p = mc.player;
        BlockPos f = p.blockPosition();
        if (f.getX() < lx - 1 || f.getX() > hx + 1 || f.getZ() < lz - 1 || f.getZ() > hz + 1) {
            throw new ToolException("The player (" + BlockTools.at(f) + ") must stand inside the area or right next to it; its feet are "
                    + "the bottom of the work. Walk there first with move-to.");
        }
        if (!p.onGround() || p.isInWater() || p.isInLava()) {
            throw new ToolException("The player must stand on the ground (not in water, lava or the air) at the bottom of the area.");
        }
        return new Region(lx, lz, hx, hz, f.getY(), up, down);
    }

    static Survey survey(Minecraft mc, Region r) throws ToolException {
        var level = mc.level;
        Survey s = new Survey();
        for (BlockPos q : BlockPos.betweenClosed(r.x1(), r.bottom(), r.z1(), r.x2(), r.top(), r.z2())) {
            BlockPos p = q.immutable();
            if (!level.hasChunkAt(p)) throw new ToolException("Part of the area is not loaded (e.g. " + BlockTools.at(p) + ").");
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            FluidState fs = st.getFluidState();
            if (!fs.isEmpty()) {
                if (st.getBlock() instanceof LiquidBlock) {
                    s.fluids.add(p);
                    if (fs.is(FluidTags.LAVA)) s.lava++;
                    else s.water++;
                    if (fs.isSource()) s.sources++;
                } else {
                    s.kept.put(p, "waterlogged " + BlockTools.id(st));
                }
                continue;
            }
            // 雪片、草、花這類可以直接被取代的東西不擋路，不挖（下雪時雪片會一直積回來）
            if (st.canBeReplaced()) continue;
            if (st.getDestroySpeed(level, p) < 0) {
                s.kept.put(p, "unbreakable " + BlockTools.id(st));
                continue;
            }
            if (st.hasBlockEntity()) {
                s.kept.put(p, BlockTools.id(st) + " (has contents or data; not breaking it)");
                continue;
            }
            String wall = null;
            boolean waits = false;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                FluidState nf = level.getFluidState(n);
                if (nf.isEmpty()) continue;
                if (r.contains(n)) waits = true;
                else {
                    wall = (nf.is(FluidTags.LAVA) ? "lava" : "water") + " outside the area at " + BlockTools.at(n);
                    break;
                }
            }
            if (wall != null) {
                s.kept.put(p, "wall: " + wall);
                continue;
            }
            if (p.getY() == r.bottom()) {
                BlockPos below = p.below();
                BlockState bs = level.getBlockState(below);
                if (bs.getCollisionShape(level, below).isEmpty() || !bs.getFluidState().isEmpty()) {
                    s.kept.put(p, "floor: nothing solid below it (hole or cave)");
                    continue;
                }
            }
            if (p.getY() == r.top() && level.getBlockState(p.above()).getBlock() instanceof FallingBlock) s.fallStops.add(p);
            s.dig.add(p);
            if (waits) s.waiting.add(p);
            s.blocks.merge(BlockTools.id(st).replaceFirst("^minecraft:", ""), 1, Integer::sum);
        }
        s.fluids.sort(Comparator.comparing((BlockPos p) -> !level.getFluidState(p).isSource()));
        return s;
    }

    /** 有一面貼著空氣（看得到、挖得到）。 */
    private static boolean exposed(Minecraft mc, BlockPos p) {
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            BlockState s = mc.level.getBlockState(n);
            if (s.getCollisionShape(mc.level, n).isEmpty() && s.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static int fillerSlot(Minecraft mc) {
        Inventory inv = mc.player.getInventory();
        for (String id : FILLERS) {
            for (int i = 0; i < 36; i++) {
                ItemStack s = inv.getItem(i);
                if (!s.isEmpty() && Items.id(s).equals(id)) return i;
            }
        }
        return -1;
    }

    private static int fillerCount(Minecraft mc) {
        Inventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && FILLERS.contains(Items.id(s))) n += s.getCount();
        }
        return n;
    }

    /** 背包裡挖這個方塊最好的工具與粗估時間（毫秒）。 */
    private static long estimateMs(Minecraft mc, BlockState st, BlockPos p) {
        float hardness = st.getDestroySpeed(mc.level, p);
        if (hardness <= 0) return 0;
        Inventory inv = mc.player.getInventory();
        double best = 1.0 / hardness / (st.requiresCorrectToolForDrops() ? 100 : 30);
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            boolean right = !st.requiresCorrectToolForDrops() || s.isCorrectToolForDrops(st);
            double perTick = s.getDestroySpeed(st) / hardness / (right ? 30 : 100);
            if (perTick > best) best = perTick;
        }
        return best >= 1 ? 0 : (long) Math.ceil(1.0 / best) * 50L;
    }

    private static String list(Iterable<BlockPos> ps, int max) {
        List<String> out = new ArrayList<>();
        int n = 0;
        for (BlockPos p : ps) {
            if (n++ < max) out.add(BlockTools.at(p));
        }
        return String.join("; ", out) + (n > max ? "; ... (" + n + " in all)" : "");
    }

    private static String kept(Map<BlockPos, String> kept) {
        if (kept.isEmpty()) return "none";
        StringBuilder sb = new StringBuilder().append(kept.size());
        int n = 0;
        for (var e : kept.entrySet()) {
            if (n++ >= MAX_LISTED) {
                sb.append("\n  ...");
                break;
            }
            sb.append("\n  ").append(BlockTools.at(e.getKey())).append(": ").append(e.getValue());
        }
        return sb.toString();
    }

    private static String duration(long ms) {
        long s = ms / 1000;
        return s < 60 ? s + " s" : s < 3600 ? (s / 60) + " min " + (s % 60) + " s" : (s / 3600) + " h " + (s % 3600 / 60) + " min";
    }

    // ---- plan ----

    static ToolResult plan(Args a, MessageLog log) throws Exception {
        long interval = a.optLong("intervalMs", 250, 0, 2000);
        return ToolResult.text(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            Region r = region(mc, a);
            Survey s = survey(mc, r);
            StringBuilder sb = new StringBuilder();
            sb.append("Plan for batch-dig mode background (nothing was changed):\n");
            sb.append("Area: ").append(r.text()).append('\n');
            int work = s.dig.size() + s.fluids.size();
            sb.append("Blocks to dig: ").append(s.dig.size());
            if (!s.blocks.isEmpty()) {
                List<Map.Entry<String, Integer>> top = new ArrayList<>(s.blocks.entrySet());
                top.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
                sb.append(" (").append(String.join(", ", top.stream().limit(12).map(e -> e.getKey() + " " + e.getValue()).toList()))
                        .append(top.size() > 12 ? ", ..." : "").append(')');
            }
            sb.append('\n');
            if (!s.fluids.isEmpty()) {
                int have = fillerCount(mc);
                sb.append("Water/lava to fill first: ").append(s.fluids.size()).append(" cell(s) (water ").append(s.water).append(", lava ")
                        .append(s.lava).append(", sources ").append(s.sources).append("); filler blocks in the inventory: ").append(have)
                        .append(have < s.sources ? " - not enough yet; the dug cobblestone/dirt picked up on the way also counts" : "")
                        .append('\n');
            }
            sb.append("Kept (not dug): ").append(kept(s.kept)).append('\n');
            if (!s.fallStops.isEmpty()) {
                sb.append("Warning: sand/gravel above the top layer would fall at ").append(list(s.fallStops, 10))
                        .append("; the job stops there. Lower up, or dig those columns yourself first.\n");
            }
            if (work > MAX_WORK) sb.append("Too big: ").append(work).append(" blocks; at most ").append(MAX_WORK).append(". Make the area smaller.\n");
            if (work == 0) sb.append("Nothing to do in this area.\n");
            long ms = 0;
            for (BlockPos p : s.dig) {
                BlockState st = mc.level.getBlockState(p);
                ms += estimateMs(mc, st, p);
            }
            ms += (long) work * (interval + 1200) + (long) s.fluids.size() * 600;
            sb.append("Estimated time: about ").append(duration(ms)).append(" (rough; walking and the server add to it)\n");
            Inventory inv = mc.player.getInventory();
            List<String> toolList = new ArrayList<>();
            for (int i = 0; i < 36; i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty() && st.isDamageableItem()) {
                    int left = st.getMaxDamage() - st.getDamageValue();
                    toolList.add(Items.id(st).replaceFirst("^minecraft:", "") + " (" + left + " uses left" + (left <= LOW_DURABILITY ? ", about to break" : "") + ")");
                }
            }
            sb.append("Tools in the inventory: ").append(toolList.isEmpty() ? "none (digs by hand)" : String.join(", ", toolList)).append('\n');
            sb.append("Stops when: the player takes damage, the tool in use has ").append(LOW_DURABILITY).append(" uses or fewer left, ")
                    .append("the server refuses a block, job-stop, or the user takes back control.\n");
            sb.append("Start it with the same arguments and mode background.");
            return sb.toString();
        }));
    }

    // ---- background ----

    static ToolResult start(Args a, MessageLog log) throws Exception {
        long interval = a.optLong("intervalMs", 250, 0, 2000);
        long timeout = a.optLong("timeoutMs", DEFAULT_TIMEOUT, 60_000, MAX_TIMEOUT);
        boolean pickup = a.optBool("pickup", true);
        boolean air = a.optBool("airPlace", true);
        synchronized (DigJob.class) {
            Job running = current;
            if (running != null && running.running) throw new ToolException("Job " + running.id + " is still running; job-stop it first.");
            Job j = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                if (mc.gui.screen() != null) throw new ToolException("Close the open screen first (close-window).");
                Region r = region(mc, a);
                Survey s = survey(mc, r);
                int work = s.dig.size() + s.fluids.size();
                if (work > MAX_WORK) throw new ToolException(work + " blocks to dig or fill; at most " + MAX_WORK + ". Make the area smaller "
                        + "(check it with mode plan).");
                if (work == 0) throw new ToolException("Nothing to dig or fill in this area. Kept: " + kept(s.kept));
                Job job = new Job(nextId++, r, work, interval, timeout, pickup, air, log);
                job.before = MoveTools.inventoryCounts(mc);
                job.health = mc.player.getHealth();
                job.cursor = log.lastId();
                job.statusCursor = job.cursor;
                job.kept = s.kept;
                return job;
            });
            current = j;
            Activity.jobStarted(() -> j.requestStop("the user took back control"));
            Thread t = new Thread(j::run, "abmpt-dig-job-" + j.id);
            t.setDaemon(true);
            j.thread = t;
            t.start();
            return ToolResult.text("Started job " + j.id + " (batch-dig background).\nArea: " + j.region.text() + "\nWork: about " + j.planned
                    + " blocks to dig or fill.\nThe game works on its own now; check it with job-status and stop it with job-stop. "
                    + "Until it ends only reading tools, send-chat, job-status and job-stop work.");
        }
    }

    // ---- status / stop ----

    private static ToolResult status(MessageLog log, boolean tagged) throws Exception {
        Job j = current;
        if (j == null) return ToolResult.text("No background job has been started since the game started.");
        return ToolResult.text(j.report(tagged));
    }

    private static ToolResult stop(MessageLog log, boolean tagged) throws Exception {
        Job j = current;
        if (j == null) return ToolResult.text("No background job has been started since the game started.");
        if (j.running) {
            j.requestStop("job-stop");
            Thread t = j.thread;
            if (t != null) t.join(5000);
        }
        return ToolResult.text(j.report(tagged));
    }

    // ---- 工作 ----

    static final class Job {
        final int id;
        final Region region;
        final int planned;
        final long interval;
        final long deadline;
        final boolean pickup;
        final MessageLog log;
        final long started = System.currentTimeMillis();
        volatile boolean running = true;
        volatile String stopRequest;
        volatile String result;
        volatile String doing = "starting";
        volatile int dug, filled;
        volatile int leftDig, leftFluid;
        volatile Map<BlockPos, String> kept = Map.of();
        volatile Map<BlockPos, String> leftOver = Map.of();
        volatile float tickHealth = -1;
        volatile String damaged;
        volatile long ended;
        final Map<BlockPos, String> failed = new LinkedHashMap<>();
        final Set<String> tools = new LinkedHashSet<>();
        Map<String, Integer> before;
        float health;
        long cursor, statusCursor;
        long actionMs;
        int actions;
        Thread thread;
        boolean noFiller;

        final boolean air;
        long lastPickup = System.currentTimeMillis();
        int pickups;

        Job(int id, Region region, int planned, long interval, long timeout, boolean pickup, boolean air, MessageLog log) {
            this.air = air;
            this.id = id;
            this.region = region;
            this.planned = planned;
            this.leftDig = planned;
            this.interval = interval;
            this.deadline = System.currentTimeMillis() + timeout;
            this.pickup = pickup;
            this.log = log;
        }

        void requestStop(String why) {
            if (!running) return;
            stopRequest = why;
            Thread t = thread;
            if (t != null) t.interrupt();
        }

        void run() {
            String outcome = null;
            boolean normal = false;
            try {
                loop();
                normal = true;
                outcome = "finished";
            } catch (InterruptedException e) {
                outcome = "stopped: " + (stopRequest != null ? stopRequest : "interrupted");
            } catch (Stop e) {
                outcome = "stopped: " + e.getMessage();
            } catch (ToolException e) {
                outcome = "stopped: " + (stopRequest != null ? stopRequest : e.getMessage());
            } catch (Exception e) {
                outcome = "stopped: " + (stopRequest != null ? stopRequest : "error " + e.getClass().getSimpleName() + ": " + e.getMessage());
            } finally {
                Thread.interrupted();
                try {
                    onClient(() -> {
                        Movement.INSTANCE.stop("job ended");
                        Digging.cancel(Minecraft.getInstance());
                        return null;
                    });
                } catch (Exception ignored) {
                    // 已離開世界
                }
            }
            if (normal && pickup && dug > 0 && stopRequest == null) {
                doing = "picking up the drops";
                try {
                    int radius = (int) Math.min(24, Math.max(8, Math.hypot(region.x2() - region.x1(), region.z2() - region.z1()) / 2 + 4));
                    MoveTools.Collected c = MoveTools.collect(radius, null, 256, SAFE, this::nearArea, Math.min(deadline, System.currentTimeMillis() + 120_000));
                    if (!c.failed().isEmpty()) outcome += "; drops not picked up: " + String.join("; ", c.failed().stream().limit(10).toList());
                } catch (Exception e) {
                    if (stopRequest != null) outcome = "stopped: " + stopRequest + " (while picking up drops)";
                }
            }
            result = outcome;
            doing = "";
            ended = System.currentTimeMillis();
            running = false;
            Activity.jobEnded();
        }

        private void check() throws Exception {
            if (stopRequest != null) throw new InterruptedException();
            if (damaged != null) throw new Stop("the player took damage (" + damaged + ")");
            if (System.currentTimeMillis() >= deadline) throw new Stop("the time limit ran out; start it again to continue");
            float h = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                if (mc.player.isDeadOrDying()) throw new Stop("the player died");
                return mc.player.getHealth();
            });
            if (h < health - 0.01f) throw new Stop("the player took damage (health " + fmt(health) + " -> " + fmt(h) + ")");
            health = h;
        }

        private void loop() throws Exception {
            Map<BlockPos, Integer> fillFail = new HashMap<>();
            Map<BlockPos, Integer> digFail = new HashMap<>();
            int failsInRow = 0;
            boolean retried = false;
            while (true) {
                check();
                if (pickup && System.currentTimeMillis() - lastPickup >= PICKUP_EVERY_MS) {
                    lastPickup = System.currentTimeMillis();
                    pickUp(Math.min(deadline, lastPickup + PICKUP_MAX_MS));
                    check();
                }
                Survey s = onClient(() -> survey(Minecraft.getInstance(), region));
                kept = s.kept;
                leftDig = s.dig.size();
                leftFluid = s.fluids.size();
                int work = dug + filled;
                // 1. 先填水、填岩漿
                BlockPos fluid = null;
                if (!noFiller) {
                    fluid = onClient(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        BlockPos feet = mc.player.blockPosition();
                        BlockPos best = null;
                        double bestD = Double.MAX_VALUE;
                        boolean bestSource = false;
                        for (BlockPos p : s.fluids) {
                            Integer at = fillFail.get(p);
                            if (at != null && work < at + RETRY_AFTER) continue;
                            if (!air && TaskTools.supports(mc, p).isEmpty()) continue;
                            boolean src = mc.level.getFluidState(p).isSource();
                            double d = p.distSqr(feet);
                            if (best == null || (src && !bestSource) || (src == bestSource && d < bestD)) {
                                best = p;
                                bestD = d;
                                bestSource = src;
                            }
                        }
                        return best;
                    });
                }
                if (fluid != null) {
                    BlockPos f = fluid;
                    doing = "filling " + onClient(() -> fluidName(Minecraft.getInstance(), f)) + " at " + BlockTools.at(f);
                    long t0 = System.currentTimeMillis();
                    String err = fill(f, new HashSet<>(s.fluids));
                    if (err == null) {
                        filled++;
                        failsInRow = 0;
                        retried = false;
                        timed(t0);
                    } else {
                        fillFail.put(f, work);
                        failed.put(f, "fill: " + err);
                        if (++failsInRow >= MAX_FAILS_IN_A_ROW) throw new Stop("could not reach the rest of the work (" + err + ")");
                    }
                    sleep(interval);
                    continue;
                }
                // 2. 挖
                BlockPos next = onClient(() -> pickDig(Minecraft.getInstance(), s, digFail, work));
                if (next == null) {
                    // 沒有別的事可做時，失敗過的格子全部再試一輪（例如流出去的水乾了之後才站得到）
                    if (!retried && (!digFail.isEmpty() || !fillFail.isEmpty())) {
                        retried = true;
                        digFail.clear();
                        fillFail.clear();
                        doing = "retrying what failed before";
                        sleep(1500);
                        continue;
                    }
                    Map<BlockPos, String> rest = new LinkedHashMap<>();
                    onClient(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        for (BlockPos p : s.fluids) {
                            rest.put(p, fluidName(mc, p) + " that could not be reached to fill; the blocks around it stay as walls");
                        }
                        for (BlockPos p : s.dig) {
                            rest.put(p, s.waiting.contains(p) ? "wall around water/lava that could not be filled"
                                    : "could not be reached or dug" + (failed.containsKey(p) ? ": " + failed.get(p) : ""));
                        }
                        return null;
                    });
                    leftOver = rest;
                    failed.clear();
                    return;
                }
                if (s.fallStops.contains(next)) {
                    throw new Stop("sand/gravel above " + BlockTools.at(next) + " would fall in; dig that column yourself or lower up");
                }
                String name = onClient(() -> BlockTools.id(Minecraft.getInstance().level.getBlockState(next)));
                doing = "digging " + name.replaceFirst("^minecraft:", "") + " at " + BlockTools.at(next);
                long t0 = System.currentTimeMillis();
                String err = TaskTools.reachAndSee(List.of(new TaskTools.Look(next, null)), Set.of(), SAFE, deadline);
                check();
                if (err != null) {
                    digFail.put(next, work);
                    failed.put(next, err);
                    if (++failsInRow >= MAX_FAILS_IN_A_ROW) throw new Stop("could not reach the rest of the work (" + err + ")");
                    continue;
                }
                String tool = onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    String t = TaskTools.bestTool(mc, next);
                    ItemStack held = mc.player.getMainHandItem();
                    if (held.isDamageableItem() && held.getMaxDamage() - held.getDamageValue() <= LOW_DURABILITY
                            && TaskTools.score(held, mc.level.getBlockState(next)) > 0) {
                        throw new Stop("the tool " + Items.id(held) + " is about to break (" + (held.getMaxDamage() - held.getDamageValue())
                                + " uses left)");
                    }
                    return t;
                });
                if (tool != null) {
                    tools.add(tool);
                    sleep(100);
                }
                err = BlockTools.breakBlock(next);
                if (err != null) {
                    if (err.contains("was not broken")) throw new Stop(err);
                    digFail.put(next, work);
                    failed.put(next, err);
                    if (++failsInRow >= MAX_FAILS_IN_A_ROW) throw new Stop("could not dig the rest of the work (" + err + ")");
                    continue;
                }
                failed.remove(next);
                dug++;
                failsInRow = 0;
                retried = false;
                timed(t0);
                check();
                sleep(interval);
            }
        }

        /** 掉落物在範圍內（或旁邊 2 格內）。 */
        boolean nearArea(Vec3 v) {
            return v.x >= region.x1() - 2 && v.x < region.x2() + 3 && v.z >= region.z1() - 2 && v.z < region.z2() + 3
                    && v.y >= region.bottom() - 2 && v.y < region.top() + 2;
        }

        /** 途中撿一次範圍內的掉落物；背包沒有空格時跳過（背包滿了不管）。 */
        private void pickUp(long until) throws Exception {
            boolean any = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player.getInventory().getFreeSlot() < 0) return false;
                return !mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new net.minecraft.world.phys.AABB(region.x1() - 2, region.bottom() - 2, region.z1() - 2, region.x2() + 3,
                                region.top() + 2, region.z2() + 3), e -> !e.isRemoved()).isEmpty();
            });
            if (!any) return;
            String before = doing;
            doing = "picking up drops on the way";
            int radius = (int) Math.min(48, Math.hypot(region.x2() - region.x1(), region.z2() - region.z1()) + 4);
            MoveTools.collect(radius, null, 64, SAFE, this::nearArea, until);
            pickups++;
            doing = before;
        }

        private void timed(long t0) {
            actionMs += System.currentTimeMillis() - t0 + interval;
            actions++;
        }

        /** 把背包裡的方塊放進水或岩漿那一格。成功回傳 null，否則回傳原因。 */
        private String fill(BlockPos f, Set<BlockPos> fluids) throws Exception {
            List<TaskTools.Look> supports = air ? List.of(TaskTools.Look.reachOnly(f)) : onClient(() -> TaskTools.supports(Minecraft.getInstance(), f));
            if (supports.isEmpty()) return "no block next to it to place against";
            String err = TaskTools.reachAndSee(supports, fluids, SAFE, deadline);
            check();
            if (err != null) return err;
            Boolean has = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                int slot = fillerSlot(mc);
                if (slot < 0) return false;
                ItemTools.equipToHand(mc, slot);
                return true;
            });
            if (!has) {
                noFiller = true;
                return "no blocks to fill water/lava with (cobblestone, dirt, netherrack...)";
            }
            sleep(100);
            BlockTools.Placed p = BlockTools.placeHeld(f, null, air, 300, log);
            check();
            if (!p.ok()) return p.text();
            return null;
        }

        /** 下一個要挖的：摸得到又看得到的裡面最高、最近的；都摸不到時挑露出來的裡面最近的。 */
        private static BlockPos pickDig(Minecraft mc, Survey s, Map<BlockPos, Integer> digFail, int work) {
            Vec3 eye = mc.player.getEyePosition();
            double reach = mc.player.blockInteractionRange();
            BlockPos inReach = null, near = null;
            double nearD = Double.MAX_VALUE, reachD = Double.MAX_VALUE;
            int reachY = Integer.MIN_VALUE;
            for (BlockPos p : s.dig) {
                if (s.waiting.contains(p)) continue;
                Integer at = digFail.get(p);
                if (at != null && work < at + RETRY_AFTER) continue;
                if (!exposed(mc, p)) continue;
                double d = Vec3.atCenterOf(p).distanceToSqr(eye);
                if (d < nearD) {
                    nearD = d;
                    near = p;
                }
                if (d <= (reach + 1) * (reach + 1) && (p.getY() > reachY || (p.getY() == reachY && d < reachD))
                        && TaskTools.canWork(mc, eye, List.of(new TaskTools.Look(p, null)), reach)) {
                    inReach = p;
                    reachY = p.getY();
                    reachD = d;
                }
            }
            if (inReach != null) return inReach;
            if (near != null) return near;
            // 只剩被水包住的格子：打開只鄰接水（不鄰接岩漿）的那一格，水流進範圍內之後再填掉。岩漿一律不打開。
            for (BlockPos p : s.waiting) {
                Integer at = digFail.get(p);
                if (at != null && work < at + RETRY_AFTER) continue;
                if (!exposed(mc, p) || touchesLava(mc, p)) continue;
                double d = Vec3.atCenterOf(p).distanceToSqr(eye);
                if (d < nearD) {
                    nearD = d;
                    near = p;
                }
            }
            return near;
        }

        private static boolean touchesLava(Minecraft mc, BlockPos p) {
            for (Direction d : Direction.values()) {
                if (mc.level.getFluidState(p.relative(d)).is(FluidTags.LAVA)) return true;
            }
            return false;
        }

        private static String fluidName(Minecraft mc, BlockPos p) {
            FluidState f = mc.level.getFluidState(p);
            return (f.is(FluidTags.LAVA) ? "lava" : "water") + (f.isSource() ? " (source)" : "");
        }

        String report(boolean tagged) throws Exception {
            StringBuilder sb = new StringBuilder();
            long now = running ? System.currentTimeMillis() : ended;
            sb.append("Job ").append(id).append(" (batch-dig background): ").append(running ? "running" : result).append('\n');
            sb.append("Area: ").append(region.text()).append('\n');
            sb.append("Time: ").append(duration(now - started)).append(running ? " so far" : "").append('\n');
            sb.append("Done: dug ").append(dug).append(", filled ").append(filled).append(" water/lava cell(s)\n");
            int left = leftDig + leftFluid;
            sb.append("Left in the area: ").append(leftDig).append(" to dig, ").append(leftFluid).append(" water/lava cell(s)");
            if (running && actions > 0 && left > 0) sb.append("; about ").append(duration(actionMs / actions * left)).append(" more");
            sb.append('\n');
            if (running && !doing.isEmpty()) sb.append("Now: ").append(doing).append('\n');
            if (noFiller && leftFluid > 0) sb.append("Out of blocks to fill water/lava with; those cells and the blocks next to them are left.\n");
            sb.append("Kept (not dug): ").append(kept(kept)).append('\n');
            if (!leftOver.isEmpty()) sb.append("Left in place at the end: ").append(kept(leftOver)).append('\n');
            if (!failed.isEmpty()) {
                sb.append("Could not do (yet): ").append(failed.size());
                int n = 0;
                for (var e : failed.entrySet()) {
                    if (n++ >= 10) {
                        sb.append("\n  ...");
                        break;
                    }
                    sb.append("\n  ").append(BlockTools.at(e.getKey())).append(": ").append(e.getValue());
                }
                sb.append('\n');
            }
            if (!tools.isEmpty()) sb.append("Switched to: ").append(String.join(", ", tools)).append('\n');
            if (pickups > 0) sb.append("Picked up drops on the way: ").append(pickups).append(" time(s)\n");
            sb.append("Filling water/lava: ").append(air ? "air placement" : "placed against a visible side").append('\n');
            String state = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player == null || mc.level == null) return "Not in a world.\n";
                var p = mc.player;
                return "Inventory gained: " + TaskTools.gained(before, MoveTools.inventoryCounts(mc)) + "\nHealth: " + fmt(p.getHealth())
                        + "/" + fmt(p.getMaxHealth()) + ", food " + p.getFoodData().getFoodLevel() + "/20\nPosition: "
                        + String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", p.getX(), p.getY(), p.getZ()) + "\n";
            });
            sb.append(state);
            long since = statusCursor;
            statusCursor = log.lastId();
            sb.append(messages(log, since, tagged));
            return sb.toString();
        }

        static String fmt(float f) {
            return f == Math.rint(f) ? String.valueOf((int) f) : String.format(java.util.Locale.ROOT, "%.1f", f);
        }
    }

    /** 工作因為某個狀況停下（不是錯誤）。 */
    static final class Stop extends ToolException {
        Stop(String message) {
            super(message);
        }
    }
}
