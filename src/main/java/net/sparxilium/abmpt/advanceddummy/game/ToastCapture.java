// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import net.minecraft.util.FormattedCharSequence;
import net.sparxilium.abmpt.advanceddummy.mixin.AdvancementToastAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.SystemToastAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.TutorialToastAccessor;

import java.util.ArrayList;
import java.util.List;

/**
 * 右上角提示（toast）的內容轉成文字，記進訊息紀錄的 {@code event}（格式 {@code toast [類型] 標題: 內容}），
 * 讓背景模式隱藏提示後 AI 仍讀得到（例如插件用成就提示顯示訊息）。
 */
public final class ToastCapture {
    private static volatile MessageLog log;

    private ToastCapture() {}

    public static void init(MessageLog messageLog) {
        log = messageLog;
    }

    /** 由 ToastManager 的 mixin 在 client 執行緒呼叫。 */
    public static void record(Toast toast) {
        MessageLog l = log;
        if (l == null) return;
        String text;
        try {
            text = describe(toast);
        } catch (RuntimeException e) {
            text = "toast [" + toast.getClass().getSimpleName() + "]";
        }
        l.add("event", text, null, null, null);
    }

    static String describe(Toast toast) {
        return switch (toast) {
            case AdvancementToast a -> {
                var adv = ((AdvancementToastAccessor) a).advanceddummy$advancement();
                var display = adv.value().display();
                String title = display.map(d -> Texts.plain(d.title())).orElse(adv.id().toString());
                String desc = display.map(d -> Texts.plain(d.description())).orElse("");
                String type = display.map(d -> d.type().getSerializedName()).orElse("task");
                yield "toast [advancement/" + type + "] " + title + (desc.isEmpty() ? "" : ": " + desc);
            }
            case SystemToast s -> {
                SystemToastAccessor acc = (SystemToastAccessor) s;
                yield "toast [system] " + join(acc.advanceddummy$titleLines()) + joinWithColon(acc.advanceddummy$messageLines());
            }
            case TutorialToast t -> "toast [tutorial] " + join(((TutorialToastAccessor) t).advanceddummy$lines());
            case RecipeToast r -> "toast [recipe] New recipes unlocked";
            default -> "toast [" + toast.getClass().getSimpleName() + "]";
        };
    }

    private static String joinWithColon(List<FormattedCharSequence> lines) {
        String s = join(lines);
        return s.isEmpty() ? "" : ": " + s;
    }

    private static String join(List<FormattedCharSequence> lines) {
        if (lines == null) return "";
        List<String> out = new ArrayList<>();
        for (FormattedCharSequence line : lines) {
            StringBuilder sb = new StringBuilder();
            line.accept((index, style, codePoint) -> {
                sb.appendCodePoint(codePoint);
                return true;
            });
            out.add(sb.toString());
        }
        return Texts.stripLegacy(String.join(" ", out)).strip();
    }
}
