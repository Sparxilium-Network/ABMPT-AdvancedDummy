// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * 多步驟的工作：批次挖掘、批次放置、與容器之間搬物品。每一步都照真人的方式做（走過去、轉頭、按鍵），
 * 動作之間預設間隔 250 毫秒；遇到第一個失敗就停下來並說明原因，已完成的部分照實回報。
 */
public final class TaskTools {
    static final int MAX_BLOCKS = 512;
    private static final int MAX_VOLUME = 32_768;
    private static final long DEFAULT_INTERVAL = 250;
    private final MessageLog log;

    public TaskTools(MessageLog log) {
        this.log = log;
    }

    private static Schema region(Schema s, boolean req) {
        return s.integer("x1", "First corner x.", req).integer("y1", "First corner y.", req).integer("z1", "First corner z.", req)
                .integer("x2", "Opposite corner x.", req).integer("y2", "Opposite corner y.", req).integer("z2", "Opposite corner z.", req);
    }

    private static Schema pacing(Schema s) {
        return s.integer("intervalMs", "Pause between blocks, like a player. Default 250, 0-2000.", false)
                .integer("timeoutMs", "Default 120000, max 600000. When time runs out it stops and reports how far it got; call again to continue.", false);
    }

    public void register(McpProtocol p) {
        p.register(new Tool("batch-dig",
                "Break every block in a box like a player: walks within reach (path-finding), turns, digs, picks the fastest suitable "
                        + "tool from the inventory (swapping it into the selected hotbar slot), then picks up the drops. Three modes. "
                        + "mode run (default): corners x1/y1/z1 and x2/y2/z2, at most " + MAX_BLOCKS + " blocks, top layer first and "
                        + "nearest first; returns when done and stops at the first block it cannot break or reach, or that would "
                        + "release lava or drop sand/gravel from above (air and liquids are skipped). mode plan and background "
                        + "(smart mode, for big areas such as a whole chunk): give only x1/z1/x2/z2 (at most " + DigJob.MAX_SIDE + " x "
                        + DigJob.MAX_SIDE + "); the player's feet are the bottom, and it clears up (1-4, default 4) layers from the feet "
                        + "up plus down (0-1, default 0) layer below, at most " + DigJob.MAX_WORK + " blocks. The player must stand "
                        + "inside the area or next to it. plan only reads: blocks, water/lava to fill, walls it will keep, tools, time "
                        + "estimate. background starts the work and returns at once; the game then digs on its own (no more calls "
                        + "needed): it walks with at most a 1-block drop so it can always walk back, fills water and lava inside "
                        + "the area with blocks from the inventory before digging next to them, keeps a wall wherever water or lava "
                        + "is outside the area, leaves the floor where there is a hole below, and stops on damage or when the tool "
                        + "is about to break. Follow it with job-status, stop it with job-stop. While it runs only reading tools, "
                        + "send-chat, job-status and job-stop work.",
                formatParam(withBot(pacing(Schema.object()
                        .integer("x1", "First corner x.", true).integer("y1", "First corner y (mode run only).", false)
                        .integer("z1", "First corner z.", true).integer("x2", "Opposite corner x.", true)
                        .integer("y2", "Opposite corner y (mode run only).", false).integer("z2", "Opposite corner z.", true))
                        .enumeration("mode", "run (default): dig the box now and return when done. plan: read the area and "
                                + "report what background would do. background: start the smart job and return at once.", false,
                                "run", "plan", "background")
                        .integer("up", "plan/background: layers to clear from the feet up, 1-4. Default 4.", false)
                        .integer("down", "plan/background: layers to dig below the feet, 0-1. Default 0.", false)
                        .stringArray("blocks", "mode run: only these block ids (\"*\" matches any text, e.g. \"*_ore\"). Default: every block.", false)
                        .bool("tool", "mode run: switch to the best tool from the inventory. Default true; false digs with what is "
                                + "in hand. The smart mode always picks the tool.", false)
                        .bool("pickup", "Pick up the drops afterwards (the smart mode also every 2 minutes on the way). Default true.", false)
                        .bool("airPlace", "plan/background: fill water and lava by air placement. " + BlockTools.AIR_PLACE_HELP
                                + " With air placement water and lava closed in by stone are filled through the wall; with false they "
                                + "can only be filled from a side the player sees.", false))).build(),
                a -> batchDig(new Args(a))));
        p.register(new Tool("batch-place",
                "Place a block at many positions (a list, or every position in a box; at most " + MAX_BLOCKS + "), like a player: walks "
                        + "within reach, places against a neighbouring block, refills the hand from the inventory when the stack runs "
                        + "out. Order: lowest first, and always a position that already has a block next to it, so floors, walls, "
                        + "bridges and stairs can be built from a coordinate list. Positions that already hold the block are skipped. "
                        + "Steps aside when the player stands in the way. Stops at the first position it cannot place (occupied, no "
                        + "support, out of items, refused by the server) and says why.",
                formatParam(withBot(pacing(region(Schema.object(), false))
                        .stringArray("positions", "Positions as \"x y z\" strings, e.g. [\"10 64 -3\", \"11 64 -3\"]. Use either this or "
                                + "the box corners.", false)
                        .string("item", "Block item id (or part of its custom name) to place. Default: the block in hand.", false)
                        .bool("airPlace", BlockTools.AIR_PLACE_HELP + " With air placement any position can go first (no support "
                                + "needed) and it only walks within reach.", false))).build(),
                a -> batchPlace(new Args(a))));
        p.register(new Tool("inventory-transfer",
                "Move items between the player inventory and a container (chest, barrel, shulker box, hopper...). With x/y/z it walks "
                        + "within reach and opens the container itself (and closes it afterwards); without them it uses the window "
                        + "that is open now. direction take = container to inventory, store = inventory to container. items limits it "
                        + "to these item ids (or part of the id / custom name); count moves exactly that many of a single item "
                        + "(splitting stacks). store without items moves the main inventory (not the hotbar, armour or off-hand). "
                        + "Returns what really moved, checked against the inventory afterwards.",
                formatParam(withBot(Schema.object()
                        .enumeration("direction", "take: container -> inventory; store: inventory -> container.", true, "take", "store")
                        .integer("x", "Container x (optional).", false).integer("y", "Container y.", false).integer("z", "Container z.", false)
                        .stringArray("items", "Item ids or parts of them, e.g. [\"iron_ingot\", \"coal\"]. Default: everything.", false)
                        .integer("count", "Exact number to move (only with exactly one entry in items). Default: all of it.", false)
                        .bool("keepOpen", "Leave the container open afterwards. Default false.", false))).build(),
                a -> transfer(new Args(a))));
    }

    /** 背景工作的 job-status、job-stop。 */
    public static void registerJobs(McpProtocol p, MessageLog log) {
        DigJob.register(p, log);
    }

    /** 每個 client tick 呼叫：背景工作期間監看血量（受傷後很快回血也抓得到）。 */
    public static void tickJobs(Minecraft mc) {
        DigJob.tick(mc);
    }

    /** 背景工作進行中時拒絕會動到角色的工具；放行時回傳 null。 */
    public static String refuseDuringJob(String tool, com.google.gson.JsonObject args) {
        return DigJob.refuse(tool, args);
    }

    // ---- 共用 ----

    /**
     * 走到摸得到、看得到 looks 其中一個方塊的位置（尋路，不挖路）：先找附近站得住、眼睛在觸及範圍內且視線沒被擋的位置走過去，
     * 找不到時走到方塊旁邊。avoid 是不能站的位置（例如還要放方塊的地方）。回傳 null 表示已經就位，否則回傳原因。
     * 不在 client 執行緒呼叫。
     */
    /** 要摸到、看到的方塊；face 不為 null 時要看得到這一面（放方塊時貼著的那一面）。 */
    record Look(BlockPos pos, Direction face, boolean sight) {
        Look(BlockPos pos, Direction face) {
            this(pos, face, true);
        }

        /** 只要摸得到、不必看得到（隔空放置）。 */
        static Look reachOnly(BlockPos pos) {
            return new Look(pos, null, false);
        }
    }

    private static String reachAndSee(List<Look> looks, Set<BlockPos> avoid, long deadline) throws Exception {
        return reachAndSee(looks, avoid, MoveTools.Safety.basic(false), deadline);
    }

    static String reachAndSee(List<Look> looks, Set<BlockPos> avoid, MoveTools.Safety safety, long deadline) throws Exception {
        if (onClient(() -> canWork(Minecraft.getInstance(), Minecraft.getInstance().player.getEyePosition(), looks))) return null;
        BlockPos vp = onClient(() -> viewpoint(Minecraft.getInstance(), looks, avoid));
        BlockPos main = looks.getFirst().pos();
        String res = vp != null
                ? MoveTools.walk(vp.getX() + 0.5, vp.getZ() + 0.5, vp.getY(), 0.3, false, safety, true, deadline)
                : MoveTools.walk(main.getX() + 0.5, main.getZ() + 0.5, null, 2.0, false, safety, true, deadline);
        if (onClient(() -> canWork(Minecraft.getInstance(), Minecraft.getInstance().player.getEyePosition(), looks))) return null;
        return "could not get to a spot within reach and in sight of " + BlockTools.at(main) + " (move-to: " + res + ")";
    }

    /** 從 eye 摸得到也看得到 looks 其中一個方塊（或它指定的那一面）。 */
    static boolean canWork(Minecraft mc, Vec3 eye, List<Look> looks) {
        return canWork(mc, eye, looks, mc.player.blockInteractionRange());
    }

    static boolean canWork(Minecraft mc, Vec3 eye, List<Look> looks, double reach) {
        for (Look l : looks) {
            if (new net.minecraft.world.phys.AABB(l.pos()).distanceToSqr(eye) > reach * reach) continue;
            if (!l.sight()) return true;
            if (l.face() == null ? BlockTools.visibleFrom(mc, eye, l.pos()) : faceClear(mc, eye, l.pos(), l.face())) return true;
        }
        return false;
    }

    /** 從 eye 到 pos 的 face 那一面中心，中間沒有別的方塊擋住（點擊時伺服器也這樣檢查）。 */
    private static boolean faceClear(Minecraft mc, Vec3 eye, BlockPos pos, Direction face) {
        if (!BlockTools.facesEye(pos, face, eye)) return false;
        Vec3 point = Vec3.atCenterOf(pos).add(face.getStepX() * 0.49, face.getStepY() * 0.49, face.getStepZ() * 0.49);
        var ray = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, point, net.minecraft.world.level.ClipContext.Block.OUTLINE,
                net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
        return ray.getType() == net.minecraft.world.phys.HitResult.Type.MISS || ray.getBlockPos().equals(pos);
    }

    /** 附近站得住、可以摸到並看到 looks 的位置，離玩家近的優先；沒有時為 null。 */
    private static BlockPos viewpoint(Minecraft mc, List<Look> looks, Set<BlockPos> avoid) {
        BlockPos center = looks.getFirst().pos();
        Set<BlockPos> lookAt = new java.util.HashSet<>();
        for (Look l : looks) lookAt.add(l.pos());
        BlockPos feet = mc.player.blockPosition();
        double eyeHeight = mc.player.getEyeHeight();
        double reach = mc.player.blockInteractionRange() - 0.3;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dy = -4; dy <= 2; dy++) {
                    BlockPos f = center.offset(dx, dy, dz);
                    if (avoid.contains(f) || avoid.contains(f.above()) || lookAt.contains(f) || lookAt.contains(f.above())) continue;
                    if (!mc.level.hasChunkAt(f) || !standable(mc, f)) continue;
                    Vec3 eye = new Vec3(f.getX() + 0.5, f.getY() + eyeHeight, f.getZ() + 0.5);
                    if (!canWork(mc, eye, looks, reach)) continue;
                    double d = f.distSqr(feet);
                    if (d < bestD) {
                        bestD = d;
                        best = f.immutable();
                    }
                }
            }
        }
        return best;
    }

    /** 方塊在觸及範圍外時走過去（給開容器用）。回傳 null 表示已在觸及範圍內，否則回傳原因。不在 client 執行緒呼叫。 */
    private static String approach(BlockPos pos, long deadline) throws Exception {
        return reachAndSee(List.of(new Look(pos, null)), Set.of(), deadline);
    }

    private static boolean inReach(BlockPos pos) throws Exception {
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            return mc.player.isWithinBlockInteractionRange(pos, 0);
        });
    }

    private static BlockPos[] box(Args a) throws ToolException {
        int x1 = a.integer("x1", -30_000_000, 30_000_000), y1 = a.integer("y1", -2048, 2048), z1 = a.integer("z1", -30_000_000, 30_000_000);
        int x2 = a.integer("x2", -30_000_000, 30_000_000), y2 = a.integer("y2", -2048, 2048), z2 = a.integer("z2", -30_000_000, 30_000_000);
        BlockPos lo = new BlockPos(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2));
        BlockPos hi = new BlockPos(Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
        long volume = (long) (hi.getX() - lo.getX() + 1) * (hi.getY() - lo.getY() + 1) * (hi.getZ() - lo.getZ() + 1);
        if (volume > MAX_VOLUME) throw new ToolException("The box holds " + volume + " positions; at most " + MAX_VOLUME + " (and "
                + MAX_BLOCKS + " blocks to work on). Split it into smaller boxes.");
        return new BlockPos[] {lo, hi};
    }

    private long[] start() throws Exception {
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            return new long[] {log.lastId()};
        });
    }

    private Object[] beginMove() throws Exception {
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (mc.gui.screen() != null) throw new ToolException("Close the open screen first (close-window).");
            var p = mc.player;
            return new Object[] {log.lastId(), new double[] {p.getX(), p.getY(), p.getZ()}};
        });
    }

    static String gained(Map<String, Integer> before, Map<String, Integer> after) {
        Map<String, Integer> diff = new TreeMap<>();
        for (var e : after.entrySet()) {
            int d = e.getValue() - before.getOrDefault(e.getKey(), 0);
            if (d > 0) diff.put(e.getKey(), d);
        }
        return diff.isEmpty() ? "nothing" : String.join(", ", diff.entrySet().stream().map(e -> e.getKey() + " x" + e.getValue()).toList());
    }

    // ---- batch-dig ----

    private ToolResult batchDig(Args a) throws Exception {
        String mode = a.optString("mode", "run");
        switch (mode) {
            case "plan" -> {
                return DigJob.plan(a, log);
            }
            case "background" -> {
                return DigJob.start(a, log);
            }
            case "run" -> {
                if (!a.has("y1") || !a.has("y2")) throw new ToolException("mode run needs y1 and y2 (the box corners).");
                if (a.has("up") || a.has("down")) throw new ToolException("up/down are for mode plan and background.");
            }
            default -> throw new ToolException("mode must be run, plan or background.");
        }
        BlockPos[] b = box(a);
        List<String> filters = a.optStringList("blocks");
        boolean autoTool = a.optBool("tool", true);
        boolean pickup = a.optBool("pickup", true);
        long interval = a.optLong("intervalMs", DEFAULT_INTERVAL, 0, 2000);
        long deadline = System.currentTimeMillis() + a.optLong("timeoutMs", 120_000, 1000, 600_000);
        boolean tagged = tagged(a);
        List<Pattern> patterns = filters == null ? null : filters.stream().map(BlockTools::wildcard).toList();
        Object[] begin = beginMove();
        Map<String, Integer> before = onClient(() -> MoveTools.inventoryCounts(Minecraft.getInstance()));
        List<BlockPos> targets = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            List<BlockPos> list = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(b[0], b[1])) {
                if (!mc.level.hasChunkAt(p)) throw new ToolException("Part of the box is not loaded (e.g. " + BlockTools.at(p) + "). " + BlockTools.MOVE_HINT);
                BlockState s = mc.level.getBlockState(p);
                if (s.isAir() || s.getBlock() instanceof LiquidBlock) continue;
                if (patterns != null && patterns.stream().noneMatch(q -> q.matcher(BlockTools.id(s).replaceFirst("^minecraft:", "")).matches())) continue;
                list.add(p.immutable());
            }
            return list;
        });
        if (targets.size() > MAX_BLOCKS) throw new ToolException(targets.size() + " blocks to break; at most " + MAX_BLOCKS
                + " per call. Split the box (for example by height).");
        int total = targets.size();
        int dug = 0, skipped = 0;
        String stop = null;
        Set<String> tools = new LinkedHashSet<>();
        List<BlockPos> left = new ArrayList<>(targets);
        while (!left.isEmpty()) {
            if (System.currentTimeMillis() >= deadline) {
                stop = "time ran out; call batch-dig again with the same box to continue";
                break;
            }
            BlockPos next = onClient(() -> nextDig(Minecraft.getInstance(), left));
            left.remove(next);
            String state = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                BlockState s = mc.level.getBlockState(next);
                return s.isAir() || s.getBlock() instanceof LiquidBlock ? null : BlockTools.id(s);
            });
            if (state == null) {
                skipped++;
                continue;
            }
            String danger = onClient(() -> danger(Minecraft.getInstance(), next, left));
            if (danger != null) {
                stop = "at " + BlockTools.at(next) + ": " + danger;
                break;
            }
            String err = reachAndSee(List.of(new Look(next, null)), Set.of(), deadline);
            if (err == null && autoTool) {
                String tool = onClient(() -> bestTool(Minecraft.getInstance(), next));
                if (tool != null) {
                    tools.add(tool);
                    sleep(100);
                }
            }
            if (err == null) err = BlockTools.breakBlock(next);
            if (err != null) {
                stop = "at " + BlockTools.at(next) + " (" + state + "): " + err;
                break;
            }
            dug++;
            if (interval > 0 && !left.isEmpty()) sleep(interval);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Broke ").append(dug).append(" of ").append(total).append(" block(s)");
        if (skipped > 0) sb.append(" (").append(skipped).append(" were already gone)");
        sb.append(".\n");
        sb.append(stop == null ? "Done.\n" : "Stopped " + stop + "\n");
        if (!tools.isEmpty()) sb.append("Switched to: ").append(String.join(", ", tools)).append('\n');
        if (pickup && dug > 0 && System.currentTimeMillis() < deadline) {
            int radius = (int) Math.min(24, Math.max(8, Math.sqrt(b[0].distSqr(b[1])) / 2 + 4));
            MoveTools.Collected c = MoveTools.collect(radius, null, 64, false, deadline);
            if (!c.failed().isEmpty()) sb.append("Drops not picked up: ").append(String.join("; ", c.failed())).append('\n');
        }
        Map<String, Integer> after = onClient(() -> MoveTools.inventoryCounts(Minecraft.getInstance()));
        sb.append("Inventory gained: ").append(gained(before, after)).append('\n');
        return ToolResult.text(sb + MoveTools.position((double[]) begin[1]) + "\n" + messages(log, (Long) begin[0], tagged));
    }

    /** 下一個要挖的：最高的一層裡離玩家最近的。 */
    private static BlockPos nextDig(Minecraft mc, List<BlockPos> left) {
        int top = left.stream().mapToInt(BlockPos::getY).max().orElseThrow();
        Vec3 eye = mc.player.getEyePosition();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : left) {
            if (p.getY() != top) continue;
            double d = Vec3.atCenterOf(p).distanceToSqr(eye);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** 挖掉會讓岩漿流出來、或讓上面的沙／礫石掉下來時回傳原因。 */
    private static String danger(Minecraft mc, BlockPos p, List<BlockPos> left) {
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (mc.level.getFluidState(n).is(FluidTags.LAVA)) return "lava at " + BlockTools.at(n) + " would flow in; not digging";
        }
        BlockState above = mc.level.getBlockState(p.above());
        if (above.getBlock() instanceof FallingBlock && !left.contains(p.above())) {
            return BlockTools.id(above) + " above it would fall; dig it first or include it in the box";
        }
        return null;
    }

    /** 拿出挖這個方塊最快的工具（換到目前選的快捷欄格）；換了的話回傳工具 id。需在 client 執行緒呼叫。 */
    static String bestTool(Minecraft mc, BlockPos pos) throws ToolException {
        BlockState state = mc.level.getBlockState(pos);
        Inventory inv = mc.player.getInventory();
        int bestSlot = -1;
        double bestScore = score(inv.getSelectedItem(), state);
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty() || i == inv.getSelectedSlot()) continue;
            double sc = score(s, state);
            if (sc > bestScore) {
                bestScore = sc;
                bestSlot = i;
            }
        }
        if (bestSlot < 0) return null;
        String id = Items.id(inv.getItem(bestSlot));
        ItemTools.equipToHand(mc, bestSlot);
        return id;
    }

    /** 工具分數：能掉東西的優先，再比挖掘速度；快壞的工具不用。 */
    static double score(ItemStack s, BlockState state) {
        if (!s.isEmpty() && s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= 1) return -1;
        boolean drops = !state.requiresCorrectToolForDrops() || (!s.isEmpty() && s.isCorrectToolForDrops(state));
        float speed = s.isEmpty() ? 1f : s.getDestroySpeed(state);
        return (drops ? 1000 : 0) + speed;
    }

    // ---- batch-place ----

    private ToolResult batchPlace(Args a) throws Exception {
        List<String> posArgs = a.optStringList("positions");
        boolean hasBox = a.has("x1") || a.has("y1") || a.has("z1") || a.has("x2") || a.has("y2") || a.has("z2");
        if ((posArgs == null) == !hasBox) throw new ToolException("Give either positions or the box corners x1/y1/z1/x2/y2/z2.");
        List<BlockPos> targets = new ArrayList<>();
        if (posArgs != null) {
            for (String s : posArgs) {
                String[] parts = s.trim().split("[\\s,]+");
                if (parts.length != 3) throw new ToolException("Position \"" + s + "\" is not \"x y z\".");
                try {
                    targets.add(new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])));
                } catch (NumberFormatException e) {
                    throw new ToolException("Position \"" + s + "\" is not \"x y z\" in whole numbers.");
                }
            }
        } else {
            BlockPos[] b = box(a);
            for (BlockPos p : BlockPos.betweenClosed(b[0], b[1])) targets.add(p.immutable());
        }
        targets = new ArrayList<>(new LinkedHashSet<>(targets));
        if (targets.isEmpty()) throw new ToolException("No positions given.");
        if (targets.size() > MAX_BLOCKS) throw new ToolException(targets.size() + " positions; at most " + MAX_BLOCKS + " per call.");
        String item = a.optString("item", null);
        boolean air = a.optBool("airPlace", true);
        long interval = a.optLong("intervalMs", DEFAULT_INTERVAL, 0, 2000);
        long deadline = System.currentTimeMillis() + a.optLong("timeoutMs", 120_000, 1000, 600_000);
        boolean tagged = tagged(a);
        Object[] begin = beginMove();
        String itemId = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (item != null) ItemTools.equipToHand(mc, ItemTools.findItem(mc, item));
            ItemStack held = mc.player.getMainHandItem();
            if (held.isEmpty()) throw new ToolException("The player holds nothing; pass item.");
            if (!(held.getItem() instanceof BlockItem)) throw new ToolException("The held " + Items.id(held) + " is not a block.");
            return Items.id(held);
        });
        String blockId = onClient(() -> BlockTools.id(((BlockItem) Minecraft.getInstance().player.getMainHandItem().getItem()).getBlock().defaultBlockState()));
        Set<BlockPos> left = new LinkedHashSet<>(targets);
        int placed = 0, already = 0;
        String stop = null;
        while (!left.isEmpty()) {
            if (System.currentTimeMillis() >= deadline) {
                stop = "time ran out; call batch-place again with the same positions to continue";
                break;
            }
            Object[] pick = onClient(() -> nextPlace(Minecraft.getInstance(), left, blockId, air));
            @SuppressWarnings("unchecked")
            List<BlockPos> done = (List<BlockPos>) pick[1];
            already += done.size();
            done.forEach(left::remove);
            if (left.isEmpty()) break;
            BlockPos next = (BlockPos) pick[0];
            if (next == null) {
                stop = "no remaining position has a block next to it to place against (" + left.size() + " left, e.g. "
                        + BlockTools.at(left.iterator().next()) + ")";
                break;
            }
            String occupied = onClient(() -> {
                BlockState s = Minecraft.getInstance().level.getBlockState(next);
                return s.canBeReplaced() ? null : BlockTools.id(s);
            });
            if (occupied != null) {
                stop = "at " + BlockTools.at(next) + ": occupied by " + occupied + " (dig it first, e.g. with batch-dig)";
                break;
            }
            String err = refill(itemId);
            if (err == null) {
                List<Look> supports = air ? List.of(Look.reachOnly(next)) : onClient(() -> supports(Minecraft.getInstance(), next));
                err = reachAndSee(supports, left, deadline);
            }
            if (err == null && onClient(() -> playerInside(Minecraft.getInstance(), next))) err = stepAside(left, deadline);
            BlockTools.Placed result = null;
            if (err == null) {
                try {
                    result = BlockTools.placeHeld(next, null, air, 300, log);
                    if (!result.ok()) err = result.text();
                } catch (ToolException e) {
                    err = e.getMessage();
                }
            }
            if (err != null) {
                stop = "at " + BlockTools.at(next) + ": " + err;
                break;
            }
            placed++;
            left.remove(next);
            if (interval > 0 && !left.isEmpty()) sleep(interval);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Placed ").append(placed).append(" of ").append(targets.size()).append(' ').append(blockId);
        if (already > 0) sb.append(" (").append(already).append(" already there)");
        sb.append(".\n");
        sb.append(stop == null ? "Done.\n" : "Stopped " + stop + "\n");
        int remaining = onClient(() -> MoveTools.inventoryCounts(Minecraft.getInstance()).getOrDefault(itemId, 0));
        sb.append(itemId).append(" left in the inventory: ").append(remaining).append('\n');
        return ToolResult.text(sb + MoveTools.position((double[]) begin[1]) + "\n" + messages(log, (Long) begin[0], tagged));
    }

    /**
     * 下一個要放的位置：已經是目標方塊的先排除（放在回傳的第二個元素），其餘挑旁邊已有方塊可貼的，最低優先、再來最近。
     */
    private static Object[] nextPlace(Minecraft mc, Set<BlockPos> left, String blockId, boolean air) {
        List<BlockPos> done = new ArrayList<>();
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        Vec3 eye = mc.player.getEyePosition();
        for (BlockPos p : left) {
            BlockState s = mc.level.getBlockState(p);
            if (BlockTools.id(s).equals(blockId)) {
                done.add(p);
                continue;
            }
            boolean support = false;
            for (Direction d : Direction.values()) {
                BlockState n = mc.level.getBlockState(p.relative(d));
                if (!n.isAir() && !n.canBeReplaced()) {
                    support = true;
                    break;
                }
            }
            if (!support && !air) continue;
            double score = p.getY() * 10_000.0 + Vec3.atCenterOf(p).distanceToSqr(eye);
            if (score < bestScore) {
                bestScore = score;
                best = p;
            }
        }
        return new Object[] {best, done};
    }

    /** 可以貼著放的相鄰方塊（下面優先）。 */
    static List<Look> supports(Minecraft mc, BlockPos p) {
        List<Look> list = new ArrayList<>();
        for (Direction d : List.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP)) {
            BlockPos n = p.relative(d);
            BlockState s = mc.level.getBlockState(n);
            if (!s.isAir() && !s.canBeReplaced()) list.add(new Look(n, d.getOpposite()));
        }
        return list;
    }

    /** 手上的方塊用完時從背包補上同一種；沒有了回傳原因。 */
    private static String refill(String itemId) throws Exception {
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (Items.id(mc.player.getMainHandItem()).equals(itemId)) return null;
            Inventory inv = mc.player.getInventory();
            for (int i = 0; i < 36; i++) {
                if (Items.id(inv.getItem(i)).equals(itemId) && !inv.getItem(i).isEmpty()) {
                    ItemTools.equipToHand(mc, i);
                    return null;
                }
            }
            return "out of " + itemId;
        });
    }

    private static boolean playerInside(Minecraft mc, BlockPos p) {
        return mc.player.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(p));
    }

    /** 玩家站在要放的位置上時，走到附近不在清單裡、站得住的位置。 */
    private static String stepAside(Set<BlockPos> left, long deadline) throws Exception {
        BlockPos spot = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            BlockPos feet = mc.player.blockPosition();
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        BlockPos f = feet.offset(dx, dy, dz);
                        if (left.contains(f) || left.contains(f.above()) || !standable(mc, f)) continue;
                        if (mc.player.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(f))) continue;
                        double d = f.distSqr(feet);
                        if (d < bestD) {
                            bestD = d;
                            best = f;
                        }
                    }
                }
            }
            return best;
        });
        if (spot == null) return "the player stands in the way and there is no free spot nearby to step to";
        MoveTools.walk(spot.getX() + 0.5, spot.getZ() + 0.5, spot.getY(), 0.3, false, MoveTools.Safety.basic(false), true, deadline);
        return null;
    }

    static boolean standable(Minecraft mc, BlockPos f) {
        var level = mc.level;
        for (BlockPos q : new BlockPos[] {f, f.above()}) {
            BlockState s = level.getBlockState(q);
            if (!s.getCollisionShape(level, q).isEmpty() || !s.getFluidState().isEmpty()) return false;
        }
        BlockPos below = f.below();
        BlockState s = level.getBlockState(below);
        var shape = s.getCollisionShape(level, below);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) <= 1.0;
    }

    // ---- inventory-transfer ----

    private ToolResult transfer(Args a) throws Exception {
        boolean take = a.string("direction").equals("take");
        boolean coords = a.has("x") || a.has("y") || a.has("z");
        BlockPos pos = coords ? BlockTools.readPos(a) : null;
        List<String> items = a.optStringList("items");
        Integer count = a.has("count") ? a.integer("count", 1, 100_000) : null;
        if (count != null && (items == null || items.size() != 1)) throw new ToolException("count needs exactly one entry in items.");
        boolean keepOpen = a.optBool("keepOpen", false);
        boolean tagged = tagged(a);
        long deadline = System.currentTimeMillis() + 60_000;
        long cursor = start()[0];
        boolean opened = false;
        if (pos != null) {
            onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                if (openMenu(mc) != null) mc.player.closeContainer();
                else if (mc.gui.screen() != null) mc.gui.setScreen(null);
                return null;
            });
            String err = approach(pos, deadline);
            if (err != null) throw new ToolException(err);
            openContainer(pos);
            opened = true;
        } else if (onClient(() -> containerMenu(Minecraft.getInstance()) == null)) {
            throw new ToolException("No container is open; pass x/y/z of the container, or open it first (interact-block).");
        }
        Map<String, Integer> before = onClient(() -> MoveTools.inventoryCounts(Minecraft.getInstance()));
        List<String> notes = new ArrayList<>();
        List<String> queries = items == null ? java.util.Collections.singletonList(null) : items;
        for (String q : queries) {
            String note = onClient(() -> move(Minecraft.getInstance(), take, q, count, items == null));
            if (note != null) notes.add(note);
            sleep(100);
        }
        sleep(300);
        Map<String, Integer> after = onClient(() -> MoveTools.inventoryCounts(Minecraft.getInstance()));
        StringBuilder sb = new StringBuilder();
        if (take) sb.append("Took: ").append(gained(before, after)).append('\n');
        else sb.append("Stored: ").append(gained(after, before)).append('\n');
        for (String n : notes) sb.append(n).append('\n');
        if (opened && !keepOpen) {
            onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                if (openMenu(mc) != null) mc.player.closeContainer();
                return null;
            });
            sb.append("Closed the container.\n");
        } else {
            sb.append(onClient(() -> describeWindow(Minecraft.getInstance(), tagged)));
        }
        return ToolResult.text(sb + messages(log, cursor, tagged));
    }

    /** 右鍵打開容器並等視窗出現。不在 client 執行緒呼叫。 */
    private static void openContainer(BlockPos pos) throws Exception {
        BlockHitResult hit = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            BlockState s = BlockTools.loadedState(mc, pos);
            BlockTools.checkReach(mc, pos, BlockTools.id(s) + " at " + BlockTools.at(pos));
            BlockHitResult h = BlockTools.aim(mc, pos, null);
            BlockTools.lookAt(mc, h.getLocation());
            return h;
        });
        sleep(150);
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            return null;
        });
        for (int i = 0; i < 20; i++) {
            sleep(100);
            if (onClient(() -> containerMenu(Minecraft.getInstance()) != null)) {
                sleep(200); // 等伺服器把內容送來
                return;
            }
        }
        String name = onClient(() -> BlockTools.id(Minecraft.getInstance().level.getBlockState(pos)));
        throw new ToolException("No window opened after right-clicking " + name + " at " + BlockTools.at(pos)
                + " (not a container, locked, or refused by a protection plugin?).");
    }

    private static AbstractContainerMenu containerMenu(Minecraft mc) {
        AbstractContainerMenu m = openMenu(mc);
        return m == null || m == mc.player.inventoryMenu ? null : m;
    }

    /**
     * 搬一種物品（query 為 null 表示全部）。take 從容器到背包，store 反過來；count 不為 null 時剛好搬這麼多（必要時拆疊）。
     * 回傳要額外說明的事（例如數量不夠、空間不足），沒有時為 null。需在 client 執行緒呼叫。
     */
    private static String move(Minecraft mc, boolean take, String query, Integer count, boolean everything) throws ToolException {
        AbstractContainerMenu menu = containerMenu(mc);
        if (menu == null) throw new ToolException("The container window closed.");
        Inventory inv = mc.player.getInventory();
        List<Slot> from = new ArrayList<>(), to = new ArrayList<>();
        for (Slot s : menu.slots) {
            boolean player = s.container == inv;
            if (player && s.getContainerSlot() >= 36) continue;
            boolean source = take != player;
            if (source) {
                // store 全部時不動快捷欄
                if (player && everything && s.getContainerSlot() < 9) continue;
                from.add(s);
            } else {
                to.add(s);
            }
        }
        boolean exact = query != null && from.stream().anyMatch(s -> s.hasItem() && matches(s.getItem(), query, true));
        int wanted = count == null ? Integer.MAX_VALUE : count;
        int remaining = wanted;
        int available = 0;
        var gm = mc.gameMode;
        int id = menu.containerId;
        for (Slot s : from) {
            if (remaining <= 0) break;
            ItemStack st = s.getItem();
            if (st.isEmpty() || (query != null && !matches(st, query, exact))) continue;
            available += st.getCount();
            if (st.getCount() <= remaining) {
                int n = st.getCount();
                gm.handleContainerInput(id, s.index, 0, ContainerInput.QUICK_MOVE, mc.player);
                int moved = n - s.getItem().getCount();
                remaining -= moved;
                if (moved < n) return "Stopped: " + (take ? "the inventory" : "the container") + " is full.";
                continue;
            }
            // 只要一部分：拿起整疊，在目的地逐個右鍵放下，剩下的放回去
            Slot target = null;
            for (Slot t : to) {
                ItemStack ts = t.getItem();
                if (!ts.isEmpty() && ItemStack.isSameItemSameComponents(ts, st) && t.getMaxStackSize(ts) - ts.getCount() >= remaining) {
                    target = t;
                    break;
                }
            }
            if (target == null) for (Slot t : to) if (!t.hasItem() && t.mayPlace(st)) {
                target = t;
                break;
            }
            if (target == null) return "Stopped: no room in " + (take ? "the inventory" : "the container") + " for " + remaining + " " + Items.id(st) + ".";
            gm.handleContainerInput(id, s.index, 0, ContainerInput.PICKUP, mc.player);
            for (int i = 0; i < remaining; i++) gm.handleContainerInput(id, target.index, 1, ContainerInput.PICKUP, mc.player);
            gm.handleContainerInput(id, s.index, 0, ContainerInput.PICKUP, mc.player);
            remaining = 0;
            if (!menu.getCarried().isEmpty()) return "Warning: " + menu.getCarried().getCount() + " " + Items.id(menu.getCarried())
                    + " are still on the cursor (the source slot changed); put them down with click-window.";
        }
        String what = query == null ? "items" : "\"" + query + "\"";
        if (available == 0) return "No " + what + " in " + (take ? "the container" : "the inventory" + (everything ? " (main part; the hotbar is left alone)" : "")) + ".";
        if (count != null && remaining > 0) return "Only " + (wanted - remaining) + " of " + count + " " + what + " were there.";
        return null;
    }

    /** 物品是否符合查詢：id 相同（exact）或 id／自訂名稱包含查詢文字。 */
    private static boolean matches(ItemStack s, String query, boolean exact) {
        String q = query.toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
        String id = Items.id(s).replaceFirst("^minecraft:", "");
        if (exact) return id.equals(q);
        if (id.contains(q)) return true;
        return s.getCustomName() != null && Texts.plain(s.getCustomName()).toLowerCase(Locale.ROOT).contains(q);
    }
}
