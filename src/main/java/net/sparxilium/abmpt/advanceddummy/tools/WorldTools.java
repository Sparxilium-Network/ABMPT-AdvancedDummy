// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.block.state.BlockState;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 只讀的世界資訊：遊戲時間與天氣、周圍地形摘要。都只讀客戶端已知的資料，不送任何封包。 */
public final class WorldTools {
    /** 晴天、下雨時開始與結束可以睡覺的時刻（天色夠暗，對應原版 isDarkOutside）。 */
    private static final int SLEEP_CLEAR_FROM = 12542, SLEEP_CLEAR_TO = 23460;
    private static final int SLEEP_RAIN_FROM = 12010, SLEEP_RAIN_TO = 23992;
    private static final int SUNSET = 12000, SUNRISE = 23000, DAY = 24000;
    private static final int MAX_SPAN = 32, MAX_HEIGHT = 48, LIST_LIMIT = 20;
    /** 用註冊表查（不同載入器的常數所在類別不同）；判斷「一般怪物能不能生在這個方塊上」。 */
    private static EntityType<?> zombie;

    private static EntityType<?> zombie() {
        if (zombie == null) zombie = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("zombie"));
        return zombie;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("world-time",
                "Game time and weather as the client sees them: day number, time of day (ticks and clock time), day/night, rain "
                        + "and thunder, moon phase, whether a bed works right now, how long until sunset and until sleeping is "
                        + "possible, and whether time is passing at all (it samples twice, half a second apart).",
                withBot(Schema.object()).build(),
                a -> worldTime()));
        p.register(new Tool("scan-area",
                "Summarise the terrain around the player or in a given area (at most 32 x 32 columns and 48 blocks high, loaded "
                        + "chunks only): standable ground height per column, water and lava, drops of 4 or more blocks, dark spots "
                        + "where monsters can spawn (block light too low) and which of them could spawn right now, and the most "
                        + "common blocks. Coordinates in lists are the ground block's x y z. With grid true it adds a height map.",
                withBot(Schema.object()
                        .integer("radius", "Square around the player, in blocks. Default 8, max 16. Ignored when x1/z1/x2/z2 are given.", false)
                        .integer("x1", "Area corner x.", false).integer("z1", "Area corner z.", false)
                        .integer("x2", "Opposite corner x.", false).integer("z2", "Opposite corner z.", false)
                        .integer("yMin", "Lowest y to look at. Default the player's feet y - 8.", false)
                        .integer("yMax", "Highest y to look at. Default the player's feet y + 8.", false)
                        .bool("grid", "Add a height map of the ground (rows north to south, columns west to east). Default false.", false)).build(),
                a -> scan(new Args(a))));
    }

    // ---- world-time ----

    private ToolResult worldTime() throws Exception {
        long first = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            return mc.level.getOverworldClockTime();
        });
        long t0 = System.nanoTime();
        sleep(500);
        return ToolResult.text(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            var level = mc.level;
            long total = level.getOverworldClockTime();
            double seconds = (System.nanoTime() - t0) / 1e9;
            double rate = (total - first) / seconds;
            int tod = (int) Math.floorMod(total, (long) DAY);
            boolean fixed = level.dimensionType().hasFixedTime();
            boolean rain = level.isRaining(), thunder = level.isThundering();
            StringBuilder sb = new StringBuilder();
            sb.append("dimension: ").append(level.dimension().identifier()).append('\n');
            sb.append(String.format(Locale.ROOT, "day: %d, time of day: %d ticks (%s)%n", total / DAY + 1, tod, clock(tod)));
            if (fixed) sb.append("This dimension has no day/night cycle (the overworld clock is shown).\n");
            boolean nightTime = tod >= SUNSET && tod < SUNRISE;
            String phase = fixed ? "fixed" : !nightTime ? (level.isDarkOutside() ? "day, but dark (storm)" : "day")
                    : level.isDarkOutside() ? "night (dark)" : "dusk";
            sb.append("phase: ").append(phase).append('\n');
            sb.append("weather: ").append(thunder ? "thunderstorm" : rain ? "rain" : "clear").append('\n');
            MoonPhase moon = level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, mc.player.blockPosition());
            sb.append("moon: ").append(moon.getSerializedName()).append('\n');
            BedRule bed = level.environmentAttributes().getValue(EnvironmentAttributes.BED_RULE, mc.player.blockPosition());
            boolean canSleep = bed.canSleep(level);
            sb.append("bed works now: ").append(canSleep ? "yes" : "no");
            if (!canSleep && bed.canSleep() == BedRule.Rule.NEVER) sb.append(" (never in this dimension")
                    .append(bed.destroyOnUse() ? "; a bed explodes here" : "").append(')');
            sb.append('\n');
            boolean running = Math.abs(rate) > 1;
            if (!running) {
                sb.append("time passing: no (the clock did not move in ").append(String.format(Locale.ROOT, "%.1f", seconds))
                        .append(" s: daylight cycle off, or the server is frozen)\n");
            } else {
                sb.append(String.format(Locale.ROOT, "time passing: yes (%.1f ticks per second)%n", rate));
            }
            if (!fixed) {
                double tps = running ? rate : 20;
                if (!running) sb.append("(times below assume 20 ticks per second once time passes again)\n");
                if (tod < SUNSET) sb.append("until sunset: ").append(span(SUNSET - tod, tps)).append('\n');
                if (!canSleep && bed.canSleep() == BedRule.Rule.WHEN_DARK && !thunder) {
                    int from = rain ? SLEEP_RAIN_FROM : SLEEP_CLEAR_FROM;
                    int to = rain ? SLEEP_RAIN_TO : SLEEP_CLEAR_TO;
                    int wait = tod < from ? from - tod : tod >= to ? DAY - tod + from : 0;
                    if (wait > 0) sb.append("sleeping possible in: ").append(span(wait, tps))
                            .append(" (at ").append(clock(from)).append(" in ").append(rain ? "rain" : "clear weather")
                            .append("; any time in a thunderstorm)\n");
                }
                if (canSleep && !thunder) {
                    int to = rain ? SLEEP_RAIN_TO : SLEEP_CLEAR_TO;
                    if (tod < to) sb.append("sleeping possible for another: ").append(span(to - tod, tps)).append('\n');
                }
            }
            return sb.toString();
        }));
    }

    /** 遊戲刻轉成遊戲內的時鐘（0 刻是早上 6 點）。 */
    static String clock(int tod) {
        int minutes = (int) ((tod / 1000.0 * 60 + 6 * 60) % (24 * 60));
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    /** 遊戲刻數換成「n ticks（約 m 分 s 秒）」。 */
    static String span(int ticks, double tps) {
        long secs = Math.round(ticks / tps);
        return ticks + " ticks (about " + (secs >= 60 ? secs / 60 + " min " : "") + secs % 60 + " s)";
    }

    // ---- scan-area ----

    private ToolResult scan(Args a) throws Exception {
        boolean corners = a.has("x1") || a.has("z1") || a.has("x2") || a.has("z2");
        if (corners && !(a.has("x1") && a.has("z1") && a.has("x2") && a.has("z2"))) {
            throw new ToolException("Give all of x1, z1, x2, z2, or none of them (then radius is used).");
        }
        int radius = (int) a.optLong("radius", 8, 1, MAX_SPAN / 2);
        Integer x1 = corners ? a.integer("x1", -30_000_000, 30_000_000) : null;
        Integer z1 = corners ? a.integer("z1", -30_000_000, 30_000_000) : null;
        Integer x2 = corners ? a.integer("x2", -30_000_000, 30_000_000) : null;
        Integer z2 = corners ? a.integer("z2", -30_000_000, 30_000_000) : null;
        Integer yMinArg = a.has("yMin") ? a.integer("yMin", -2048, 2048) : null;
        Integer yMaxArg = a.has("yMax") ? a.integer("yMax", -2048, 2048) : null;
        boolean grid = a.optBool("grid", false);
        return ToolResult.text(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            BlockPos feet = mc.player.blockPosition();
            int ax = corners ? Math.min(x1, x2) : feet.getX() - radius, bx = corners ? Math.max(x1, x2) : feet.getX() + radius;
            int az = corners ? Math.min(z1, z2) : feet.getZ() - radius, bz = corners ? Math.max(z1, z2) : feet.getZ() + radius;
            if (bx - ax + 1 > MAX_SPAN || bz - az + 1 > MAX_SPAN) {
                throw new ToolException("The area is " + (bx - ax + 1) + " x " + (bz - az + 1) + " columns; at most " + MAX_SPAN + " x " + MAX_SPAN + ".");
            }
            int lo = Math.max(yMinArg != null ? yMinArg : feet.getY() - 8, mc.level.getMinY());
            int hi = Math.min(yMaxArg != null ? yMaxArg : feet.getY() + 8, mc.level.getMaxY());
            if (hi < lo) throw new ToolException("yMax must not be below yMin (and both inside the world height).");
            if (hi - lo + 1 > MAX_HEIGHT) throw new ToolException("At most " + MAX_HEIGHT + " blocks high (yMin " + lo + ", yMax " + hi + ").");
            return new Scan(mc, ax, bx, az, bz, lo, hi).report(feet, grid);
        }));
    }

    /** 一次掃描的結果。需在 client 執行緒建立。 */
    private static final class Scan {
        final Minecraft mc;
        final int ax, bx, az, bz, lo, hi, w, d;
        final int[][] floor; // 地面方塊的 y；沒有時為 Integer.MIN_VALUE
        final char[][] mark; // '~' 腳在水裡、'L' 岩漿、'?' 未載入
        final Map<String, Integer> blocks = new HashMap<>();
        final List<String> water = new ArrayList<>(), lava = new ArrayList<>(), dark = new ArrayList<>(), darkNow = new ArrayList<>(), drops = new ArrayList<>();
        int waterCount, lavaCount, darkCount, darkNowCount, dropCount, unloaded, noFloor;

        Scan(Minecraft mc, int ax, int bx, int az, int bz, int lo, int hi) {
            this.mc = mc;
            this.ax = ax; this.bx = bx; this.az = az; this.bz = bz; this.lo = lo; this.hi = hi;
            w = bx - ax + 1;
            d = bz - az + 1;
            floor = new int[w][d];
            mark = new char[w][d];
            var level = mc.level;
            int lightLimit = level.dimensionType().monsterSpawnBlockLightLimit();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int i = 0; i < w; i++) {
                for (int k = 0; k < d; k++) {
                    int x = ax + i, z = az + k;
                    floor[i][k] = Integer.MIN_VALUE;
                    if (!level.hasChunkAt(m.set(x, lo, z))) {
                        mark[i][k] = '?';
                        unloaded++;
                        continue;
                    }
                    boolean fluidSeen = false;
                    for (int y = hi; y >= lo; y--) {
                        BlockState s = level.getBlockState(m.set(x, y, z));
                        if (!s.isAir()) blocks.merge(BlockTools.id(s).replaceFirst("^minecraft:", ""), 1, Integer::sum);
                        if (!fluidSeen && !s.getFluidState().isEmpty()) {
                            fluidSeen = true;
                            if (s.getFluidState().is(FluidTags.LAVA)) {
                                if (floor[i][k] == Integer.MIN_VALUE) mark[i][k] = 'L';
                                lavaCount++;
                                if (lava.size() < LIST_LIMIT) lava.add(x + " " + y + " " + z);
                            } else if (s.getFluidState().is(FluidTags.WATER)) {
                                waterCount++;
                                if (water.size() < LIST_LIMIT) water.add(x + " " + y + " " + z);
                            }
                        }
                        if (!isFloor(level, m.set(x, y, z))) continue;
                        BlockPos feetPos = new BlockPos(x, y + 1, z);
                        var fluid = level.getFluidState(feetPos);
                        boolean top = floor[i][k] == Integer.MIN_VALUE && mark[i][k] != 'L';
                        if (top) {
                            floor[i][k] = y;
                            if (fluid.is(FluidTags.LAVA)) mark[i][k] = 'L';
                            else if (fluid.is(FluidTags.WATER)) mark[i][k] = '~';
                        }
                        // 暗處：每一層地面都看（屋頂下、洞穴裡的也算）
                        if (fluid.isEmpty() && s.isValidSpawn(level, new BlockPos(x, y, z), zombie())
                                && level.getBrightness(LightLayer.BLOCK, feetPos) <= lightLimit) {
                            darkCount++;
                            if (dark.size() < LIST_LIMIT) dark.add(x + " " + y + " " + z);
                            if (level.getMaxLocalRawBrightness(feetPos) <= 7) {
                                darkNowCount++;
                                if (darkNow.size() < LIST_LIMIT) darkNow.add(x + " " + y + " " + z);
                            }
                        }
                    }
                    if (floor[i][k] == Integer.MIN_VALUE && mark[i][k] == 0) noFloor++;
                }
            }
            // 落差：相鄰欄的地面低 4 格以上（或在範圍內找不到地面）
            for (int i = 0; i < w; i++) {
                for (int k = 0; k < d; k++) {
                    int f = floor[i][k];
                    if (f == Integer.MIN_VALUE) continue;
                    int worst = 0;
                    for (int[] dir : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int ni = i + dir[0], nk = k + dir[1];
                        if (ni < 0 || nk < 0 || ni >= w || nk >= d || mark[ni][nk] == '?' || mark[ni][nk] == 'L') continue;
                        int nf = floor[ni][nk];
                        int drop = nf == Integer.MIN_VALUE ? f - lo + 1 : f - nf;
                        if (drop >= 4 && !hasFloorBlocked(ni, nk, f)) worst = Math.max(worst, drop);
                    }
                    if (worst > 0) {
                        dropCount++;
                        if (drops.size() < LIST_LIMIT) drops.add((ax + i) + " " + f + " " + (az + k) + " (" + (worst > f - lo ? "more than " + (f - lo) : worst) + " blocks)");
                    }
                }
            }
        }

        /** 相鄰欄在同一高度是牆（不是懸崖）時不算落差。 */
        private boolean hasFloorBlocked(int i, int k, int f) {
            var level = mc.level;
            BlockPos p = new BlockPos(ax + i, f + 1, az + k);
            return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
        }

        /** 站得住的地面：本身有碰撞箱、頂端不超過一格，上面兩格可以站人。 */
        private static boolean isFloor(net.minecraft.world.level.Level level, BlockPos p) {
            BlockState s = level.getBlockState(p);
            var shape = s.getCollisionShape(level, p);
            if (shape.isEmpty() || shape.max(net.minecraft.core.Direction.Axis.Y) > 1.0) return false;
            for (int up = 1; up <= 2; up++) {
                BlockPos q = p.above(up);
                BlockState a = level.getBlockState(q);
                if (!a.getCollisionShape(level, q).isEmpty() || a.getFluidState().is(FluidTags.LAVA)) return false;
            }
            return true;
        }

        String report(BlockPos feet, boolean grid) {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.ROOT, "area: x %d..%d, z %d..%d, y %d..%d (%d columns); player feet at %d %d %d%n",
                    ax, bx, az, bz, lo, hi, w * d, feet.getX(), feet.getY(), feet.getZ()));
            if (unloaded > 0) sb.append("not loaded: ").append(unloaded).append(" columns\n");
            int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
            for (int[] col : floor) for (int f : col) if (f != Integer.MIN_VALUE) { min = Math.min(min, f); max = Math.max(max, f); }
            sb.append("ground y: ").append(min == Integer.MAX_VALUE ? "none in range" : min + ".." + max);
            if (noFloor > 0) sb.append("; no standable ground in the y range: ").append(noFloor).append(" columns");
            sb.append('\n');
            list(sb, "water (topmost water block per column)", waterCount, water);
            list(sb, "lava (topmost lava block per column)", lavaCount, lava);
            list(sb, "drops of 4+ blocks (edge ground block, fall height)", dropCount, drops);
            list(sb, "dark spots where monsters can spawn at night (block light low enough)", darkCount, dark);
            list(sb, "of those, dark enough to spawn right now", darkNowCount, darkNow);
            sb.append("blocks: ");
            List<Map.Entry<String, Integer>> top = new ArrayList<>(blocks.entrySet());
            top.sort((p, q) -> q.getValue() - p.getValue());
            if (top.isEmpty()) sb.append("only air");
            for (int i = 0; i < Math.min(12, top.size()); i++) sb.append(i > 0 ? ", " : "").append(top.get(i).getKey()).append(' ').append(top.get(i).getValue());
            if (top.size() > 12) sb.append(", ... (").append(top.size()).append(" kinds)");
            sb.append('\n');
            if (grid) {
                sb.append("height map (ground y; ~ water at the feet, L lava, . no ground in range, ? not loaded; P = player column)\n");
                sb.append("rows z ").append(az).append("..").append(bz).append(" (north to south), columns x ").append(ax).append("..").append(bx).append(" (west to east)\n");
                for (int k = 0; k < d; k++) {
                    StringBuilder row = new StringBuilder();
                    for (int i = 0; i < w; i++) {
                        String cell;
                        if (mark[i][k] == '?') cell = "?";
                        else if (mark[i][k] == 'L' && floor[i][k] == Integer.MIN_VALUE) cell = "L";
                        else if (floor[i][k] == Integer.MIN_VALUE) cell = ".";
                        else cell = floor[i][k] + (mark[i][k] != 0 ? String.valueOf(mark[i][k]) : "");
                        if (ax + i == feet.getX() && az + k == feet.getZ()) cell = "P" + cell;
                        row.append(String.format(Locale.ROOT, "%6s", cell));
                    }
                    sb.append(row).append('\n');
                }
            }
            return sb.toString();
        }

        private static void list(StringBuilder sb, String label, int count, List<String> items) {
            sb.append(label).append(": ");
            if (count == 0) {
                sb.append("none\n");
                return;
            }
            sb.append(count).append(" — ").append(String.join("; ", items));
            if (count > items.size()) sb.append("; ...");
            sb.append('\n');
        }
    }
}
