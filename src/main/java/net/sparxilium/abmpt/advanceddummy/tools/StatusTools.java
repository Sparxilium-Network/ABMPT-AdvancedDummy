// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.Locale;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** bot-status：連線與玩家狀態，名稱沿用 ABMPT-TestDummy。 */
public final class StatusTools {
    private final MessageLog log;

    public StatusTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("bot-status",
                "Client and player state: server, connection, lastMessageId, window focus; when in a world also position, "
                        + "rotation (Minecraft yaw/pitch as in F3), dimension, game mode, health, food, armor, absorption, experience, "
                        + "potion effects, attributes that differ from the default (speed, max health... with modifier counts), item "
                        + "cooldowns, open screen and online players.",
                withBot(Schema.object()).build(),
                a -> ToolResult.text(onClient(this::status))));
    }

    private String status() {
        Minecraft mc = Minecraft.getInstance();
        StringBuilder sb = new StringBuilder();
        sb.append("player: ").append(mc.getUser().getName()).append('\n');
        sb.append("clientVersion: ").append(mc.getLaunchedVersion()).append('\n');
        var server = mc.getCurrentServer();
        boolean inWorld = mc.player != null && mc.level != null;
        sb.append("connected: ").append(inWorld).append('\n');
        if (server != null) sb.append("server: ").append(server.ip).append('\n');
        sb.append("lastMessageId: ").append(log.lastId()).append('\n');
        sb.append("windowActive: ").append(mc.isWindowActive())
          .append(", minimized: ").append(mc.getWindow().isIconified())
          .append(", mouseGrabbed: ").append(mc.mouseHandler.isMouseGrabbed()).append('\n');
        var screen = mc.gui.screen();
        sb.append("screen: ").append(screen == null ? "none" : screenName(screen)).append('\n');
        if (inWorld) {
            LocalPlayer pl = mc.player;
            sb.append(String.format(Locale.ROOT, "position: %.2f %.2f %.2f%n", pl.getX(), pl.getY(), pl.getZ()));
            sb.append(String.format(Locale.ROOT, "yaw: %.1f, pitch: %.1f%n", pl.getYRot(), pl.getXRot()));
            sb.append("dimension: ").append(mc.level.dimension().identifier()).append('\n');
            sb.append("gameMode: ").append(mc.gameMode.getPlayerMode().getName()).append('\n');
            sb.append(String.format(Locale.ROOT, "health: %.1f/%.1f, food: %d, saturation: %.1f%n",
                    pl.getHealth(), pl.getMaxHealth(), pl.getFoodData().getFoodLevel(), pl.getFoodData().getSaturationLevel()));
            PlayerState.append(sb, pl);
            sb.append("selectedHotbarSlot: ").append(pl.getInventory().getSelectedSlot()).append('\n');
            sb.append("openWindow: ").append(openMenu(mc) != null).append('\n');
            var players = mc.getConnection().getOnlinePlayers();
            sb.append("onlinePlayers (").append(players.size()).append("): ");
            sb.append(String.join(", ", players.stream().map(pi -> pi.getProfile().name()).sorted().toList())).append('\n');
        }
        return sb.toString();
    }
}
