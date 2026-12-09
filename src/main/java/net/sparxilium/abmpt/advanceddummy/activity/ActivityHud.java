// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.activity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 右上角的 AI 動作紀錄：最近 5 筆工具呼叫（10 秒後淡出，或常駐）；在 MCP 模式或自動鎖定時在最上面常駐提示。
 * 在遊戲畫面與其他畫面上都會畫（由載入器的繪製事件呼叫）。
 */
public final class ActivityHud {
    private static final int MARGIN = 4;
    private static final int PAD = 3;
    private static final int LINE = 11;
    private static final long FADE_OUT_MS = 2_000;
    // 和設定畫面（ui.FlatWidgets）一致的顏色
    private static final int TEXT = 0xFFE6E6E6;
    private static final int WARN = 0xFFE5C07B;

    private ActivityHud() {}

    public static void extract(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int right = g.guiWidth() - MARGIN;
        int y = MARGIN;

        if (Activity.inMcpMode()) {
            Component lock = Component.translatable("abmpt-advanceddummy.activity.mcpMode", McpModeKey.keyName());
            y = line(g, font, lock.getString(), right, y, WARN, 0xFF);
        } else if (Activity.locked()) {
            Component lock = Component.translatable("abmpt-advanceddummy.activity.locked", McpModeKey.keyName(), Activity.lockSecondsLeft());
            y = line(g, font, lock.getString(), right, y, WARN, 0xFF);
        }

        ActivityConfig.Hud mode = ActivityConfig.get().hud();
        if (mode == ActivityConfig.Hud.OFF) return;
        List<Activity.Entry> entries = Activity.recent();
        long now = System.currentTimeMillis();
        // 新的在上面
        for (int i = entries.size() - 1; i >= 0; i--) {
            Activity.Entry e = entries.get(i);
            int alpha = 0xFF;
            if (mode == ActivityConfig.Hud.FADE) {
                long age = now - e.timeMs();
                if (age >= Activity.FADE_MS) continue;
                long left = Activity.FADE_MS - age;
                if (left < FADE_OUT_MS) alpha = (int) (0xFF * left / FADE_OUT_MS);
                if (alpha < 8) continue;
            }
            y = line(g, font, e.text(), right, y, TEXT, alpha);
        }
    }

    private static int line(GuiGraphicsExtractor g, Font font, String text, int right, int y, int color, int alpha) {
        int w = font.width(text);
        int bgAlpha = 0xA0 * alpha / 0xFF;
        g.fill(right - w - PAD * 2, y, right, y + LINE, bgAlpha << 24 | 0x101214);
        g.text(font, text, right - w - PAD, y + 2, (alpha << 24) | (color & 0xFFFFFF), false);
        return y + LINE + 1;
    }
}
