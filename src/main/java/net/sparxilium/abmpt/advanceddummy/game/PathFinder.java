// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 簡單的 A* 尋路（以方塊為單位，玩家腳的位置）：平地走（含斜走）、跳上一格、往下掉（預設最多三格）；
 * 可選把擋路的方塊挖開（只在東西南北方向，不挖容器與挖很久的方塊）、打開手就能開的門與柵欄門。避開岩漿、火、仙人掌等危險方塊，
 * 可選避開水與怪物附近。只用已載入的區塊，搜尋節點有上限；找不到完整路線時回傳離目標最近的部分路線。需在 client 執行緒呼叫。
 */
public final class PathFinder {
    /** 路線上的一步：腳要站的位置，以及走到這裡之前要挖開的方塊、要打開的門（門的下半或柵欄門）。 */
    public record Step(BlockPos feet, List<BlockPos> dig, List<BlockPos> open) {}

    /**
     * 尋路選項。dig：挖開擋路的軟方塊；doors：打開木門與柵欄門；avoidWater：不走進水裡；maxDrop：最多往下掉幾格；
     * mobs／mobRadius：盡量離這些怪物位置 mobRadius 格以外（會繞路，但必要時仍會經過）。
     */
    public record Options(boolean dig, boolean doors, boolean avoidWater, int maxDrop, List<Vec3> mobs, int mobRadius) {
        public static Options basic(boolean dig) {
            return new Options(dig, true, false, 3, List.of(), 0);
        }

        /** 這個位置是否在某隻怪物的 mobRadius 以內。 */
        public boolean nearMob(BlockPos p) {
            if (mobRadius <= 0) return false;
            double r2 = (double) mobRadius * mobRadius;
            for (Vec3 m : mobs) if (m.distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5) <= r2) return true;
            return false;
        }
    }

    public record Result(List<Step> steps, boolean complete, int explored) {}

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final float MAX_DIG_HARDNESS = 3.0f;
    private static final double MOB_PENALTY = 10;

    private final Level level;
    private final Options opt;

    private PathFinder(Level level, Options opt) {
        this.level = level;
        this.opt = opt;
    }

    private static final class Node implements Comparable<Node> {
        final BlockPos pos;
        final double g, h;
        final Node parent;
        final List<BlockPos> dig, open;

        Node(BlockPos pos, double g, double h, Node parent, List<BlockPos> dig, List<BlockPos> open) {
            this.pos = pos;
            this.g = g;
            this.h = h;
            this.parent = parent;
            this.dig = dig;
            this.open = open;
        }

        @Override
        public int compareTo(Node o) {
            return Double.compare(g + h, o.g + o.h);
        }
    }

    /**
     * 從 start（腳的方塊）走到水平距離 (gx, gz) tolerance 以內；gy 不為 null 時高度也要相差一格以內。
     */
    public static Result find(Level level, BlockPos start, double gx, double gz, Integer gy, double tolerance, Options opt, int maxNodes) {
        return new PathFinder(level, opt).search(start, gx, gz, gy, tolerance, maxNodes);
    }

    private Result search(BlockPos start, double gx, double gz, Integer gy, double tolerance, int maxNodes) {
        PriorityQueue<Node> open = new PriorityQueue<>();
        Map<BlockPos, Double> best = new HashMap<>();
        Node first = new Node(start, 0, h(start, gx, gz, gy), null, List.of(), List.of());
        open.add(first);
        best.put(start, 0.0);
        Node closest = first;
        int explored = 0;
        double reach = Math.max(tolerance, 0.3) + 0.5;
        while (!open.isEmpty() && explored < maxNodes) {
            Node n = open.poll();
            if (n.g > best.getOrDefault(n.pos, Double.MAX_VALUE)) continue;
            explored++;
            if (n.h < closest.h) closest = n;
            if (Math.abs(n.pos.getX() + 0.5 - gx) <= reach && Math.abs(n.pos.getZ() + 0.5 - gz) <= reach
                    && (gy == null || Math.abs(n.pos.getY() - gy) <= 1)) {
                return new Result(build(n), true, explored);
            }
            for (int[] d : DIRS) expand(n, d[0], d[1], gx, gz, gy, open, best);
        }
        return new Result(closest == first ? List.of() : build(closest), false, explored);
    }

    private void expand(Node n, int dx, int dz, double gx, double gz, Integer gy, PriorityQueue<Node> open, Map<BlockPos, Double> best) {
        BlockPos p = n.pos;
        BlockPos q = p.offset(dx, 0, dz);
        if (!level.hasChunkAt(q)) return;
        boolean diagonal = dx != 0 && dz != 0;
        if (diagonal) {
            // 斜走：兩側都要能過，不然會卡在角落
            if (!clear(p.offset(dx, 0, 0)) || !clear(p.offset(dx, 1, 0)) || !clear(p.offset(0, 0, dz)) || !clear(p.offset(0, 1, dz))) return;
        }
        double step = diagonal ? 1.414 : 1.0;
        // 平地
        if (clear(q) && clear(q.above())) {
            if (standable(q)) {
                add(n, q, step, List.of(), List.of(), gx, gz, gy, open, best);
                return;
            }
            // 往下掉
            for (int k = 1; k <= opt.maxDrop(); k++) {
                BlockPos f = q.below(k);
                if (!clear(f)) break;
                if (standable(f)) {
                    add(n, f, step + k * 0.5, List.of(), List.of(), gx, gz, gy, open, best);
                    return;
                }
            }
            return;
        }
        if (diagonal) return;
        // 關著的木門或柵欄門：沿著門的朝向穿過去時，先打開
        if (opt.doors() && standable(q) && closedOpenable(q, dx != 0 ? Direction.Axis.X : Direction.Axis.Z)) {
            add(n, q, step + 2, List.of(), List.of(q.immutable()), gx, gz, gy, open, best);
            return;
        }
        // 跳上一格
        BlockPos up = q.above();
        if (clear(up) && clear(up.above()) && clear(p.above(2)) && standable(up)) {
            add(n, up, 2.0, List.of(), List.of(), gx, gz, gy, open, best);
            return;
        }
        // 挖開前方兩格再走過去
        if (opt.dig() && standable(q)) {
            List<BlockPos> toDig = new ArrayList<>();
            double cost = step;
            for (BlockPos b : new BlockPos[] {q.above(), q}) {
                if (clear(b)) continue;
                Float hard = diggable(b);
                if (hard == null) return;
                toDig.add(b.immutable());
                cost += 3 + hard * 6;
            }
            add(n, q, cost, toDig, List.of(), gx, gz, gy, open, best);
        }
    }

    private void add(Node n, BlockPos q, double cost, List<BlockPos> dig, List<BlockPos> doors, double gx, double gz, Integer gy,
                     PriorityQueue<Node> open, Map<BlockPos, Double> best) {
        BlockPos key = q.immutable();
        double g = n.g + cost + (opt.nearMob(key) ? MOB_PENALTY : 0);
        if (g >= best.getOrDefault(key, Double.MAX_VALUE)) return;
        best.put(key, g);
        open.add(new Node(key, g, h(key, gx, gz, gy), n, dig, doors));
    }

    private static double h(BlockPos p, double gx, double gz, Integer gy) {
        double dx = p.getX() + 0.5 - gx, dz = p.getZ() + 0.5 - gz;
        return Math.sqrt(dx * dx + dz * dz) + (gy == null ? 0 : Math.abs(p.getY() - gy));
    }

    private static List<Step> build(Node n) {
        List<Step> steps = new ArrayList<>();
        for (Node c = n; c.parent != null; c = c.parent) steps.add(new Step(c.pos, c.dig, c.open));
        Collections.reverse(steps);
        return steps;
    }

    /** 人可以穿過（沒有碰撞箱，或是開著的門）且不危險。 */
    private boolean clear(BlockPos b) {
        if (!level.hasChunkAt(b)) return false;
        BlockState s = level.getBlockState(b);
        if (dangerous(s)) return false;
        if (s.getFluidState().is(FluidTags.LAVA)) return false;
        if (opt.avoidWater() && s.getFluidState().is(FluidTags.WATER)) return false;
        if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.OPEN)) return true;
        return s.getCollisionShape(level, b).isEmpty();
    }

    /** 腳在 q：是關著、手就能開的門（上下兩半）或柵欄門（上面要空），而且門的朝向和行進方向同軸。 */
    private boolean closedOpenable(BlockPos q, Direction.Axis axis) {
        BlockState s = level.getBlockState(q);
        if (s.getBlock() instanceof DoorBlock door) {
            if (s.getValue(DoorBlock.OPEN) || !door.type().canOpenByHand() || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) return false;
            BlockState top = level.getBlockState(q.above());
            return top.is(s.getBlock()) && s.getValue(DoorBlock.FACING).getAxis() == axis;
        }
        if (s.getBlock() instanceof FenceGateBlock) {
            return !s.getValue(FenceGateBlock.OPEN) && s.getValue(FenceGateBlock.FACING).getAxis() == axis && clear(q.above());
        }
        return false;
    }

    /** 可以用手開關的門或柵欄門（給執行路線時判斷）。 */
    public static boolean isOpenable(BlockState s) {
        return (s.getBlock() instanceof DoorBlock door && door.type().canOpenByHand()) || s.getBlock() instanceof FenceGateBlock;
    }

    public static boolean isOpen(BlockState s) {
        if (s.getBlock() instanceof DoorBlock) return s.getValue(DoorBlock.OPEN);
        if (s.getBlock() instanceof FenceGateBlock) return s.getValue(FenceGateBlock.OPEN);
        return false;
    }

    /** 腳在 f 時，下面那格站得住（不是柵欄、牆這類太高的方塊，也不危險）。 */
    private boolean standable(BlockPos f) {
        BlockPos below = f.below();
        if (!level.hasChunkAt(below)) return false;
        BlockState s = level.getBlockState(below);
        if (dangerous(s)) return false;
        VoxelShape shape = s.getCollisionShape(level, below);
        if (shape.isEmpty()) return !opt.avoidWater() && s.getFluidState().is(FluidTags.WATER) && level.getBlockState(below.below()).isSolid();
        return shape.max(net.minecraft.core.Direction.Axis.Y) <= 1.0;
    }

    /** 可以挖的話回傳硬度，否則 null（基岩、液體、容器、很硬的方塊）。 */
    private Float diggable(BlockPos b) {
        BlockState s = level.getBlockState(b);
        if (s.isAir() || !s.getFluidState().isEmpty() || level.getBlockEntity(b) != null) return null;
        // 不挖門、柵欄門（打不開的就當牆）
        if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock) return null;
        float hard = s.getDestroySpeed(level, b);
        if (hard < 0 || hard > MAX_DIG_HARDNESS) return null;
        // 頭上是沙、礫石這類會掉下來的方塊時不挖，免得被埋
        BlockState above = level.getBlockState(b.above());
        if (above.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) return null;
        return hard;
    }

    private static boolean dangerous(BlockState s) {
        return s.is(Blocks.LAVA) || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK)
                || s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB)
                || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POINTED_DRIPSTONE);
    }
}
