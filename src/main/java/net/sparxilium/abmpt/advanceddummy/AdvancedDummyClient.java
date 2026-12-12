// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import net.sparxilium.abmpt.advanceddummy.activity.ActivityConfig;
import net.sparxilium.abmpt.advanceddummy.game.ChatCapture;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.ToastCapture;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.tools.BlockTools;
import net.sparxilium.abmpt.advanceddummy.tools.ChatTools;
import net.sparxilium.abmpt.advanceddummy.tools.ConnectionTools;
import net.sparxilium.abmpt.advanceddummy.tools.CraftTools;
import net.sparxilium.abmpt.advanceddummy.tools.BookTools;
import net.sparxilium.abmpt.advanceddummy.tools.EffectTools;
import net.sparxilium.abmpt.advanceddummy.tools.EntityTools;
import net.sparxilium.abmpt.advanceddummy.tools.MoveTools;
import net.sparxilium.abmpt.advanceddummy.tools.TaskTools;
import net.sparxilium.abmpt.advanceddummy.tools.WorldTools;
import net.sparxilium.abmpt.advanceddummy.tools.ScreenTools;
import net.sparxilium.abmpt.advanceddummy.tools.HudTools;
import net.sparxilium.abmpt.advanceddummy.tools.ItemTools;
import net.sparxilium.abmpt.advanceddummy.tools.ScreenshotTool;
import net.sparxilium.abmpt.advanceddummy.tools.StatusTools;
import net.sparxilium.abmpt.advanceddummy.tools.WindowTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/** 模組進入點：讀取設定、開始擷取訊息、啟動 MCP 服務（預設只綁定 127.0.0.1）。 */
public final class AdvancedDummyClient {
    public static final String MOD_ID = "abmpt-advanceddummy";
    /** 模組版本（設定畫面顯示用）。 */
    public static volatile String version = "unknown";
    private static final Logger LOG = LoggerFactory.getLogger("ABMPT-AdvancedDummy");

    static final String INSTRUCTIONS = """
            ABMPT-AdvancedDummy controls one real Minecraft client (the player the launcher logged in with).
            Tool names and parameters follow ABMPT-TestDummy so the same test scripts work on both; the bot parameter is accepted
            and ignored. Use connect to join a server, bot-status to check state, run-command / read-chat / wait-for-message for
            messages (send-chat and run-command return a cursor to pass as sinceId), click-chat for chat buttons, get-hud for the
            scoreboard / boss bars / tab list, get-window / click-window for GUIs opened with use-item, interact-block or
            interact-entity (open-inventory for your own inventory; craft to craft in it or at a crafting table), get-screen / click-screen / fill-screen for every other screen (server dialogs, anvil rename, confirm,
            death, disconnect, books) as plain text, read-effects for sounds and particles, and screenshot only when the visual
            result matters. move-to / press-keys walk with the movement keys (move-to finds a path, dig: true breaks leaves and soft blocks; pickup-nearby collects drops; teleport with run-command tp for
            long distances). Reach and line of sight are those of a real player. format: "tagged" shows colors as tags.
            Regular expressions are Java syntax and match plain text.""";

    /** 訊息擷取（載入器把聊天、tick 事件轉給它）；設定載入失敗時為 null。 */
    public static volatile ChatCapture chat;

    private AdvancedDummyClient() {
    }

    /**
     * 由載入器的進入點呼叫：讀設定、註冊工具、啟動 MCP。事件（tick、聊天、關閉遊戲）由進入點轉給
     * {@link #chat}、{@code Movement}、{@code ToastCapture} 與 {@link McpService}。
     */
    public static void init(Path configDir, String modVersion) {
        version = modVersion;
        DummyConfig config;
        try {
            config = DummyConfig.load(configDir.resolve(MOD_ID));
        } catch (Exception e) {
            LOG.error("Failed to load configuration; MCP server not started", e);
            return;
        }

        BackgroundMode.set(config.backgroundMode());
        BackgroundMode.load(configDir.resolve(MOD_ID));
        ActivityConfig.load(configDir.resolve(MOD_ID));
        Activity.setAnnouncer(AdvancedDummyClient::announce);
        MessageLog log = new MessageLog(500);
        chat = new ChatCapture(log);
        ChatCapture.instance = chat;
        ToastCapture.init(log);

        McpProtocol protocol = new McpProtocol("ABMPT-AdvancedDummy", version, INSTRUCTIONS, LOG::warn);
        new StatusTools(log).register(protocol);
        new ConnectionTools().register(protocol);
        new ChatTools(log).register(protocol);
        new WindowTools(log).register(protocol);
        new CraftTools(log).register(protocol);
        new BlockTools(log).register(protocol);
        new HudTools().register(protocol);
        new ItemTools(log).register(protocol);
        new EntityTools(log).register(protocol);
        new EffectTools().register(protocol);
        new WorldTools().register(protocol);
        new TaskTools(log).register(protocol);
        TaskTools.registerJobs(protocol, log);
        protocol.setCallGate(TaskTools::refuseDuringJob);
        new ScreenTools(log).register(protocol);
        new BookTools(log).register(protocol);
        new MoveTools(log).register(protocol);
        new ScreenshotTool().register(protocol);

        protocol.setCallListener(Activity::onToolCall);
        McpService.init(protocol, configDir.resolve(MOD_ID), config, LOG).start();
    }

    /** 在聊天欄說明 AI 正在做什麼：送到伺服器，或只顯示在自己的聊天欄。在遊戲執行緒執行。 */
    private static void announce(String text, boolean toServer) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (toServer) {
                ClientPacketListener connection = mc.getConnection();
                if (connection != null && mc.player != null) connection.sendChat(text);
            } else {
                mc.gui.hud.getChat().addClientSystemMessage(Component.literal(text).withStyle(ChatFormatting.GRAY));
            }
        });
    }
}
