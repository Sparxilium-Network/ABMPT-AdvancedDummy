// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Component 與文字、JSON、按鈕描述之間的轉換。需要在 client 執行緒呼叫。 */
public final class Texts {
    private Texts() {}

    /** 純文字（Component 本身沒有 § 色碼時就是玩家看到的字；舊式 § 色碼另外去除）。 */
    public static String plain(Component c) {
        return stripLegacy(c.getString());
    }

    public static String stripLegacy(String s) {
        return s.replaceAll("§[0-9a-fk-orA-FK-ORxX]", "");
    }

    /** 以遊戲的 codec 轉成 JSON，保留 click_event、hover_event 等所有欄位。 */
    public static JsonElement json(Component c) {
        Minecraft mc = Minecraft.getInstance();
        var ops = mc.getConnection() != null
                ? mc.getConnection().registryAccess().createSerializationContext(JsonOps.INSTANCE)
                : JsonOps.INSTANCE;
        return ComponentSerialization.CODEC.encodeStart(ops, c).result().orElse(null);
    }

    public record Button(String text, ClickEvent click, HoverEvent hover, String insertion) {}

    /** 找出訊息中可點擊、可懸停或有 insertion 的部分；相鄰且樣式事件相同的片段合併為一個按鈕。 */
    public static List<Button> buttons(Component c) {
        List<Button> out = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        Style[] cur = {null};
        c.<Object>visit((style, s) -> {
            boolean interactive = style.getClickEvent() != null || style.getHoverEvent() != null || style.getInsertion() != null;
            Style prev = cur[0];
            boolean same = prev != null && interactive
                    && Objects.equals(prev.getClickEvent(), style.getClickEvent())
                    && Objects.equals(prev.getHoverEvent(), style.getHoverEvent())
                    && Objects.equals(prev.getInsertion(), style.getInsertion());
            if (!same && prev != null) {
                out.add(new Button(text.toString(), prev.getClickEvent(), prev.getHoverEvent(), prev.getInsertion()));
                text.setLength(0);
                cur[0] = null;
            }
            if (interactive) {
                cur[0] = style;
                text.append(s);
            }
            return Optional.empty();
        }, Style.EMPTY);
        if (cur[0] != null) {
            Style p = cur[0];
            out.add(new Button(text.toString(), p.getClickEvent(), p.getHoverEvent(), p.getInsertion()));
        }
        return out;
    }

    /** 和 TestDummy 相同的按鈕說明格式：{@code button [n] "文字" run_command /x (hover: ...)}。 */
    public static String describe(int index, Button b) {
        StringBuilder sb = new StringBuilder("button [").append(index).append("] \"")
                .append(stripLegacy(b.text()).strip()).append('"');
        if (b.click() != null) sb.append(' ').append(describeClick(b.click()));
        if (b.insertion() != null) sb.append(" insertion ").append(b.insertion());
        if (b.hover() instanceof HoverEvent.ShowText st) {
            sb.append(" (hover: ").append(plain(st.value()).replace('\n', ' ')).append(')');
        }
        return sb.toString();
    }

    static String describeClick(ClickEvent e) {
        return switch (e) {
            case ClickEvent.RunCommand r -> "run_command " + r.command();
            case ClickEvent.SuggestCommand s -> "suggest_command " + s.command();
            case ClickEvent.OpenUrl u -> "open_url " + u.uri();
            case ClickEvent.CopyToClipboard cc -> "copy_to_clipboard " + cc.value();
            case ClickEvent.Custom cu -> "custom " + cu.id();
            default -> e.action().getSerializedName();
        };
    }
}
