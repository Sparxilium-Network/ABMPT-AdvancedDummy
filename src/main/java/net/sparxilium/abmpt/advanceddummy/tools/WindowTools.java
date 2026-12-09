// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 背包與容器 GUI，名稱與參數沿用 ABMPT-TestDummy。 */
public final class WindowTools {
    private final MessageLog log;

    public WindowTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("list-inventory",
                "List the player's inventory: slot, item id, count, display name, lore. Slots 0-8 hotbar, 9-35 main, 36-39 armor, 40 off-hand.",
                formatParam(withBot(Schema.object())).build(),
                a -> listInventory(tagged(new Args(a)))));
        p.register(new Tool("get-window",
                "Show the open container or plugin GUI: title, menu type, container slot count and items (container slots only, "
                        + "not the player inventory part).",
                formatParam(withBot(Schema.object())).build(),
                a -> {
                    boolean tagged = tagged(new Args(a));
                    return ToolResult.text(onClient(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        requireInWorld(mc);
                        return describeWindow(mc, tagged);
                    }));
                }));
        p.register(new Tool("click-window",
                "Click a slot of the open window like a player, then return the window and the messages received.",
                formatParam(withBot(Schema.object()
                        .integer("slot", "Slot index as shown by get-window.", true)
                        .enumeration("button", "Mouse button (default left).", false, "left", "right")
                        .bool("shift", "Shift-click (quick move).", false)
                        .integer("waitMs", "Wait after clicking (default 500).", false))).build(),
                a -> clickWindow(new Args(a))));
        p.register(new Tool("close-window",
                "Close the open window or screen.",
                withBot(Schema.object()).build(),
                a -> ToolResult.text(onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    requireInWorld(mc);
                    if (openMenu(mc) != null) {
                        mc.player.closeContainer();
                        return "Closed.";
                    }
                    if (mc.gui.screen() != null) {
                        String name = screenName(mc.gui.screen());
                        mc.gui.setScreen(null);
                        return "Closed screen " + name + ".";
                    }
                    return "No window open.";
                }))));
    }

    private ToolResult listInventory(boolean tagged) throws Exception {
        return ToolResult.text(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            Inventory inv = mc.player.getInventory();
            StringBuilder sb = new StringBuilder("Selected hotbar slot: ").append(inv.getSelectedSlot()).append('\n');
            boolean any = false;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (s.isEmpty()) continue;
                any = true;
                sb.append("  slot ").append(i).append(": ").append(Items.describe(s, tagged)).append('\n');
            }
            if (!any) sb.append("  (empty)\n");
            return sb.toString();
        }));
    }

    private ToolResult clickWindow(Args a) throws Exception {
        int slot = a.integer("slot", 0, 10_000);
        int button = "right".equals(a.optString("button", "left")) ? 1 : 0;
        boolean shift = a.optBool("shift", false);
        long wait = a.optLong("waitMs", 500, 0, 30_000);
        boolean tagged = tagged(a);
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            AbstractContainerMenu menu = openMenu(mc);
            if (menu == null) throw new ToolException("No window open.");
            if (slot >= menu.slots.size()) {
                throw new ToolException("slot must be below " + menu.slots.size() + " for this window");
            }
            long c = log.lastId();
            mc.gameMode.handleContainerInput(menu.containerId, slot, button,
                    shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, mc.player);
            return c;
        });
        sleep(wait);
        String window = onClient(() -> describeWindow(Minecraft.getInstance(), tagged));
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return ToolResult.text(window + (q.entries().isEmpty() ? "" : "Messages:\n" + formatEntries(q.entries(), false, tagged)));
    }
}
