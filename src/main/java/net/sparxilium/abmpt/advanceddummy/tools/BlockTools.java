// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.sparxilium.abmpt.advanceddummy.game.Digging;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;
import net.sparxilium.abmpt.advanceddummy.mixin.SignEditScreenAccessor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * 方塊相關工具，名稱與參數沿用 ABMPT-TestDummy。互動都照真人：先轉頭看向目標、照玩家的觸及距離與視線，
 * 再呼叫遊戲本身處理滑鼠點擊的同一套方法。
 */
public final class BlockTools {
    static final String AIR_PLACE_HELP = "Air placement, default true: click the target spot itself instead of the side of a "
            + "neighbouring block. Works without a block to place against and without line of sight (fills water or lava behind a "
            + "wall, floating blocks), only reach is checked. A real player cannot do this; plugins see the clicked block as the "
            + "spot itself and anti-cheat plugins flag it. false = place like a player.";
    static final String MOVE_HINT = "Move closer first with move-to (or run-command tp for long distances).";
    static final com.google.gson.Gson COMPACT = new com.google.gson.GsonBuilder().disableHtmlEscaping().create();
    private static final String[] FACES = {"down", "up", "north", "south", "west", "east"};

    private final MessageLog log;

    public BlockTools(MessageLog log) {
        this.log = log;
    }

    private static Schema pos(Schema s) {
        return s.integer("x", "Block x.", true).integer("y", "Block y.", true).integer("z", "Block z.", true);
    }

    public void register(McpProtocol p) {
        p.register(new Tool("block-info",
                "Describe the block at a position: id, block state properties, sign text, distance from the player's eyes, whether the "
                        + "player can see it and how long digging it would take. Only loaded chunks near the player.",
                withBot(pos(Schema.object())).build(),
                a -> blockInfo(new Args(a))));

        p.register(new Tool("find-blocks",
                "Find the nearest blocks of the given ids around the player (e.g. [\"chest\"], [\"*_sign\"]). Searches loaded chunks only.",
                withBot(Schema.object()
                        .stringArray("blocks", "Block ids; \"*\" matches any text, e.g. \"*_sign\".", true)
                        .integer("maxDistance", "Default 16, max 64.", false)
                        .integer("count", "Default 10, max 100.", false)).build(),
                a -> findBlocks(new Args(a))));

        p.register(new Tool("interact-block",
                "Right-click a block (open a chest or plugin GUI, press a button, flip a lever, click a shop sign...). The player turns "
                        + "toward it first; reach and line of sight are checked like for a real player (it does not walk there by itself: use move-to or "
                        + "run-command tp first). Returns the block afterwards, any window or sign editor it opened, and the messages received.",
                formatParam(withBot(pos(Schema.object())
                        .enumeration("face", "Clicked face. Default: the face toward the player.", false, FACES)
                        .bool("sneak", "Sneak while clicking (shift-right-click). Default false.", false)
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> interact(new Args(a))));

        p.register(new Tool("dig-block",
                "Break a block like a player holding the left button (takes the normal digging time; instant in creative). Reports "
                        + "whether it is really gone afterwards, so a protection plugin restoring it shows as \"Not broken\", plus the "
                        + "messages received.",
                formatParam(withBot(pos(Schema.object())
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> dig(new Args(a))));

        p.register(new Tool("place-block",
                "Place the held block (or \"item\", moved to the hand first) at a position. By default by air placement: clicks the "
                        + "spot itself, so no neighbouring block or line of sight is needed, only reach (see airPlace). With airPlace false "
                        + "or against, it places against a neighbouring solid block like a player. Reports whether the server kept it "
                        + "(a protection plugin refusing shows as \"Not placed\") and the messages received.",
                formatParam(withBot(pos(Schema.object())
                        .string("item", "Item id or part of its custom name to hold first.", false)
                        .enumeration("against", "Direction of the block to place against, seen from the target (turns airPlace off). "
                                + "Default: first solid neighbour, below first.", false, FACES)
                        .bool("airPlace", AIR_PLACE_HELP, false)
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> place(new Args(a))));

        p.register(new Tool("place-entity",
                "Use the held entity item (boat, minecart, armor stand, spawn egg, end crystal, item frame...) on a block face, like "
                        + "right-clicking the block with it. Returns the entity that appeared and the messages received.",
                formatParam(withBot(pos(Schema.object())
                        .enumeration("face", "Face of the block to use it on. Default up.", false, FACES)
                        .string("item", "Item id or part of its custom name to hold first.", false)
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> placeEntity(new Args(a))));

        p.register(new Tool("edit-sign",
                "Write sign text the way a player does, in the game's sign editor. With x/y/z the sign is right-clicked first to open "
                        + "the editor (skipped if its editor is already open, e.g. after place-block); the server only accepts the text "
                        + "while its editor is open. Without x/y/z answers the editor that is open now, e.g. a plugin's sign input GUI.",
                formatParam(withBot(Schema.object()
                        .integer("x", "Sign x.", false).integer("y", "Sign y.", false).integer("z", "Sign z.", false)
                        .stringArray("lines", "Up to 4 lines of plain text (max 45 characters each).", true)
                        .bool("back", "Expect the back side. The editor opens for the side the player faces; stand behind the sign to "
                                + "edit the back.", false)
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> editSign(new Args(a))));
    }

    // ---- 共用 ----

    static BlockPos readPos(Args a) throws ToolException {
        return new BlockPos(a.integer("x", -30_000_000, 30_000_000), a.integer("y", -2048, 2048), a.integer("z", -30_000_000, 30_000_000));
    }

    static String at(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    static BlockState loadedState(Minecraft mc, BlockPos pos) throws ToolException {
        if (!mc.level.hasChunkAt(pos)) throw new ToolException("The block at " + at(pos) + " is not loaded (too far from the player). " + MOVE_HINT);
        return mc.level.getBlockState(pos);
    }

    static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /** 眼睛到方塊外框最近點的距離。 */
    static double distance(Minecraft mc, BlockPos pos) {
        return Math.sqrt(new AABB(pos).distanceToSqr(mc.player.getEyePosition()));
    }

    static void checkReach(Minecraft mc, BlockPos pos, String what) throws ToolException {
        if (!mc.player.isWithinBlockInteractionRange(pos, 0)) {
            throw new ToolException(String.format(Locale.ROOT, "Out of reach: %s is %.2f blocks from the eyes (reach %.1f). %s",
                    what, distance(mc, pos), mc.player.blockInteractionRange(), MOVE_HINT));
        }
    }

    static Direction faceToward(Minecraft mc, BlockPos pos) {
        return Direction.getApproximateNearest(mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
    }

    static Direction face(String name) throws ToolException {
        Direction d = Direction.byName(name);
        if (d == null) throw new ToolException("Unknown face: " + name);
        return d;
    }

    /**
     * 要點擊的位置：指定面時瞄準該面中心，否則瞄準方塊中心。以射線檢查視線（伺服器也會檢查），被其他方塊擋住時回報。
     * 需在 client 執行緒呼叫。
     */
    static BlockHitResult aim(Minecraft mc, BlockPos pos, Direction face) throws ToolException {
        Vec3 target = face != null
                ? Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5)
                : Vec3.atCenterOf(pos);
        Vec3 eye = mc.player.getEyePosition();
        if (face != null && !facesEye(pos, face, eye)) {
            throw new ToolException("The " + face.getName() + " side of " + id(mc.level.getBlockState(pos)) + " at " + at(pos)
                    + " faces away from the player (it cannot be seen from here).");
        }
        Vec3 end = target.add(target.subtract(eye).normalize().scale(0.01));
        BlockHitResult ray = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (ray.getType() == HitResult.Type.BLOCK && !ray.getBlockPos().equals(pos)) {
            BlockPos b = ray.getBlockPos();
            throw new ToolException("Line of sight blocked by " + id(mc.level.getBlockState(b)) + " at " + at(b)
                    + ". Move (tp) to a spot with a clear view.");
        }
        if (ray.getType() == HitResult.Type.BLOCK && (face == null || ray.getDirection() == face)) return ray;
        Direction d = face != null ? face : faceToward(mc, pos);
        Vec3 hit = Vec3.atCenterOf(pos).add(d.getStepX() * 0.5, d.getStepY() * 0.5, d.getStepZ() * 0.5);
        return new BlockHitResult(hit, d, pos, false);
    }

    /** 眼睛在 pos 的 face 那一面的外側（真人只看得到朝向自己的面）。 */
    static boolean facesEye(BlockPos pos, Direction face, Vec3 eye) {
        Vec3 c = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        return (eye.x - c.x) * face.getStepX() + (eye.y - c.y) * face.getStepY() + (eye.z - c.z) * face.getStepZ() > 0.001;
    }

    /**
     * 瞄準方塊：先瞄中心，視線被擋時改瞄看得到的面（離眼睛近的面優先）。都看不到時丟出第一個錯誤。需在 client 執行緒呼叫。
     */
    static BlockHitResult aimAny(Minecraft mc, BlockPos pos) throws ToolException {
        try {
            return aim(mc, pos, null);
        } catch (ToolException first) {
            Vec3 eye = mc.player.getEyePosition();
            List<Direction> faces = new ArrayList<>(List.of(Direction.values()));
            faces.sort(Comparator.comparingDouble(d -> Vec3.atCenterOf(pos)
                    .add(d.getStepX() * 0.5, d.getStepY() * 0.5, d.getStepZ() * 0.5).distanceToSqr(eye)));
            for (Direction d : faces) {
                try {
                    return aim(mc, pos, d);
                } catch (ToolException ignored) {
                    // 試下一面
                }
            }
            throw first;
        }
    }

    /** 從 eye 看得到 pos 的某一面（射線先碰到的就是這個方塊）。 */
    static boolean visibleFrom(Minecraft mc, Vec3 eye, BlockPos pos) {
        for (Direction d : Direction.values()) {
            Vec3 face = Vec3.atCenterOf(pos).add(d.getStepX() * 0.49, d.getStepY() * 0.49, d.getStepZ() * 0.49);
            BlockHitResult ray = mc.level.clip(new ClipContext(eye, face, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            if (ray.getType() == HitResult.Type.MISS || ray.getBlockPos().equals(pos)) return true;
        }
        return false;
    }

    static boolean visible(Minecraft mc, BlockPos pos) {
        Vec3 eye = mc.player.getEyePosition();
        BlockHitResult ray = mc.level.clip(new ClipContext(eye, Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return ray.getType() == HitResult.Type.MISS || ray.getBlockPos().equals(pos);
    }

    /** 轉向指定座標（Minecraft 的 yaw／pitch）。需在 client 執行緒呼叫。 */
    static void lookAt(Minecraft mc, Vec3 target) {
        Vec3 d = target.subtract(mc.player.getEyePosition());
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, horizontal));
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.setYHeadRot(yaw);
    }

    static JsonObject signText(Minecraft mc, BlockPos pos, boolean tagged) {
        if (!(mc.level.getBlockEntity(pos) instanceof SignBlockEntity sign)) return null;
        JsonObject o = new JsonObject();
        o.add("front", lines(sign.getText(SignTextSlot.FRONT).getMessages(false), tagged));
        List<Component> back = sign.getText(SignTextSlot.BACK).getMessages(false);
        if (back.stream().anyMatch(c -> !c.getString().isEmpty())) o.add("back", lines(back, tagged));
        return o;
    }

    private static JsonArray lines(List<Component> lines, boolean tagged) {
        JsonArray arr = new JsonArray();
        for (Component c : lines) arr.add(Texts.render(c, tagged));
        return arr;
    }

    /** 以目前手上的工具挖掉需要的毫秒數；挖不掉時為 null。 */
    static Long digTimeMs(Minecraft mc, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) return null;
        if (mc.player.isCreative()) return 0L;
        float progress = state.getDestroyProgress(mc.player, mc.level, pos);
        if (progress <= 0) return null;
        if (progress >= 1) return 0L;
        return (long) Math.ceil(1.0 / progress) * 50L;
    }

    /** 方塊狀態的文字，例如 {@code minecraft:oak_stairs[facing=north,half=bottom]}。 */
    static String stateString(BlockState state) {
        List<String> props = new ArrayList<>();
        state.getValues().forEach(v -> props.add(v.property().getName() + "=" + v.valueName()));
        return id(state) + (props.isEmpty() ? "" : "[" + String.join(",", props) + "]");
    }

    static JsonObject describe(Minecraft mc, BlockPos pos, boolean tagged) {
        BlockState state = mc.level.getBlockState(pos);
        JsonObject o = new JsonObject();
        o.addProperty("name", id(state));
        JsonObject position = new JsonObject();
        position.addProperty("x", pos.getX());
        position.addProperty("y", pos.getY());
        position.addProperty("z", pos.getZ());
        o.add("position", position);
        JsonObject props = new JsonObject();
        state.getValues().forEach(v -> props.addProperty(v.property().getName(), v.valueName()));
        o.add("properties", props);
        o.addProperty("distance", round(distance(mc, pos)));
        o.addProperty("visible", visible(mc, pos));
        Long dig = digTimeMs(mc, pos, state);
        if (dig == null) o.add("digTimeMs", com.google.gson.JsonNull.INSTANCE);
        else o.addProperty("digTimeMs", dig);
        JsonObject sign = signText(mc, pos, tagged);
        if (sign != null) o.add("sign", sign);
        return o;
    }

    static void releaseSneak() throws Exception {
        onClient(() -> {
            Minecraft.getInstance().options.keyShift.setDown(false);
            return null;
        });
    }

    // ---- 工具 ----

    private ToolResult blockInfo(Args a) throws Exception {
        BlockPos pos = readPos(a);
        return json(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            loadedState(mc, pos);
            return describe(mc, pos, false);
        }));
    }

    static Pattern wildcard(String p) {
        String q = p.toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
        StringBuilder re = new StringBuilder("^");
        for (char c : q.toCharArray()) re.append(c == '*' ? ".*" : Pattern.quote(String.valueOf(c)));
        return Pattern.compile(re.append('$').toString());
    }

    private ToolResult findBlocks(Args a) throws Exception {
        List<String> patterns = a.optStringList("blocks");
        if (patterns == null || patterns.isEmpty()) throw new ToolException("blocks is required");
        if (patterns.size() > 20) throw new ToolException("At most 20 block ids.");
        int max = (int) a.optLong("maxDistance", 16, 1, 64);
        int count = (int) a.optLong("count", 10, 1, 100);
        List<Pattern> res = new ArrayList<>();
        for (String s : patterns) res.add(wildcard(s));
        Set<net.minecraft.world.level.block.Block> blocks = new HashSet<>();
        for (var b : BuiltInRegistries.BLOCK) {
            String name = BuiltInRegistries.BLOCK.getKey(b).getPath();
            if (res.stream().anyMatch(r -> r.matcher(name).matches())) blocks.add(b);
        }
        if (blocks.isEmpty()) throw new ToolException("No block id matches " + patterns + ".");
        Predicate<BlockState> match = s -> blocks.contains(s.getBlock());
        return json(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            Vec3 eye = mc.player.getEyePosition();
            BlockPos center = BlockPos.containing(eye);
            record Found(BlockPos pos, double dist) {}
            List<Found> found = new ArrayList<>();
            int minSx = SectionPos.blockToSectionCoord(center.getX() - max), maxSx = SectionPos.blockToSectionCoord(center.getX() + max);
            int minSz = SectionPos.blockToSectionCoord(center.getZ() - max), maxSz = SectionPos.blockToSectionCoord(center.getZ() + max);
            int minY = center.getY() - max, maxY = center.getY() + max;
            for (int sx = minSx; sx <= maxSx; sx++) {
                for (int sz = minSz; sz <= maxSz; sz++) {
                    if (!mc.level.hasChunk(sx, sz)) continue;
                    LevelChunk chunk = mc.level.getChunk(sx, sz);
                    LevelChunkSection[] sections = chunk.getSections();
                    for (int i = 0; i < sections.length; i++) {
                        LevelChunkSection section = sections[i];
                        if (section.hasOnlyAir() || !section.getStates().maybeHas(match)) continue;
                        int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                        if (baseY + 15 < minY || baseY > maxY) continue;
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                for (int x = 0; x < 16; x++) {
                                    if (!match.test(section.getBlockState(x, y, z))) continue;
                                    BlockPos p = new BlockPos(SectionPos.sectionToBlockCoord(sx) + x, baseY + y, SectionPos.sectionToBlockCoord(sz) + z);
                                    double d = Math.sqrt(new AABB(p).distanceToSqr(eye));
                                    if (d <= max) found.add(new Found(p, d));
                                }
                            }
                        }
                    }
                }
            }
            found.sort(Comparator.comparingDouble(Found::dist));
            JsonArray arr = new JsonArray();
            for (Found f : found.subList(0, Math.min(count, found.size()))) {
                JsonObject o = new JsonObject();
                o.addProperty("name", id(mc.level.getBlockState(f.pos)));
                o.addProperty("x", f.pos.getX());
                o.addProperty("y", f.pos.getY());
                o.addProperty("z", f.pos.getZ());
                o.addProperty("distance", round(f.dist));
                JsonObject sign = signText(mc, f.pos, false);
                if (sign != null) o.add("sign", sign);
                arr.add(o);
            }
            return arr;
        }));
    }

    private ToolResult interact(Args a) throws Exception {
        BlockPos pos = readPos(a);
        String faceName = a.optString("face", null);
        boolean sneak = a.optBool("sneak", false);
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);
        Object[] prep = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            BlockState state = loadedState(mc, pos);
            if (state.isAir()) throw new ToolException("There is no block at " + at(pos) + " (air).");
            checkReach(mc, pos, id(state) + " at " + at(pos));
            BlockHitResult hit = aim(mc, pos, faceName != null ? face(faceName) : null);
            lookAt(mc, hit.getLocation());
            if (sneak) mc.options.keyShift.setDown(true);
            return new Object[] {hit, WindowSnapshot.take(mc)};
        });
        BlockHitResult hit = (BlockHitResult) prep[0];
        WindowSnapshot before = (WindowSnapshot) prep[1];
        long cursor;
        try {
            // 等客戶端在下一個 tick 把朝向（與蹲下）送給伺服器，再按右鍵
            sleep(150);
            cursor = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                long c = log.lastId();
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                return c;
            });
            sleep(settle);
        } finally {
            if (sneak) releaseSneak();
        }
        String after = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            String opened;
            if (mc.gui.screen() instanceof AbstractSignEditScreen s && s != before.screen()) {
                SignEditScreenAccessor acc = (SignEditScreenAccessor) s;
                opened = "\nsign editor opened at " + at(acc.advanceddummy$sign().getBlockPos()) + " ("
                        + (acc.advanceddummy$slot() == SignTextSlot.FRONT ? "front" : "back") + "); use edit-sign.";
            } else {
                opened = before.changes(mc, tagged);
            }
            return "block now: " + COMPACT.toJson(describe(mc, pos, tagged)) + opened;
        });
        return ToolResult.text("Right-clicked " + at(pos) + " (face " + hit.getDirection().getName() + "). cursor=" + cursor + "\n"
                + after + "\n" + messages(log, cursor, tagged));
    }

    private ToolResult dig(Args a) throws Exception {
        BlockPos pos = readPos(a);
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);
        Object[] r = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            BlockState state = loadedState(mc, pos);
            if (state.isAir()) throw new ToolException("There is no block at " + at(pos) + ".");
            checkReach(mc, pos, id(state) + " at " + at(pos));
            Long time = digTimeMs(mc, pos, state);
            if (time == null) throw new ToolException(id(state) + " cannot be broken (unbreakable, or the game mode does not allow it).");
            BlockHitResult hit = aim(mc, pos, null);
            lookAt(mc, hit.getLocation());
            return new Object[] {hit, time, id(state)};
        });
        BlockHitResult hit = (BlockHitResult) r[0];
        long time = (Long) r[1];
        String name = (String) r[2];
        sleep(150);
        Object[] started = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long c = log.lastId();
            return new Object[] {c, Digging.start(mc, pos, hit.getDirection(), time + 5000)};
        });
        long cursor = (Long) started[0];
        @SuppressWarnings("unchecked")
        CompletableFuture<Boolean> done = (CompletableFuture<Boolean>) started[1];
        String error = "";
        try {
            if (!done.get(time + 10_000, TimeUnit.MILLISECONDS)) error = " (digging timed out)";
        } catch (java.util.concurrent.TimeoutException e) {
            onClient(() -> {
                Digging.cancel(Minecraft.getInstance());
                return null;
            });
            error = " (digging timed out)";
        }
        sleep(settle);
        String after = onClient(() -> id(Minecraft.getInstance().level.getBlockState(pos)));
        boolean broken = !after.equals(name);
        return ToolResult.text((broken
                ? "Broken: " + name + " -> " + after + " at " + at(pos) + " after " + time + " ms."
                : "Not broken: " + name + " at " + at(pos) + " is still there" + error + " (cancelled by the server or a plugin?).")
                + " cursor=" + cursor + "\n" + messages(log, cursor, tagged));
    }

    /** 擋住放置位置的實體（玩家自己、生物、盔甲座……）；沒有時回傳 null。 */
    private static String entityInTheWay(Minecraft mc, BlockPos pos) {
        for (Entity e : mc.level.getEntities((Entity) null, new AABB(pos), e -> e.isAlive() && !e.isSpectator() && e.blocksBuilding)) {
            return e == mc.player ? "the player itself (step aside)"
                    : BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + " \"" + Texts.plain(e.getName()) + "\"";
        }
        return null;
    }

    /** 放置失敗的原因：用遊戲本身的判斷結果、擋路的實體與伺服器訊息推斷。 */
    private static String placeFailure(Minecraft mc, BlockPos pos, net.minecraft.world.InteractionResult result, boolean noMessages) {
        String blocker = entityInTheWay(mc, pos);
        if (blocker != null) return blocker + " moved into the spot.";
        if (result instanceof net.minecraft.world.InteractionResult.Success) {
            return "the client placed it but the server undid it: a protection plugin, spawn protection, a region or anti-cheat"
                    + (noMessages ? " refused without a message." : " refused; see the messages below.");
        }
        if (result instanceof net.minecraft.world.InteractionResult.Fail) {
            return "the game refused the placement: the block cannot stay here (it needs support or a different surface) or the "
                    + "position is outside the world / build height.";
        }
        return "nothing happened (" + result.getClass().getSimpleName() + "): the block placed against may take the click itself "
                + "(use another side with against), or the item cannot be placed this way.";
    }

    /**
     * 用手上的東西挖掉一個方塊（給 batch-dig 用，花草、火把這類沒有碰撞箱的也挖）；方塊變成別的（通常是空氣）才算成功。
     * 成功回傳 null，否則回傳原因。不在 client 執行緒呼叫。
     */
    static String breakBlock(BlockPos pos) throws Exception {
        Object[] r;
        try {
            r = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                BlockState state = loadedState(mc, pos);
                if (state.isAir() || (state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) return null;
                checkReach(mc, pos, id(state) + " at " + at(pos));
                Long time = digTimeMs(mc, pos, state);
                if (time == null) throw new ToolException(id(state) + " at " + at(pos) + " cannot be broken (unbreakable, or the game mode does not allow it).");
                BlockHitResult hit = aimAny(mc, pos);
                lookAt(mc, hit.getLocation());
                return new Object[] {hit, time, state.getBlock()};
            });
        } catch (ToolException e) {
            return e.getMessage();
        }
        if (r == null) return null;
        BlockHitResult hit = (BlockHitResult) r[0];
        long time = (Long) r[1];
        sleep(100);
        CompletableFuture<Boolean> done = onClient(() -> Digging.start(Minecraft.getInstance(), pos, hit.getDirection(), time + 5000));
        try {
            done.get(time + 10_000, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            onClient(() -> {
                Digging.cancel(Minecraft.getInstance());
                return null;
            });
        }
        // 等伺服器確認（被保護插件擋下時方塊會被放回來）
        sleep(300);
        String now = onClient(() -> {
            BlockState st = Minecraft.getInstance().level.getBlockState(pos);
            return st.getBlock() == r[2] ? id(st) : null;
        });
        return now == null ? null : now + " at " + at(pos) + " was not broken (the server or a protection plugin refused?)";
    }

    /** 挖掉一個方塊（給 move-to 挖路用）；成功回傳 null，否則回傳原因。不在 client 執行緒呼叫。 */
    static String digInPath(BlockPos pos) throws Exception {
        Object[] r;
        try {
            r = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                BlockState state = loadedState(mc, pos);
                if (state.isAir() || state.getCollisionShape(mc.level, pos).isEmpty()) return null;
                checkReach(mc, pos, id(state) + " at " + at(pos));
                Long time = digTimeMs(mc, pos, state);
                if (time == null) throw new ToolException(id(state) + " at " + at(pos) + " cannot be broken.");
                BlockHitResult hit = aim(mc, pos, null);
                lookAt(mc, hit.getLocation());
                return new Object[] {hit, time, id(state)};
            });
        } catch (ToolException e) {
            return e.getMessage();
        }
        if (r == null) return null;
        BlockHitResult hit = (BlockHitResult) r[0];
        long time = (Long) r[1];
        sleep(100);
        CompletableFuture<Boolean> done = onClient(() -> Digging.start(Minecraft.getInstance(), pos, hit.getDirection(), time + 5000));
        try {
            done.get(time + 10_000, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            onClient(() -> {
                Digging.cancel(Minecraft.getInstance());
                return null;
            });
        }
        sleep(250);
        boolean gone = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            return mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
        });
        return gone ? null : r[2] + " at " + at(pos) + " was not broken (the server or a protection plugin refused?)";
    }

    /**
     * 像右鍵一樣打開或關上門／柵欄門（給 move-to 用）；已經是想要的狀態時不動。成功回傳 null，否則回傳原因。
     * 不在 client 執行緒呼叫。
     */
    static String toggleOpenable(BlockPos pos, boolean open) throws Exception {
        BlockHitResult hit;
        try {
            hit = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                BlockState state = loadedState(mc, pos);
                if (!net.sparxilium.abmpt.advanceddummy.game.PathFinder.isOpenable(state)) return null;
                if (net.sparxilium.abmpt.advanceddummy.game.PathFinder.isOpen(state) == open) return null;
                checkReach(mc, pos, id(state) + " at " + at(pos));
                // 門的上下兩半都能開關：先試下半，視線被擋（常是被自己的上半擋住）再試上半
                ToolException first = null;
                for (BlockPos target : state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                        ? List.of(pos, pos.above()) : List.of(pos)) {
                    try {
                        BlockHitResult h = aim(mc, target, null);
                        lookAt(mc, h.getLocation());
                        return h;
                    } catch (ToolException e) {
                        if (first == null) first = e;
                    }
                }
                throw first;
            });
        } catch (ToolException e) {
            return e.getMessage();
        }
        if (hit == null) return null;
        sleep(100);
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            return null;
        });
        // 客戶端會先預測門已打開；等伺服器確認（被保護插件擋下時會改回來）再判斷
        sleep(300);
        for (int i = 0; i < 6; i++) {
            sleep(100);
            boolean done = onClient(() -> net.sparxilium.abmpt.advanceddummy.game.PathFinder.isOpen(
                    Minecraft.getInstance().level.getBlockState(pos)) == open);
            if (done) return null;
        }
        String name = onClient(() -> id(Minecraft.getInstance().level.getBlockState(pos)));
        return "the " + name + " at " + at(pos) + " did not " + (open ? "open" : "close") + " (a protection plugin, or a redstone signal holding it?)";
    }

    private static void holdFirst(String item) throws Exception {
        if (item == null) return;
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            ItemTools.equipToHand(mc, ItemTools.findItem(mc, item));
            return null;
        });
        sleep(150);
    }

    private ToolResult place(Args a) throws Exception {
        BlockPos pos = readPos(a);
        String item = a.optString("item", null);
        String against = a.optString("against", null);
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);
        holdFirst(item);
        Placed p = placeHeld(pos, against, a.optBool("airPlace", true), settle, log);
        return ToolResult.text(p.text() + " cursor=" + p.cursor() + "\n" + messages(log, p.cursor(), tagged));
    }

    /** 放置的結果：是否真的放上去了、說明文字、放之前的訊息游標。 */
    record Placed(boolean ok, String text, long cursor) {}

    /**
     * 把手上的方塊放到 pos（依序試每個可以貼著放的面），等 settle 毫秒後確認伺服器有沒有留下來。
     * 放之前就知道放不了時丟出 ToolException（訊息以 "Not placed:" 開頭）。不在 client 執行緒呼叫。
     */
    static Placed placeHeld(BlockPos pos, String against, long settle, MessageLog log) throws Exception {
        return placeHeld(pos, against, false, settle, log);
    }

    /**
     * air 為 true（隔空放置）時直接點目標那一格本身（空氣、水、岩漿等可取代的格子），不需要旁邊有方塊可貼，也不需要看得到；
     * 只檢查觸及距離。against 有指定時一律照一般方式貼著那一面放。
     */
    static Placed placeHeld(BlockPos pos, String against, boolean air, long settle, MessageLog log) throws Exception {
        Object[] r = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            BlockState target = loadedState(mc, pos);
            if (!target.canBeReplaced()) throw new ToolException("Not placed: the target " + at(pos) + " is occupied by " + id(target)
                    + " (dig it first).");
            if (mc.player.getMainHandItem().isEmpty()) throw new ToolException("The player holds nothing; pass item or use hold-item.");
            if (!(mc.player.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem)) {
                throw new ToolException("Not placed: the held " + Items.id(mc.player.getMainHandItem()) + " is not a block (use use-item "
                        + "or place-entity for other items).");
            }
            if (!mc.player.mayBuild()) throw new ToolException("Not placed: the game mode does not allow building (adventure or spectator).");
            String blocker = entityInTheWay(mc, pos);
            if (blocker != null) throw new ToolException("Not placed: " + blocker + " is in the way at " + at(pos) + ".");
            if (air && against == null) {
                checkReach(mc, pos, at(pos));
                Vec3 center = Vec3.atCenterOf(pos);
                lookAt(mc, center);
                return new Object[] {new BlockHitResult(center, Direction.UP, pos, false), id(target), null, "air"};
            }
            List<Direction> order = against != null ? List.of(face(against))
                    : List.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP);
            // 依序試每個相鄰的實心方塊；摸不到或視線被擋（例如樹葉）就換下一面
            List<String> tried = new ArrayList<>();
            for (Direction d : order) {
                BlockPos ref = pos.relative(d);
                BlockState rs = mc.level.getBlockState(ref);
                if (rs.isAir() || rs.canBeReplaced()) continue;
                try {
                    checkReach(mc, ref, id(rs) + " at " + at(ref));
                    BlockHitResult hit = aim(mc, ref, d.getOpposite());
                    lookAt(mc, hit.getLocation());
                    return new Object[] {hit, id(target), id(rs), d.getName()};
                } catch (ToolException e) {
                    tried.add(d.getName() + ": " + e.getMessage());
                }
            }
            if (!tried.isEmpty()) throw new ToolException("Not placed: no usable side to place against. " + String.join(" ", tried));
            throw new ToolException("Not placed: no solid block next to " + at(pos) + " to place against"
                    + (against != null ? " on the " + against + " side" : "") + ".");
        });
        BlockHitResult hit = (BlockHitResult) r[0];
        sleep(150);
        Object[] used = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long c = log.lastId();
            var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            return new Object[] {c, result};
        });
        long cursor = (Long) used[0];
        var result = (net.minecraft.world.InteractionResult) used[1];
        sleep(settle);
        String after = onClient(() -> id(Minecraft.getInstance().level.getBlockState(pos)));
        boolean placed = !after.equals(r[1]);
        String why = placed ? "" : onClient(() -> placeFailure(Minecraft.getInstance(), pos, result,
                log.query(new MessageLog.Filter(cursor, null, null), 1).entries().isEmpty()));
        return new Placed(placed, placed
                ? (r[2] == null ? "Placed " + after + " at " + at(pos) + " by air placement (clicked the spot itself)."
                        : "Placed " + after + " at " + at(pos) + " against " + r[2] + " (" + r[3] + ").")
                : "Not placed: " + at(pos) + " is still " + after + ". Reason: " + why, cursor);
    }

    private ToolResult placeEntity(Args a) throws Exception {
        BlockPos pos = readPos(a);
        Direction f = face(a.optString("face", "up"));
        String item = a.optString("item", null);
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);
        holdFirst(item);
        Object[] r = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            BlockState state = loadedState(mc, pos);
            checkReach(mc, pos, id(state) + " at " + at(pos));
            if (mc.player.getMainHandItem().isEmpty()) throw new ToolException("The player holds nothing; pass item or use hold-item.");
            BlockHitResult hit = aim(mc, pos, f);
            lookAt(mc, hit.getLocation());
            Set<Integer> ids = new HashSet<>();
            for (Entity e : mc.level.entitiesForRendering()) ids.add(e.getId());
            return new Object[] {hit, ids, Items.id(mc.player.getMainHandItem())};
        });
        BlockHitResult hit = (BlockHitResult) r[0];
        @SuppressWarnings("unchecked")
        Set<Integer> beforeIds = (Set<Integer>) r[1];
        String used = (String) r[2];
        sleep(150);
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long c = log.lastId();
            // 船類物品是對著視線方向使用物品（遊戲自己做射線），其餘照右鍵方塊
            if (used.endsWith("boat") || used.endsWith("raft")) mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            else mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            return c;
        });
        sleep(settle);
        String result = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            Vec3 point = hit.getLocation();
            Entity best = null;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (beforeIds.contains(e.getId()) || e == mc.player) continue;

                if (e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.ExperienceOrb || e instanceof net.minecraft.world.entity.player.Player) continue;
                if (best == null || e.position().distanceTo(point) < best.position().distanceTo(point)) best = e;
            }
            if (best == null || best.position().distanceTo(point) >= 4) {
                return "No entity appeared using " + used + " on the " + f.getName() + " face of " + id(mc.level.getBlockState(pos))
                        + " at " + at(pos) + ".";
            }
            Vec3 p = best.position();
            return String.format(Locale.ROOT, "Placed %s (id %d) at %.2f %.2f %.2f using %s.",
                    BuiltInRegistries.ENTITY_TYPE.getKey(best.getType()).getPath(), best.getId(), p.x, p.y, p.z, used);
        });
        return ToolResult.text(result + " cursor=" + cursor + "\n" + messages(log, cursor, tagged));
    }

    private static boolean signEditorOpen() throws Exception {
        return onClient(() -> Minecraft.getInstance().gui.screen() instanceof AbstractSignEditScreen);
    }

    private ToolResult editSign(Args a) throws Exception {
        int given = (a.has("x") ? 1 : 0) + (a.has("y") ? 1 : 0) + (a.has("z") ? 1 : 0);
        if (given != 0 && given != 3) throw new ToolException("Pass x, y and z together, or none of them.");
        List<String> lines = a.optStringList("lines");
        if (lines == null || lines.isEmpty() || lines.size() > 4) throw new ToolException("lines must have 1 to 4 entries.");
        for (String l : lines) if (l.length() > 45) throw new ToolException("Each line can have at most 45 characters.");
        Boolean back = a.has("back") ? a.optBool("back", false) : null;
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);

        if (given == 3) {
            BlockPos pos = readPos(a);
            boolean open = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                return mc.gui.screen() instanceof AbstractSignEditScreen s
                        && ((SignEditScreenAccessor) s).advanceddummy$sign().getBlockPos().equals(pos);
            });
            if (!open) {
                BlockHitResult hit = onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    BlockState state = loadedState(mc, pos);
                    if (!(mc.level.getBlockEntity(pos) instanceof SignBlockEntity)) {
                        throw new ToolException("The block at " + at(pos) + " is " + id(state) + ", not a sign.");
                    }
                    checkReach(mc, pos, "the sign at " + at(pos));
                    BlockHitResult h = aim(mc, pos, null);
                    lookAt(mc, h.getLocation());
                    return h;
                });
                sleep(150);
                onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                    return null;
                });
                long deadline = System.currentTimeMillis() + 2000;
                while (System.currentTimeMillis() < deadline && !signEditorOpen()) sleep(50);
                if (!signEditorOpen()) {
                    throw new ToolException("The server did not open the sign editor (waxed sign, no permission, a protection plugin, "
                            + "or a plugin handling the click). Check read-chat for a message.");
                }
            }
        }
        Object[] r = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (!(mc.gui.screen() instanceof AbstractSignEditScreen screen)) {
                throw new ToolException("No sign editor is open. Pass x, y and z of the sign.");
            }
            SignEditScreenAccessor acc = (SignEditScreenAccessor) screen;
            boolean front = acc.advanceddummy$slot() == SignTextSlot.FRONT;
            if (back != null && back == front) {
                throw new ToolException("The editor is open for the " + (front ? "front" : "back") + " side. Stand on the other side of "
                        + "the sign to edit the " + (back ? "back" : "front") + ".");
            }
            String[] messages = acc.advanceddummy$messages();
            for (int i = 0; i < messages.length; i++) messages[i] = i < lines.size() ? lines.get(i) : "";
            long c = log.lastId();
            BlockPos p = acc.advanceddummy$sign().getBlockPos();
            screen.onClose(); // 關閉編輯畫面時，遊戲把文字送給伺服器
            return new Object[] {c, p};
        });
        long cursor = (Long) r[0];
        BlockPos p = (BlockPos) r[1];
        sleep(settle);
        String sign = onClient(() -> {
            JsonObject s = signText(Minecraft.getInstance(), p, tagged);
            return s == null ? "" : "\nsign now: " + COMPACT.toJson(s);
        });
        return ToolResult.text("Sent sign text for " + at(p) + ". cursor=" + cursor + sign + "\n" + messages(log, cursor, tagged));
    }
}
