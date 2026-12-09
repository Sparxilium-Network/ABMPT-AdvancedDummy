// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 把客戶端收到的訊息寫進 {@link MessageLog}：玩家聊天、系統訊息、action bar、title／subtitle，
 * 以及自己的事件（進入伺服器、斷線、死亡、重生）。
 */
public final class ChatCapture {
    private final MessageLog log;
    private boolean wasInWorld;
    private boolean wasDead;
    private Screen lastDisconnectScreen;

    public ChatCapture(MessageLog log) {
        this.log = log;
    }

    public void register() {
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, receptionTime) ->
                add("chat", message, sender != null ? sender.name() : null));
        ClientReceiveMessageEvents.GAME.register((message, overlay) ->
                add(overlay ? "actionbar" : "system", message, null));
        ClientReceiveMessageEvents.TITLE.register(title -> add("title", title, null));
        ClientReceiveMessageEvents.SUBTITLE.register(subtitle -> add("subtitle", subtitle, null));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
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

    private void tick(Minecraft mc) {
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
