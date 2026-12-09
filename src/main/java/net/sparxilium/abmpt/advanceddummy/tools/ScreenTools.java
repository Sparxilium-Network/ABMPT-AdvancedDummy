// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ItemDisplayWidget;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;
import net.sparxilium.abmpt.advanceddummy.mixin.BookViewScreenAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.DeathScreenAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.ItemDisplayWidgetAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.ScreenAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.SliderAccessor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * 任何畫面（不是容器）的文字內容與操作：伺服器 Dialog、鐵砧改名、確認畫面、斷線畫面、死亡畫面、書本等。
 * 以元件為單位讀取，不需要截圖。
 */
public final class ScreenTools {
    /** Enter 鍵，按鈕用鍵盤觸發和滑鼠點擊的效果相同。 */
    private static final KeyEvent ENTER = new KeyEvent(257, 0, 0);

    private final MessageLog log;

    public ScreenTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("get-screen",
                "Read the open screen as text, without a screenshot: its type and title, then every element in order with an index: "
                        + "text, buttons (inactive ones marked), text fields with their value, checkboxes, sliders, cycle buttons and "
                        + "items. Works for server dialogs (26.x /dialog: body text, inputs and action buttons), the anvil rename "
                        + "field, confirm screens, the disconnect screen (kick reason), the death screen (cause and Respawn), books "
                        + "(all pages), the chat-signing prompt and the title/pause menus. Containers are listed by get-window instead.",
                formatParam(withBot(Schema.object())).build(),
                a -> {
                    boolean tagged = tagged(new Args(a));
                    return ToolResult.text(onClient(() -> describe(Minecraft.getInstance(), tagged)));
                }));
        p.register(new Tool("click-screen",
                "Press a button on the open screen (dialog action, Confirm/Cancel, Respawn, Back to server list, ...) by index from "
                        + "get-screen or by part of its label. Returns the screen afterwards and the messages received.",
                formatParam(withBot(target(Schema.object())
                        .integer("waitMs", "Wait after clicking (default 500).", false))).build(),
                a -> click(new Args(a))));
        p.register(new Tool("fill-screen",
                "Set an input on the open screen, by index from get-screen or by part of its label (or of the text just before it): "
                        + "\"text\" for text fields (dialog text inputs, the anvil rename field, which the server sees as you type), "
                        + "\"checked\" for checkboxes, \"value\" 0-1 for sliders (fraction of the range), \"option\" for cycle "
                        + "buttons (clicks until the label contains it). Returns the screen afterwards.",
                formatParam(withBot(target(Schema.object())
                        .string("text", "Text for a text field (replaces its content).", false)
                        .bool("checked", "For a checkbox.", false)
                        .number("value", "For a slider: 0 = minimum, 1 = maximum.", false)
                        .string("option", "For a cycle button: part of the wanted value.", false)
                        .integer("waitMs", "Wait afterwards (default 300).", false))).build(),
                a -> fill(new Args(a))));
    }

    private static Schema target(Schema s) {
        return s.integer("index", "Element index from get-screen. Not needed when the screen has only one element of that kind.", false)
                .string("label", "Part of the element's label (case-insensitive), instead of index.", false);
    }

    // ---- 元件列舉 ----

    private record Element(int index, Object widget, String line, String label) {}

    /** 依畫面上的順序列出元件（含容器裡的，例如 Dialog 可捲動的內容）。 */
    private static List<Element> elements(Screen screen, boolean tagged) {
        List<Object> raw = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Renderable r : ((ScreenAccessor) screen).advanceddummy$renderables()) collect(r, raw, seen);
        for (GuiEventListener l : screen.children()) collect(l, raw, seen);
        List<Element> out = new ArrayList<>();
        String lastText = "";
        for (Object w : raw) {
            String line = line(w, tagged);
            if (line == null) continue;
            String label = w instanceof AbstractWidget aw ? Texts.plain(aw.getMessage()) : "";
            if (w instanceof EditBox || w instanceof MultiLineEditBox || w instanceof AbstractSliderButton) {
                label = label + " " + lastText;
            }
            if (w instanceof AbstractStringWidget) lastText = label;
            out.add(new Element(out.size(), w, line, label.trim()));
        }
        return out;
    }

    private static void collect(Object o, List<Object> out, Set<Object> seen) {
        if (!seen.add(o)) return;
        if (o instanceof AbstractWidget && !(o instanceof ContainerEventHandler)) {
            if (((AbstractWidget) o).visible) out.add(o);
            return;
        }
        if (o instanceof ContainerEventHandler c) {
            if (o instanceof AbstractWidget w && !w.visible) return;
            for (GuiEventListener child : c.children()) collect(child, out, seen);
        }
    }

    private static String line(Object w, boolean tagged) {
        if (w instanceof AbstractStringWidget s) {
            String t = Texts.render(s.getMessage(), tagged);
            return t.isBlank() ? null : "text: " + t.replace("\n", "\n      ");
        }
        if (w instanceof EditBox e) {
            return "text field " + quote(e.getMessage(), tagged) + ": " + Texts.quote(e.getValue()) + inactive(e);
        }
        if (w instanceof MultiLineEditBox e) {
            return "multi-line text field " + quote(e.getMessage(), tagged) + ": " + Texts.quote(e.getValue()) + inactive(e);
        }
        if (w instanceof Checkbox c) {
            return "checkbox " + quote(c.getMessage(), tagged) + ": " + (c.selected() ? "checked" : "unchecked") + inactive(c);
        }
        if (w instanceof CycleButton<?> c) return "cycle button " + quote(c.getMessage(), tagged) + inactive(c);
        if (w instanceof AbstractSliderButton s) {
            return String.format(Locale.ROOT, "slider %s (at %.3f of the range)%s", quote(s.getMessage(), tagged),
                    ((SliderAccessor) s).advanceddummy$value(), inactive(s));
        }
        if (w instanceof AbstractButton b) {
            String msg = Texts.render(b.getMessage(), tagged);
            return "button " + (msg.isBlank() ? "(icon)" : Texts.quote(msg)) + inactive(b);
        }
        if (w instanceof ItemDisplayWidget i) {
            return "item: " + Items.describe(((ItemDisplayWidgetAccessor) i).advanceddummy$itemStack(), tagged);
        }
        if (w instanceof AbstractWidget aw) {
            String msg = Texts.render(aw.getMessage(), tagged);
            return msg.isBlank() ? null : aw.getClass().getSimpleName() + " " + Texts.quote(msg);
        }
        return null;
    }

    private static String quote(Component c, boolean tagged) {
        return Texts.quote(Texts.render(c, tagged));
    }

    private static String inactive(AbstractWidget w) {
        return w.isActive() ? "" : " (inactive)";
    }

    static String describe(Minecraft mc, boolean tagged) {
        Screen screen = mc.gui.screen();
        if (screen == null) return "No screen open.";
        StringBuilder sb = new StringBuilder("Screen ").append(screen.getClass().getSimpleName())
                .append(" \"").append(Texts.render(screen.getTitle(), tagged)).append("\"");
        if (mc.player != null && openMenu(mc) != null) sb.append(" (a container: get-window lists its slots)");
        if (screen instanceof DialogScreen<?>) sb.append(" (server dialog)");
        sb.append('\n');
        // 直接畫在畫面上、不是元件的文字
        if (screen instanceof DeathScreen d) {
            Component cause = ((DeathScreenAccessor) d).advanceddummy$causeOfDeath();
            if (cause != null) sb.append("cause of death: ").append(Texts.render(cause, tagged)).append('\n');
        }
        if (screen instanceof BookViewScreen b) {
            BookViewScreenAccessor ba = (BookViewScreenAccessor) b;
            BookViewScreen.BookAccess book = ba.advanceddummy$bookAccess();
            sb.append("book: ").append(book.getPageCount()).append(" page(s), showing page ")
              .append(ba.advanceddummy$currentPage() + 1).append('\n');
            for (int i = 0; i < book.getPageCount(); i++) {
                sb.append("  page ").append(i + 1).append(": ")
                  .append(Texts.render(book.getPage(i), tagged).replace("\n", "\n    ")).append('\n');
            }
        }
        String title = Texts.plain(screen.getTitle());
        String narration = Texts.plain(screen.getNarrationMessage());
        if (!narration.isBlank() && !narration.equals(title) && !(screen instanceof BookViewScreen)) {
            sb.append("message: ").append(narration).append('\n');
        }
        List<Element> els = elements(screen, tagged);
        if (els.isEmpty()) sb.append("(no elements)\n");
        for (Element e : els) sb.append("  [").append(e.index).append("] ").append(e.line).append('\n');
        return sb.toString();
    }

    private static Element find(Screen screen, Args a, Class<?>... kinds) throws ToolException {
        List<Element> els = elements(screen, false);
        List<Element> candidates = new ArrayList<>();
        for (Element e : els) {
            for (Class<?> k : kinds) if (k.isInstance(e.widget)) candidates.add(e);
        }
        if (a.has("index")) {
            int i = (int) a.optLong("index", 0, 0, 10_000);
            for (Element e : els) {
                if (e.index == i) {
                    if (!candidates.contains(e)) throw new ToolException("Element [" + i + "] cannot do that: " + e.line);
                    return e;
                }
            }
            throw new ToolException("No element [" + i + "]; get-screen lists " + els.size() + ".");
        }
        String label = a.optString("label", null);
        if (label == null) {
            // 只有一個可用元件時（例如鐵砧的改名欄）不用指定
            if (candidates.size() == 1) return candidates.get(0);
            throw new ToolException("Pass index or label (" + candidates.size() + " elements of that kind on this screen).");
        }
        String q = label.toLowerCase(Locale.ROOT);
        List<Element> hits = candidates.stream().filter(e -> e.label.toLowerCase(Locale.ROOT).contains(q)).toList();
        if (hits.isEmpty()) throw new ToolException("Nothing matches label " + Texts.quote(label) + ". Screen:\n" + describe(Minecraft.getInstance(), false));
        if (hits.size() > 1) {
            List<Element> exact = hits.stream().filter(e -> e.label.equalsIgnoreCase(label)).toList();
            if (exact.size() == 1) return exact.get(0);
            StringBuilder sb = new StringBuilder("Label " + Texts.quote(label) + " matches several elements; pass index:\n");
            for (Element e : hits) sb.append("  [").append(e.index).append("] ").append(e.line).append('\n');
            throw new ToolException(sb.toString());
        }
        return hits.get(0);
    }

    private static Screen requireScreen(Minecraft mc) throws ToolException {
        Screen s = mc.gui.screen();
        if (s == null) throw new ToolException("No screen open.");
        // 安全：MCP、隱私設定只能由使用者自己改（不讓 AI 關掉服務、改埠號或關掉隱私保護）
        if (s instanceof net.sparxilium.abmpt.advanceddummy.ui.SettingsScreen) {
            throw new ToolException("The ABMPT-AdvancedDummy settings screen can only be changed by the user. Close it with close-window.");
        }
        return s;
    }

    private ToolResult click(Args a) throws Exception {
        long wait = a.optLong("waitMs", 500, 0, 30_000);
        boolean tagged = tagged(a);
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            Element e = find(requireScreen(mc), a, AbstractButton.class);
            AbstractButton b = (AbstractButton) e.widget;
            if (!b.isActive()) throw new ToolException("Button [" + e.index + "] is inactive: " + e.line);
            long c = log.lastId();
            b.onPress(ENTER);
            return c;
        });
        return after(wait, cursor, tagged);
    }

    private ToolResult fill(Args a) throws Exception {
        long wait = a.optLong("waitMs", 300, 0, 30_000);
        boolean tagged = tagged(a);
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            Screen screen = requireScreen(mc);
            long c = log.lastId();
            if (a.has("text")) {
                String text = a.optString("text", "");
                Element e = find(screen, a, EditBox.class, MultiLineEditBox.class);
                if (e.widget instanceof EditBox box) {
                    if (!box.isActive()) throw new ToolException("Text field [" + e.index + "] is inactive.");
                    box.setValue(text);
                    if (!box.getValue().equals(text)) {
                        throw new ToolException("The field kept only " + box.getValue().length() + " of " + text.length()
                                + " characters (its length limit or allowed characters): " + Texts.quote(box.getValue()));
                    }
                } else {
                    MultiLineEditBox box = (MultiLineEditBox) e.widget;
                    box.setValue(text);
                }
            } else if (a.has("checked")) {
                boolean want = a.optBool("checked", true);
                Element e = find(screen, a, Checkbox.class);
                Checkbox box = (Checkbox) e.widget;
                if (!box.isActive()) throw new ToolException("Checkbox [" + e.index + "] is inactive.");
                if (box.selected() != want) box.onPress(ENTER);
            } else if (a.has("value")) {
                double v = a.optDouble("value", 0, 0, 1);
                Element e = find(screen, a, AbstractSliderButton.class);
                if (!((AbstractWidget) e.widget).isActive()) throw new ToolException("Slider [" + e.index + "] is inactive.");
                ((SliderAccessor) e.widget).advanceddummy$setValue(v);
            } else if (a.has("option")) {
                String want = a.optString("option", "").toLowerCase(Locale.ROOT);
                Element e = find(screen, a, CycleButton.class);
                CycleButton<?> b = (CycleButton<?>) e.widget;
                if (!b.isActive()) throw new ToolException("Cycle button [" + e.index + "] is inactive.");
                for (int i = 0; i < 64 && !Texts.plain(b.getMessage()).toLowerCase(Locale.ROOT).contains(want); i++) b.onPress(ENTER);
                if (!Texts.plain(b.getMessage()).toLowerCase(Locale.ROOT).contains(want)) {
                    throw new ToolException("No value of the cycle button contains " + Texts.quote(want) + ".");
                }
            } else {
                throw new ToolException("Pass text, checked, value or option.");
            }
            return c;
        });
        return after(wait, cursor, tagged);
    }

    private ToolResult after(long wait, long cursor, boolean tagged) throws Exception {
        sleep(wait);
        String screen = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            return mc.gui.screen() == null ? "Screen closed.\n" : describe(mc, tagged);
        });
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return ToolResult.text(screen + (q.entries().isEmpty() ? "" : "Messages:\n" + formatEntries(q.entries(), false, tagged)));
    }
}
