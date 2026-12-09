// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;

import java.util.concurrent.CompletableFuture;

/**
 * dig-block 進行中的挖掘。遊戲每個 tick 由 {@code Minecraft.continueAttack} 處理左鍵（沒按住時會中止挖掘），
 * 挖掘期間由 mixin 改呼叫 {@link #tick}，照遊戲本身按住左鍵時的流程繼續挖、揮手。只在 client 執行緒使用。
 */
public final class Digging {
    private record Job(BlockPos pos, Direction dir, long deadline, CompletableFuture<Boolean> done) {}

    private static Job job;

    private Digging() {}

    /** 開始挖掘（像按下左鍵），回傳在方塊消失（true）或逾時（false）時完成的 future。 */
    public static CompletableFuture<Boolean> start(Minecraft mc, BlockPos pos, Direction dir, long timeoutMs) {
        cancel(mc);
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        job = new Job(pos, dir, System.nanoTime() + timeoutMs * 1_000_000L, done);
        mc.gameMode.startDestroyBlock(pos, dir);
        swing(mc);
        if (mc.level.getBlockState(pos).isAir()) finish(true);
        return done;
    }

    public static void cancel(Minecraft mc) {
        if (job != null) {
            if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
            finish(false);
        }
    }

    /** 有進行中的挖掘時處理這個 tick 並回傳 true（呼叫端取消原本的左鍵處理）。 */
    public static boolean tick(Minecraft mc) {
        Job j = job;
        if (j == null) return false;
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            finish(false);
            return true;
        }
        if (mc.level.getBlockState(j.pos).isAir()) {
            finish(true);
            return true;
        }
        if (System.nanoTime() > j.deadline) {
            mc.gameMode.stopDestroyBlock();
            finish(false);
            return true;
        }
        if (mc.gameMode.continueDestroyBlock(j.pos, j.dir)) swing(mc);
        return true;
    }

    private static void swing(Minecraft mc) {
        var anim = mc.player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation();
        mc.player.swing(InteractionHand.MAIN_HAND, anim, false);
        mc.player.connection.send(ServerboundPunchPacket.INSTANCE);
    }

    private static void finish(boolean gone) {
        Job j = job;
        job = null;
        if (j != null) j.done.complete(gone);
    }
}
