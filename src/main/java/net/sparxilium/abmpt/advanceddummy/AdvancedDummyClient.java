// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.sparxilium.abmpt.advanceddummy.game.ChatCapture;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.ToastCapture;
import net.sparxilium.abmpt.advanceddummy.mcp.HttpGuard;
import net.sparxilium.abmpt.advanceddummy.mcp.McpHttpServer;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.tools.BlockTools;
import net.sparxilium.abmpt.advanceddummy.tools.ChatTools;
import net.sparxilium.abmpt.advanceddummy.tools.ConnectionTools;
import net.sparxilium.abmpt.advanceddummy.tools.BookTools;
import net.sparxilium.abmpt.advanceddummy.tools.EffectTools;
import net.sparxilium.abmpt.advanceddummy.tools.EntityTools;
import net.sparxilium.abmpt.advanceddummy.tools.MoveTools;
import net.sparxilium.abmpt.advanceddummy.tools.ScreenTools;
import net.sparxilium.abmpt.advanceddummy.tools.HudTools;
import net.sparxilium.abmpt.advanceddummy.tools.ItemTools;
import net.sparxilium.abmpt.advanceddummy.tools.ScreenshotTool;
import net.sparxilium.abmpt.advanceddummy.tools.StatusTools;
import net.sparxilium.abmpt.advanceddummy.tools.WindowTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 模組進入點：讀取設定、開始擷取訊息、啟動只綁定 127.0.0.1 的 MCP 服務。 */
public final class AdvancedDummyClient implements ClientModInitializer {
    public static final String MOD_ID = "abmpt-advanceddummy";
    private static final Logger LOG = LoggerFactory.getLogger("ABMPT-AdvancedDummy");

    static final String INSTRUCTIONS = """
            ABMPT-AdvancedDummy controls one real Minecraft client (the player the launcher logged in with).
            Tool names and parameters follow ABMPT-TestDummy so the same test scripts work on both; the bot parameter is accepted
            and ignored. Use connect to join a server, bot-status to check state, run-command / read-chat / wait-for-message for
            messages (send-chat and run-command return a cursor to pass as sinceId), click-chat for chat buttons, get-hud for the
            scoreboard / boss bars / tab list, get-window / click-window for GUIs opened with use-item, interact-block or
            interact-entity, get-screen / click-screen / fill-screen for every other screen (server dialogs, anvil rename, confirm,
            death, disconnect, books) as plain text, read-effects for sounds and particles, and screenshot only when the visual
            result matters. move-to / press-keys walk with the movement keys (no path-finding; teleport with run-command tp for
            long distances). Reach and line of sight are those of a real player. format: "tagged" shows colors as tags.
            Regular expressions are Java syntax and match plain text.""";

    private McpHttpServer server;

    @Override
    public void onInitializeClient() {
        String version = FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
        DummyConfig config;
        try {
            config = DummyConfig.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID));
        } catch (Exception e) {
            LOG.error("Failed to load configuration; MCP server not started", e);
            return;
        }

        BackgroundMode.set(config.backgroundMode());
        MessageLog log = new MessageLog(500);
        new ChatCapture(log).register();
        ToastCapture.init(log);
        net.sparxilium.abmpt.advanceddummy.game.Movement.INSTANCE.init();

        McpProtocol protocol = new McpProtocol("ABMPT-AdvancedDummy", version, INSTRUCTIONS, LOG::warn);
        new StatusTools(log).register(protocol);
        new ConnectionTools().register(protocol);
        new ChatTools(log).register(protocol);
        new WindowTools(log).register(protocol);
        new BlockTools(log).register(protocol);
        new HudTools().register(protocol);
        new ItemTools(log).register(protocol);
        new EntityTools(log).register(protocol);
        new EffectTools().register(protocol);
        new ScreenTools(log).register(protocol);
        new BookTools(log).register(protocol);
        new MoveTools(log).register(protocol);
        new ScreenshotTool().register(protocol);

        server = new McpHttpServer(protocol, new HttpGuard(config.token(), config.port()), config.port(), LOG::warn);
        try {
            server.start();
            LOG.info("MCP server listening on http://127.0.0.1:{}/mcp (token in {})", config.port(), config.tokenFile());
        } catch (Exception e) {
            LOG.error("Failed to start MCP server on 127.0.0.1:{}", config.port(), e);
            server = null;
            return;
        }
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            if (server != null) server.stop();
        });
    }
}
