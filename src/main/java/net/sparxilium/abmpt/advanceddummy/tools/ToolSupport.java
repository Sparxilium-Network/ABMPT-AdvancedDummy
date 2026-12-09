// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.sparxilium.abmpt.advanceddummy.game.ClientThread;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** 工具共用的參數與輸出格式。 */
final class ToolSupport {
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private ToolSupport() {}

    /** TestDummy 的工具都有 bot 參數；這裡一個客戶端只有一個玩家，接受但忽略，讓同一份劇本兩邊都能跑。 */
    static Schema withBot(Schema s) {
        return s.string("bot", "Ignored. Present for compatibility with ABMPT-TestDummy: this client controls exactly one player.", false);
    }

    static Schema typesParam(Schema s) {
        return s.stringArray("types", "Only these message types.", false, MessageLog.TYPES.toArray(String[]::new));
    }

    static MessageLog.Filter filter(Args a, Long sinceId, String patternKey) throws ToolException {
        List<String> types = a.optStringList("types");
        if (types != null) {
            for (String t : types) {
                if (!MessageLog.TYPES.contains(t)) throw new ToolException("Unknown message type: " + t);
            }
        }
        Pattern p = null;
        String m = a.optString(patternKey, null);
        if (m != null) {
            try {
                p = Pattern.compile(m, a.optBool("ignoreCase", false) ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
            } catch (PatternSyntaxException e) {
                throw new ToolException("Invalid regular expression in " + patternKey + ": " + e.getDescription());
            }
        }
        return new MessageLog.Filter(sinceId, types == null ? null : new HashSet<>(types), p);
    }

    static String formatEntries(List<MessageLog.Entry> entries, boolean includeJson) {
        return formatEntries(entries, includeJson, false);
    }

    static Schema formatParam(Schema s) {
        return s.enumeration("format", "plain (default): plain text. tagged: colors and decorations as MiniMessage-like tags, "
                + "e.g. <gold>[Shop]</gold> <green>Bought!</green>, to compare with plugin configs.", false, "plain", "tagged");
    }

    static boolean tagged(Args a) throws ToolException {
        return "tagged".equals(a.optString("format", "plain"));
    }

    static String formatEntries(List<MessageLog.Entry> entries, boolean includeJson, boolean tagged) {
        StringBuilder sb = new StringBuilder();
        for (MessageLog.Entry e : entries) {
            sb.append('#').append(e.id()).append(' ').append(TIME.format(e.time())).append(" [").append(e.type()).append("] ");
            if (e.sender() != null) sb.append('<').append(e.sender()).append("> ");
            if (tagged && e.component() instanceof Component c) {
                sb.append(Texts.tagged(c, Style.EMPTY)).append('\n');
                List<Texts.Button> bs = Texts.buttons(c);
                for (int i = 0; i < bs.size(); i++) sb.append("    ").append(Texts.describe(i + 1, bs.get(i), true)).append('\n');
            } else {
                sb.append(e.text()).append('\n');
                for (String b : e.buttons()) sb.append("    ").append(b).append('\n');
            }
            if (includeJson && e.json() != null) sb.append("    json: ").append(e.json()).append('\n');
        }
        return sb.toString();
    }

    static void requireInWorld(Minecraft mc) throws ToolException {
        if (mc.player == null || mc.level == null) {
            throw new ToolException("Not connected to a server. Use connect first.");
        }
    }

    /** 目前開啟的容器；玩家自己的背包只在背包畫面開著時算數。沒有時回傳 null。需在 client 執行緒呼叫。 */
    static AbstractContainerMenu openMenu(Minecraft mc) {
        if (mc.player == null) return null;
        AbstractContainerMenu menu = mc.player.containerMenu;
        if (menu != mc.player.inventoryMenu) return menu;
        return mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen ? menu : null;
    }

    static String describeWindow(Minecraft mc) {
        return describeWindow(mc, false);
    }

    static String describeWindow(Minecraft mc, boolean tagged) {
        return describeWindow(mc, tagged, false);
    }

    static Schema detailsParam(Schema s) {
        return s.bool("details", "Also list each item's non-default components as SNBT (enchantments, custom_model_data, "
                + "custom_data, attribute modifiers...). Default false.", false);
    }

    static String describeWindow(Minecraft mc, boolean tagged, boolean details) {
        AbstractContainerMenu menu = openMenu(mc);
        var screen = mc.gui.screen();
        if (menu == null) {
            return screen == null ? "No window open." : "No container open. Current screen: " + screenName(screen);
        }
        StringBuilder sb = new StringBuilder();
        String title = screen != null ? Texts.render(screen.getTitle(), tagged) : "";
        int containerSlots = 0;
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) containerSlots++;
        sb.append("Window \"").append(title).append("\" (")
          .append(menuType(menu)).append(", ").append(containerSlots).append(" container slots)\n");
        boolean any = false;
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            if (s.container instanceof Inventory) continue;
            if (s.getItem().isEmpty()) continue;
            any = true;
            sb.append("  slot ").append(i).append(": ").append(Items.describe(s.getItem(), tagged, details)).append('\n');
        }
        if (!any) sb.append("  (empty)\n");
        if (!menu.getCarried().isEmpty()) {
            sb.append("  cursor: ").append(Items.describe(menu.getCarried(), tagged, details)).append('\n');
        }
        if (menu == mc.player.inventoryMenu) {
            sb.append("  player inventory: slot 0 = crafting result, 1-4 = 2x2 crafting grid, 5-8 = armor, 9-35 = main inventory, "
                    + "36-44 = hotbar, 45 = off-hand\n");
        } else if (menu instanceof net.minecraft.world.inventory.AbstractCraftingMenu craft) {
            int grid = craft.getInputGridSlots().size();
            sb.append("  crafting: slot 0 = result, 1-").append(grid).append(" = grid; your inventory follows at ")
              .append(grid + 1).append("-").append(grid + 27).append(", hotbar ").append(grid + 28).append("-").append(grid + 36).append('\n');
        }
        // 鐵砧：插件常用來讓玩家輸入文字（輸入框的內容見 get-screen）
        if (menu instanceof net.minecraft.world.inventory.AnvilMenu anvil) {
            sb.append("  anvil cost: ").append(anvil.getCost()).append(" levels (type the text with fill-screen)\n");
        }
        return sb.toString();
    }

    private static String menuType(AbstractContainerMenu menu) {
        try {
            var key = net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(menu.getType());
            return key == null ? "unknown" : key.toString();
        } catch (UnsupportedOperationException e) {
            return "player";
        }
    }

    static String screenName(net.minecraft.client.gui.screens.Screen screen) {
        return screen.getClass().getSimpleName() + " \"" + Texts.plain(screen.getTitle()) + "\"";
    }

    static final com.google.gson.Gson PRETTY = new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    static ToolResult json(com.google.gson.JsonElement e) {
        return ToolResult.text(PRETTY.toJson(e));
    }

    /** cursor 之後收到的訊息，格式為 {@code messages:\n...}。 */
    static String messages(MessageLog log, long cursor, boolean tagged) {
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return "messages:\n" + (q.entries().isEmpty() ? "(none)\n" : formatEntries(q.entries(), false, tagged));
    }

    /** 操作前的容器與畫面，用來判斷操作後是否打開了新的視窗或畫面。 */
    record WindowSnapshot(AbstractContainerMenu menu, net.minecraft.client.gui.screens.Screen screen) {
        static WindowSnapshot take(Minecraft mc) {
            return new WindowSnapshot(mc.player == null ? null : openMenu(mc), mc.gui.screen());
        }

        /** 有新視窗時回傳 {@code \nwindow opened: ...}，有新的非容器畫面時回傳 {@code \nscreen opened: ...}，否則空字串。 */
        String changes(Minecraft mc, boolean tagged) {
            if (mc.player == null) return "";
            AbstractContainerMenu now = openMenu(mc);
            if (now != null && now != menu) return "\nwindow opened: " + describeWindow(mc, tagged).strip();
            var s = mc.gui.screen();
            if (now == null && s != null && s != screen) return "\nscreen opened: " + screenName(s);
            return "";
        }
    }

    static void sleep(long ms) throws InterruptedException {
        if (ms > 0) Thread.sleep(ms);
    }

    static <T> T onClient(ClientThread.Task<T> t) throws Exception {
        return ClientThread.call(t);
    }
}
