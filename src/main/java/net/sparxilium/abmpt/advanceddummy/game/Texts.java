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
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.StringDecomposer;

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

    /** 和 TestDummy 相同的按鈕說明格式：{@code button [n] "文字" run_command /x insertion="..." (hover: ...)}。 */
    public static String describe(int index, Button b, boolean tagged) {
        StringBuilder sb = new StringBuilder("button [").append(index).append("] \"")
                .append(stripLegacy(b.text()).strip()).append('"');
        if (b.click() != null) sb.append(' ').append(describeClick(b.click()));
        if (b.insertion() != null) sb.append(" insertion=").append(quote(b.insertion()));
        if (b.hover() != null) sb.append(" (hover: ").append(describeHover(b.hover(), tagged).replace("\n", " / ")).append(')');
        return sb.toString();
    }

    public static String describe(int index, Button b) {
        return describe(index, b, false);
    }

    static String describeHover(HoverEvent h, boolean tagged) {
        return switch (h) {
            case HoverEvent.ShowText st -> tagged ? tagged(st.value(), Style.EMPTY) : plain(st.value());
            case HoverEvent.ShowItem si -> {
                var stack = si.item().create();
                String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                String count = stack.getCount() != 1 ? " x" + stack.getCount() : "";
                Component custom = stack.getCustomName();
                yield "item " + id + count + (custom != null ? " \"" + (tagged ? tagged(custom, Style.EMPTY) : plain(custom)) + "\"" : "");
            }
            case HoverEvent.ShowEntity se -> {
                var info = se.entity();
                String type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(info.type).toString();
                yield "entity " + type + info.name.map(n -> " \"" + (tagged ? tagged(n, Style.EMPTY) : plain(n)) + "\"").orElse("");
            }
            default -> h.action().getSerializedName();
        };
    }

    static String describeClick(ClickEvent e) {
        return switch (e) {
            case ClickEvent.RunCommand r -> "run_command " + r.command();
            case ClickEvent.SuggestCommand s -> "suggest_command " + s.command();
            case ClickEvent.OpenUrl u -> "open_url " + u.uri();
            case ClickEvent.CopyToClipboard cc -> "copy_to_clipboard " + cc.value();
            case ClickEvent.Custom cu -> "custom " + cu.id() + cu.payload().map(t -> " payload=" + t).orElse("");
            default -> e.action().getSerializedName();
        };
    }

    public static String quote(String s) {
        return new com.google.gson.JsonPrimitive(s).toString();
    }

    private static final String[] DECORATIONS = {"bold", "italic", "underlined", "strikethrough", "obfuscated"};

    /**
     * 類似 MiniMessage 的標記文字（和 TestDummy 的 {@code format: tagged} 相同）：照遊戲客戶端的方式套用樣式繼承與舊式 § 色碼，
     * {@code base} 是客戶端先套用的樣式（例如 lore 的暗紫色斜體）。原本的 {@code <} 寫成 {@code \<}。
     */
    public static String tagged(Component c, Style base) {
        StringBuilder out = new StringBuilder();
        StringBuilder buf = new StringBuilder();
        String[][] cur = {null};
        StringDecomposer.iterateFormatted(c, base, (index, style, cp) -> {
            String[] tags = tagsOf(style);
            if (cur[0] != null && !java.util.Arrays.equals(cur[0], tags)) {
                flush(out, buf, cur[0]);
            }
            cur[0] = tags;
            if (cp == '<') buf.append('\\');
            buf.appendCodePoint(cp);
            return true;
        });
        if (cur[0] != null) flush(out, buf, cur[0]);
        return out.toString();
    }

    private static String[] tagsOf(Style s) {
        List<String> t = new ArrayList<>();
        TextColor color = s.getColor();
        if (color != null) t.add(color.serialize().toLowerCase(java.util.Locale.ROOT));
        boolean[] d = {s.isBold(), s.isItalic(), s.isUnderlined(), s.isStrikethrough(), s.isObfuscated()};
        for (int i = 0; i < d.length; i++) if (d[i]) t.add(DECORATIONS[i]);
        return t.toArray(String[]::new);
    }

    private static void flush(StringBuilder out, StringBuilder buf, String[] tags) {
        if (buf.isEmpty()) return;
        for (String t : tags) out.append('<').append(t).append('>');
        out.append(buf);
        for (int i = tags.length - 1; i >= 0; i--) out.append("</").append(tags[i]).append('>');
        buf.setLength(0);
    }

    /** 依 format 參數輸出純文字或標記文字。 */
    public static String render(Component c, boolean tagged) {
        return tagged ? tagged(c, Style.EMPTY) : plain(c);
    }
}
