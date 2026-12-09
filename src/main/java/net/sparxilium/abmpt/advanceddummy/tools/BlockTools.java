// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.Locale;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 方塊互動，名稱與參數沿用 ABMPT-TestDummy。POC 只有 interact-block。 */
public final class BlockTools {
    private final MessageLog log;

    public BlockTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("interact-block",
                "Right-click a block like a player (open chests or plugin GUIs, press buttons, ...). Uses the player's real reach. "
                        + "Returns the opened window or screen and the messages received.",
                withBot(Schema.object()
                        .integer("x", "Block x.", true)
                        .integer("y", "Block y.", true)
                        .integer("z", "Block z.", true)
                        .enumeration("face", "Clicked face (default: the face toward the player's eyes).", false,
                                "down", "up", "north", "south", "west", "east")
                        .integer("settleMs", "Wait after clicking (default 1000).", false)).build(),
                a -> interact(new Args(a))));
    }

    private ToolResult interact(Args a) throws Exception {
        int x = a.integer("x", -30_000_000, 30_000_000);
        int y = a.integer("y", -2048, 2048);
        int z = a.integer("z", -30_000_000, 30_000_000);
        String face = a.optString("face", null);
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        BlockPos pos = new BlockPos(x, y, z);
        // 像真人一樣先看向目標面，等客戶端在下一個 tick 把朝向送給伺服器，再按右鍵
        BlockHitResult target = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (!mc.player.isWithinBlockInteractionRange(pos, 0)) {
                double dist = Math.sqrt(mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)));
                throw new ToolException(String.format(Locale.ROOT, "Out of reach: %.2f blocks from the eyes (reach %.1f)",
                        dist, mc.player.blockInteractionRange()));
            }
            Direction dir;
            if (face != null) {
                dir = Direction.byName(face);
                if (dir == null) throw new ToolException("Unknown face: " + face);
            } else {
                Vec3 d = mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos));
                dir = Direction.getApproximateNearest(d);
            }
            // 指定面時瞄準該面中心，否則瞄準方塊中心；用射線確認視線沒有被其他方塊擋住（伺服器也會檢查）
            Vec3 aim = face != null
                    ? Vec3.atCenterOf(pos).add(dir.getStepX() * 0.5, dir.getStepY() * 0.5, dir.getStepZ() * 0.5)
                    : Vec3.atCenterOf(pos);
            Vec3 eye = mc.player.getEyePosition();
            Vec3 end = aim.add(aim.subtract(eye).normalize().scale(0.01));
            BlockHitResult ray = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            BlockHitResult hitResult;
            if (ray.getType() == HitResult.Type.BLOCK && !ray.getBlockPos().equals(pos)) {
                BlockPos b = ray.getBlockPos();
                throw new ToolException("Line of sight blocked by " + BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(b).getBlock())
                        + " at " + b.getX() + " " + b.getY() + " " + b.getZ() + ". Move (tp) to a spot with a clear view.");
            } else if (ray.getType() == HitResult.Type.BLOCK) {
                hitResult = ray;
            } else {
                Vec3 hit = Vec3.atCenterOf(pos).add(dir.getStepX() * 0.5, dir.getStepY() * 0.5, dir.getStepZ() * 0.5);
                hitResult = new BlockHitResult(hit, dir, pos, false);
            }
            lookAt(mc, hitResult.getLocation());
            return hitResult;
        });
        sleep(150);
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long c = log.lastId();
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, target);
            return c;
        });
        sleep(settle);
        String state = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            var block = mc.level.getBlockState(new BlockPos(x, y, z));
            return "Block: " + BuiltInRegistries.BLOCK.getKey(block.getBlock()) + "\n" + describeWindow(mc);
        });
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return ToolResult.text(state + (q.entries().isEmpty() ? "" : "Messages:\n" + formatEntries(q.entries(), false)));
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
}
