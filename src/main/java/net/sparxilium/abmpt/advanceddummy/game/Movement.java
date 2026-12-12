// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * 用按鍵移動玩家，和真人一樣經過遊戲的移動、碰撞與伺服器檢查（不是傳送）。
 * 背景模式下遊戲可能放開按鍵，所以每個 tick 開始時重新按住。只在 client 執行緒使用。
 */
public final class Movement {
    public enum Key { FORWARD, BACK, LEFT, RIGHT, JUMP, SNEAK, SPRINT }

    /** 走向目標的狀態：依序經過 points（最後一點用 tolerance，中間點 0.35 格）；沒有目標時只按住 keys 到 untilTick。 */
    private record Goal(List<Vec3> points, double tolerance, boolean sprint) {}

    public static final Movement INSTANCE = new Movement();

    private final Set<Key> held = EnumSet.noneOf(Key.class);
    private Goal goal;
    private int index;
    private long tick;
    private long untilTick;
    private long lastProgressTick;
    private double bestDistance;
    private CompletableFuture<String> done;

    private Movement() {}

    /** 按住按鍵 ticks 個 tick，完成時回傳 "done"。 */
    public CompletableFuture<String> hold(Set<Key> keys, long ticks) {
        stop("replaced by a new movement");
        held.addAll(keys);
        untilTick = tick + ticks;
        done = new CompletableFuture<>();
        apply(Minecraft.getInstance());
        return done;
    }

    /** 直線走向 (x, z)，撞到方塊時跳。完成時回傳 arrived / stuck / timeout。 */
    public CompletableFuture<String> moveTo(double x, double z, double tolerance, boolean sprint, long timeoutTicks) {
        return follow(List.of(new Vec3(x, Double.NaN, z)), tolerance, sprint, timeoutTicks);
    }

    /** 依序走過路線上的點（y 為 NaN 表示不管高度），要往上時跳。完成時回傳 arrived / stuck / timeout。 */
    public CompletableFuture<String> follow(List<Vec3> points, double tolerance, boolean sprint, long timeoutTicks) {
        stop("replaced by a new movement");
        if (points.isEmpty()) {
            CompletableFuture<String> f = new CompletableFuture<>();
            f.complete("arrived");
            return f;
        }
        goal = new Goal(List.copyOf(points), tolerance, sprint);
        index = 0;
        untilTick = tick + timeoutTicks;
        lastProgressTick = tick;
        bestDistance = Double.MAX_VALUE;
        done = new CompletableFuture<>();
        return done;
    }

    public void stop(String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (!held.isEmpty() || goal != null) {
            for (Key k : Key.values()) mapping(mc, k).setDown(false);
        }
        held.clear();
        goal = null;
        if (done != null && !done.isDone()) done.complete(reason);
        done = null;
    }

    /** 每個 client tick 開始時呼叫。 */
    public void tick(Minecraft mc) {
        tick++;
        if (held.isEmpty() && goal == null) return;
        if (mc.player == null || mc.level == null) {
            stop("disconnected");
            return;
        }
        if (mc.gui.screen() != null) {
            stop("a screen opened (" + mc.gui.screen().getClass().getSimpleName() + ")");
            return;
        }
        if (goal != null) {
            var p = mc.player;
            Vec3 target = goal.points.get(index);
            boolean last = index == goal.points.size() - 1;
            double dx = target.x - p.getX(), dz = target.z - p.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            boolean levelOk = Double.isNaN(target.y) || p.getY() > target.y - 0.6;
            if (dist <= (last ? goal.tolerance : 0.35) && levelOk) {
                if (last) {
                    stop("arrived");
                    return;
                }
                index++;
                bestDistance = Double.MAX_VALUE;
                lastProgressTick = tick;
                target = goal.points.get(index);
                dx = target.x - p.getX();
                dz = target.z - p.getZ();
                dist = Math.sqrt(dx * dx + dz * dz);
            }
            if (dist < bestDistance - 0.05) {
                bestDistance = dist;
                lastProgressTick = tick;
            } else if (tick - lastProgressTick > 40) {
                stop("stuck");
                return;
            }
            if (tick >= untilTick) {
                stop("timeout");
                return;
            }
            p.setYRot((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f);
            held.clear();
            held.add(Key.FORWARD);
            // 很近時不跑，避免衝過頭
            if (goal.sprint && (goal.points.size() - index > 2 || dist > 2)) held.add(Key.SPRINT);
            boolean climb = !Double.isNaN(target.y) && target.y > p.getY() + 0.5 && dist < 1.6;
            // 在水裡要一直按跳才爬得上岸（遊戲在水中撞到牆、按住跳時把人往上推）
            if ((p.horizontalCollision || climb) && (p.onGround() || p.isInWater() || p.isInLava())) held.add(Key.JUMP);
            for (Key k : Key.values()) if (!held.contains(k)) mapping(mc, k).setDown(false);
        } else if (tick >= untilTick) {
            stop("done");
            return;
        }
        apply(mc);
    }

    private void apply(Minecraft mc) {
        for (Key k : held) mapping(mc, k).setDown(true);
    }

    private static KeyMapping mapping(Minecraft mc, Key k) {
        var o = mc.options;
        return switch (k) {
            case FORWARD -> o.keyUp;
            case BACK -> o.keyDown;
            case LEFT -> o.keyLeft;
            case RIGHT -> o.keyRight;
            case JUMP -> o.keyJump;
            case SNEAK -> o.keyShift;
            case SPRINT -> o.keySprint;
        };
    }
}
