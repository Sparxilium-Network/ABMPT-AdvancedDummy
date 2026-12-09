// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 把客戶端收到的訊息寫進 {@link MessageLog}：玩家聊天、系統訊息、action bar、title／subtitle，
 * 以及自己的事件（進入伺服器、斷線、死亡、重生）。訊息與 tick 由載入器的進入點轉進來，title／subtitle 由
 * {@code TitleCaptureMixin} 轉進來。
 */
public final class ChatCapture {
    /** 目前使用的實例（給 mixin 用；MCP 沒有啟動時為 null）。 */
    public static volatile ChatCapture instance;

    private final MessageLog log;
    private boolean wasInWorld;
    private boolean wasDead;
    private Screen lastDisconnectScreen;

    public ChatCapture(MessageLog log) {
        this.log = log;
    }

    /** 玩家聊天；sender 是送出者的名稱（不知道時為 null）。 */
    public void chat(Component message, String sender) {
        add("chat", message, sender);
    }

    /** 系統訊息；overlay 為 true 時是 action bar。 */
    public void system(Component message, boolean overlay) {
        add(overlay ? "actionbar" : "system", message, null);
    }

    public void title(Component title) {
        add("title", title, null);
    }

    public void subtitle(Component subtitle) {
        add("subtitle", subtitle, null);
    }

    private void add(String type, Component c, String sender) {
        List<String> buttons = new ArrayList<>();
        List<Texts.Button> found = Texts.buttons(c);
        for (int i = 0; i < found.size(); i++) buttons.add(Texts.describe(i + 1, found.get(i)));
        log.add(type, Texts.plain(c), sender, Texts.json(c), buttons, c);
    }

    public void event(String text) {
        log.add("event", text, null, null, null);
    }

    /** 每個 client tick 結束時呼叫。 */
    public void tick(Minecraft mc) {
        boolean inWorld = mc.player != null && mc.level != null;
        if (inWorld && !wasInWorld) {
            var server = mc.getCurrentServer();
            event("spawn" + (server != null ? " on " + server.ip : ""));
        } else if (!inWorld && wasInWorld) {
            event("disconnected");
        }
        wasInWorld = inWorld;

        if (inWorld) {
            boolean dead = mc.player.isDeadOrDying();
            if (dead && !wasDead) event("death");
            else if (!dead && wasDead) event("respawn");
            wasDead = dead;
        } else {
            wasDead = false;
        }

        Screen screen = mc.gui.screen();
        if (screen instanceof DisconnectedScreen && screen != lastDisconnectScreen) {
            lastDisconnectScreen = screen;
            event("kick: " + Texts.plain(screen.getNarrationMessage()));
        }
    }
}
