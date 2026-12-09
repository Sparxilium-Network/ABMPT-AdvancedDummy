// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.BossEvent;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;
import net.sparxilium.abmpt.advanceddummy.mixin.BossHealthOverlayAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.PlayerTabOverlayAccessor;

import java.util.Comparator;
import java.util.Locale;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * get-hud：聊天以外的畫面資訊。直接讀客戶端用來繪製畫面的資料，排序、截斷與數字格式都照遊戲本身的邏輯，
 * 所以結果就是玩家看到的內容。
 */
public final class HudTools {
    /** 與遊戲側邊欄相同的排序：分數高到低，同分依名稱（不分大小寫）。 */
    private static final Comparator<PlayerScoreEntry> SCORE_DISPLAY_ORDER = Comparator.comparing(PlayerScoreEntry::value)
            .reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

    public void register(McpProtocol p) {
        p.register(new Tool("get-hud",
                "What the player sees on screen besides chat: the sidebar scoreboard (lines sorted and cut to 15 like the client, "
                        + "with team prefixes/suffixes and per-line display names), boss bars, the tab list header/footer and players "
                        + "(tab name, ping, game mode, list objective score), and below-name scores. Action bar and titles are in read-chat.",
                formatParam(withBot(Schema.object()
                        .bool("players", "Include the tab list players. Default true.", false))).build(),
                a -> hud(new Args(a))));
    }

    private ToolResult hud(Args a) throws Exception {
        boolean tagged = tagged(a);
        boolean players = a.optBool("players", true);
        JsonObject out = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            Scoreboard sb = mc.level.getScoreboard();
            JsonObject o = new JsonObject();
            o.add("sidebar", sidebar(mc, sb, tagged));
            o.add("bossBars", bossBars(mc, tagged));
            o.add("tablist", tablist(mc, sb, players, tagged));
            o.add("belowName", belowName(sb, tagged));
            return o;
        });
        return ToolResult.text(new GsonBuilder().setPrettyPrinting().serializeNulls().disableHtmlEscaping().create().toJson(out));
    }

    private static String text(Component c, boolean tagged) {
        return c == null ? null : Texts.render(c, tagged);
    }

    /** 玩家所在隊伍有顏色、而且伺服器設定了該顏色的側邊欄時用它，否則用一般側邊欄（同遊戲客戶端）。 */
    private static JsonObject sidebar(Minecraft mc, Scoreboard sb, boolean tagged) {
        Objective objective = null;
        PlayerTeam own = sb.getPlayersTeam(mc.player.getScoreboardName());
        if (own != null && own.getColor().isPresent()) {
            try {
                objective = sb.getDisplayObjective(DisplaySlot.valueOf("TEAM_" + own.getColor().get().name()));
            } catch (IllegalArgumentException ignored) {
                // 沒有對應的顯示位置
            }
        }
        if (objective == null) objective = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) return null;
        NumberFormat format = objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT);
        JsonObject o = new JsonObject();
        o.addProperty("objective", objective.getName());
        o.addProperty("title", text(objective.getDisplayName(), tagged));
        JsonArray lines = new JsonArray();
        sb.listPlayerScores(objective).stream()
                .filter(e -> !e.isHidden())
                .sorted(SCORE_DISPLAY_ORDER)
                .limit(15)
                .forEach(e -> {
                    PlayerTeam team = sb.getPlayersTeam(e.owner());
                    JsonObject l = new JsonObject();
                    l.addProperty("text", text(PlayerTeam.formatNameForTeam(team, e.ownerName()), tagged));
                    l.addProperty("number", text(e.formatValue(format), tagged));
                    l.addProperty("value", e.value());
                    l.addProperty("owner", e.owner());
                    lines.add(l);
                });
        o.add("lines", lines);
        return o;
    }

    private static JsonArray bossBars(Minecraft mc, boolean tagged) {
        JsonArray arr = new JsonArray();
        var events = ((BossHealthOverlayAccessor) mc.gui.hud.getBossOverlay()).advanceddummy$events();
        for (BossEvent e : events.values()) {
            JsonObject b = new JsonObject();
            b.addProperty("title", text(e.getName(), tagged));
            b.addProperty("progress", Math.round(e.getProgress() * 1000) / 1000.0);
            b.addProperty("color", e.getColor().getName());
            b.addProperty("style", e.getOverlay().getName());
            b.addProperty("darkenScreen", e.shouldDarkenScreen());
            b.addProperty("playMusic", e.shouldPlayBossMusic());
            b.addProperty("createFog", e.shouldCreateWorldFog());
            arr.add(b);
        }
        return arr;
    }

    private static JsonObject tablist(Minecraft mc, Scoreboard sb, boolean players, boolean tagged) {
        var tab = mc.gui.hud.getTabList();
        PlayerTabOverlayAccessor acc = (PlayerTabOverlayAccessor) tab;
        JsonObject o = new JsonObject();
        o.addProperty("header", acc.advanceddummy$header() == null ? "" : text(acc.advanceddummy$header(), tagged));
        o.addProperty("footer", acc.advanceddummy$footer() == null ? "" : text(acc.advanceddummy$footer(), tagged));
        Objective list = sb.getDisplayObjective(DisplaySlot.LIST);
        if (list != null) {
            JsonObject lo = new JsonObject();
            lo.addProperty("objective", list.getName());
            lo.addProperty("title", text(list.getDisplayName(), tagged));
            o.add("listObjective", lo);
        }
        if (!players) return o;
        JsonArray arr = new JsonArray();
        for (PlayerInfo info : acc.advanceddummy$playerInfos()) {
            String name = info.getProfile().name();
            JsonObject p = new JsonObject();
            p.addProperty("name", name);
            p.addProperty("tabName", text(tab.getNameForDisplay(info), tagged));
            PlayerTeam team = info.getTeam();
            if (team != null) {
                JsonObject t = new JsonObject();
                t.addProperty("name", team.getName());
                if (!team.getPlayerPrefix().getString().isEmpty()) t.addProperty("prefix", text(team.getPlayerPrefix(), tagged));
                if (!team.getPlayerSuffix().getString().isEmpty()) t.addProperty("suffix", text(team.getPlayerSuffix(), tagged));
                team.getColor().ifPresent(c -> t.addProperty("color", c.getSerializedName()));
                p.add("team", t);
            }
            p.addProperty("ping", info.getLatency());
            p.addProperty("gameMode", info.getGameMode().getName().toLowerCase(Locale.ROOT));
            if (list != null) {
                ReadOnlyScoreInfo score = sb.getPlayerScoreInfo(ScoreHolder.forNameOnly(name), list);
                if (score != null) {
                    p.addProperty("listScore", text(score.formatValue(list.numberFormatOrDefault(StyledFormat.PLAYER_LIST_DEFAULT)), tagged));
                }
            }
            arr.add(p);
        }
        o.add("players", arr);
        return o;
    }

    private static JsonObject belowName(Scoreboard sb, boolean tagged) {
        Objective below = sb.getDisplayObjective(DisplaySlot.BELOW_NAME);
        if (below == null) return null;
        NumberFormat format = below.numberFormatOrDefault(StyledFormat.NO_STYLE);
        JsonObject o = new JsonObject();
        o.addProperty("objective", below.getName());
        o.addProperty("title", text(below.getDisplayName(), tagged));
        JsonObject scores = new JsonObject();
        for (PlayerScoreEntry e : sb.listPlayerScores(below)) scores.addProperty(e.owner(), text(e.formatValue(format), tagged));
        o.add("scores", scores);
        return o;
    }
}
