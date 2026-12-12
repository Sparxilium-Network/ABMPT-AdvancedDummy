// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.neoforge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.sparxilium.abmpt.advanceddummy.AdvancedDummyClient;
import net.sparxilium.abmpt.advanceddummy.McpService;
import net.sparxilium.abmpt.advanceddummy.WindowBrand;
import net.sparxilium.abmpt.advanceddummy.activity.ActivityHud;
import net.sparxilium.abmpt.advanceddummy.activity.McpModeKey;
import net.sparxilium.abmpt.advanceddummy.game.ChatCapture;
import net.sparxilium.abmpt.advanceddummy.game.Movement;
import net.sparxilium.abmpt.advanceddummy.game.ToastCapture;
import net.sparxilium.abmpt.advanceddummy.platform.Platform;
import net.sparxilium.abmpt.advanceddummy.privacy.PrivacyClient;
import net.sparxilium.abmpt.advanceddummy.ui.SettingsScreen;

import java.util.UUID;

/** NeoForge 進入點：初始化共用的程式，再把 NeoForge 的事件轉給它。 */
@Mod(value = AdvancedDummyNeoForge.MOD_ID, dist = Dist.CLIENT)
public final class AdvancedDummyNeoForge {
    /** NeoForge 的 modId 不能有連字號（資源命名空間在 neoforge.mods.toml 以 namespace 沿用 abmpt-advanceddummy）。 */
    public static final String MOD_ID = "abmpt_advanceddummy";

    public AdvancedDummyNeoForge(IEventBus modBus, ModContainer container) {
        PrivacyClient.init();
        AdvancedDummyClient.init(Platform.configDir(), container.getModInfo().getVersion().toString());
        // 模組清單的「設定」按鈕也開同一個設定畫面
        container.registerExtensionPoint(IConfigScreenFactory.class, (IConfigScreenFactory) (mod, parent) -> new SettingsScreen(parent));

        // 切換 MCP 模式的按鍵（「控制」設定裡可以改）
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> {
            e.registerCategory(McpModeKey.CATEGORY);
            e.register(McpModeKey.KEY);
        });

        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ClientTickEvent.Pre.class, e -> Movement.INSTANCE.tick(Minecraft.getInstance()));
        bus.addListener(ClientTickEvent.Post.class, e -> WindowBrand.tick(Minecraft.getInstance()));
        bus.addListener(ClientTickEvent.Post.class, e -> net.sparxilium.abmpt.advanceddummy.tools.TaskTools.tickJobs(Minecraft.getInstance()));
        bus.addListener(ClientTickEvent.Post.class, e -> {
            ChatCapture chat = AdvancedDummyClient.chat;
            if (chat != null) chat.tick(Minecraft.getInstance());
            ToastCapture.flushRecipes();
        });
        bus.addListener(ClientChatReceivedEvent.class, AdvancedDummyNeoForge::onChat);
        // 右上角 AI 動作紀錄：遊戲畫面上，或畫在其他畫面之上
        bus.addListener(RenderGuiEvent.Post.class, e -> {
            if (Minecraft.getInstance().gui.screen() == null) ActivityHud.extract(e.getGuiGraphics());
        });
        bus.addListener(ScreenEvent.Render.Post.class, e -> ActivityHud.extract(e.getGuiGraphics()));
        bus.addListener(GameShuttingDownEvent.class, e -> {
            McpService mcp = McpService.get();
            if (mcp != null) mcp.stop();
        });
    }

    private static void onChat(ClientChatReceivedEvent e) {
        ChatCapture chat = AdvancedDummyClient.chat;
        if (chat == null) return;
        if (e instanceof ClientChatReceivedEvent.System s) {
            chat.system(e.getMessage(), s.isOverlay());
        } else {
            chat.chat(e.getMessage(), senderName(e.getSender()));
        }
    }

    private static String senderName(UUID id) {
        if (id == null || id.equals(new UUID(0, 0))) return null;
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection != null ? connection.getPlayerInfo(id) : null;
        return info != null ? info.getProfile().name() : null;
    }
}
