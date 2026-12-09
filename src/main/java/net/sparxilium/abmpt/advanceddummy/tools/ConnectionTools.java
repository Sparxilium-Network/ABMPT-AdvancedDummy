// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * 連線管理。TestDummy 用 bot-create 建立機器人並連線；這裡客戶端已經存在，所以改為 connect，
 * disconnect／reconnect 沿用 TestDummy 的名稱。
 */
public final class ConnectionTools {
    private volatile String lastAddress;

    public void register(McpProtocol p) {
        p.register(new Tool("connect",
                "Connect this client to a server and wait until the player is in the world (TestDummy's bot-create equivalent; "
                        + "the account is whatever the launcher logged in with).",
                withBot(Schema.object()
                        .string("host", "Server host.", true)
                        .integer("port", "Game port (default 25565).", false)
                        .integer("timeoutMs", "Default 30000, max 120000.", false)).build(),
                a -> {
                    Args args = new Args(a);
                    String host = args.string("host").strip();
                    int port = (int) args.optLong("port", 25565, 1, 65535);
                    return connect(host + ":" + port, args.optLong("timeoutMs", 30_000, 1000, 120_000));
                }));
        p.register(new Tool("disconnect",
                "Leave the server and return to the title screen.",
                withBot(Schema.object()).build(),
                a -> {
                    disconnect();
                    return ToolResult.text("Disconnected.");
                }));
        p.register(new Tool("reconnect",
                "Leave (if connected) and join the last server again, waiting until the player is in the world.",
                withBot(Schema.object().integer("timeoutMs", "Default 30000, max 120000.", false)).build(),
                a -> {
                    String addr = lastAddress != null ? lastAddress : onClient(() -> {
                        var s = Minecraft.getInstance().getCurrentServer();
                        return s == null ? null : s.ip;
                    });
                    if (addr == null) throw new ToolException("No previous server. Use connect first.");
                    disconnect();
                    return connect(addr, new Args(a).optLong("timeoutMs", 30_000, 1000, 120_000));
                }));
    }

    private void disconnect() throws Exception {
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null) mc.disconnectFromWorld(Component.literal("Disconnected by ABMPT-AdvancedDummy"));
            return null;
        });
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            if (onClient(() -> Minecraft.getInstance().level == null)) return;
            sleep(100);
        }
        throw new ToolException("Still connected after 10 s.");
    }

    private ToolResult connect(String address, long timeoutMs) throws Exception {
        if (!ServerAddress.isValidAddress(address)) throw new ToolException("Invalid server address: " + address);
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null) throw new ToolException("Already connected. Use disconnect or reconnect first.");
            Screen parent = new TitleScreen();
            ConnectScreen.startConnecting(parent, mc, ServerAddress.parseString(address),
                    new ServerData(address, address, ServerData.Type.OTHER), false, null);
            return null;
        });
        lastAddress = address;
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            sleep(200);
            String state = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                Screen s = mc.gui.screen();
                if (s instanceof DisconnectedScreen) return "failed:" + Texts.plain(s.getNarrationMessage());
                boolean loading = s instanceof ConnectScreen || s instanceof LevelLoadingScreen;
                if (mc.player != null && mc.level != null && !loading) return "ok";
                return null;
            });
            if (state == null) continue;
            if (state.startsWith("failed:")) return ToolResult.error("Connection failed: " + state.substring(7));
            return ToolResult.text("Connected to " + address + ".");
        }
        return ToolResult.error("Not in the world after " + timeoutMs + " ms (still connecting or loading).");
    }
}
