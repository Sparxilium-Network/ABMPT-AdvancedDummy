// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

import java.util.List;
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
                detailsParam(formatParam(withBot(Schema.object()))).build(),
                a -> listInventory(tagged(new Args(a)), new Args(a).optBool("details", false))));
        p.register(new Tool("get-window",
                "Show the open container or plugin GUI: title, menu type, container slot count and items (container slots only, "
                        + "not the player inventory part).",
                detailsParam(formatParam(withBot(Schema.object()))).build(),
                a -> {
                    boolean tagged = tagged(new Args(a));
                    boolean details = new Args(a).optBool("details", false);
                    return ToolResult.text(onClient(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        requireInWorld(mc);
                        return describeWindow(mc, tagged, details);
                    }));
                }));
        p.register(new Tool("click-window",
                "Click a slot of the open window like a player, then return the window and the messages received. mode: click "
                        + "(default; left/right, shift = quick move; slot -999 drops the cursor stack outside the window), swap "
                        + "(press a number key over the slot: swaps with hotbar 0-8, or 40 = off-hand / F), double (double-click: "
                        + "collect matching items onto the cursor), drop (Q over the slot; button right = Ctrl+Q whole stack), drag "
                        + "(hold the cursor stack and drag across \"slots\": left spreads it evenly, right puts one in each), clone "
                        + "(middle click, creative only), option (press an on-screen choice: enchanting table option 0-2, stonecutter "
                        + "or loom option as listed by get-window), toggle (crafter: turn an empty grid slot 0-8 on or off).",
                formatParam(withBot(Schema.object()
                        .integer("slot", "Slot index as shown by get-window (not needed for drag).", false)
                        .enumeration("mode", "Default click.", false, "click", "swap", "double", "drop", "drag", "clone", "option", "toggle")
                        .enumeration("button", "Mouse button (default left).", false, "left", "right")
                        .bool("shift", "Shift-click (quick move), mode click only.", false)
                        .integer("hotbar", "mode swap: hotbar slot 0-8, or 40 for the off-hand.", false)
                        .integerArray("slots", "mode drag: the slots to drag across, in order.", false)
                        .integer("option", "mode option: the option number shown by get-window.", false)
                        .integer("waitMs", "Wait after clicking (default 500).", false))).build(),
                a -> clickWindow(new Args(a))));
        p.register(new Tool("open-inventory",
                "Open your own inventory like pressing E. get-window / click-window then work on it: slot 0 is the crafting result, "
                        + "1-4 the 2x2 crafting grid, 9-35 the main inventory, 36-44 the hotbar. Close it with close-window.",
                withBot(Schema.object()).build(),
                a -> ToolResult.text(onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    requireInWorld(mc);
                    if (openMenu(mc) != null) return "A window is already open:\n" + describeWindow(mc);
                    mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
                    return describeWindow(mc);
                }))));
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

    private ToolResult listInventory(boolean tagged, boolean details) throws Exception {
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
                sb.append("  slot ").append(i).append(": ").append(Items.describe(s, tagged, details)).append('\n');
            }
            if (!any) sb.append("  (empty)\n");
            return sb.toString();
        }));
    }

    private ToolResult clickWindow(Args a) throws Exception {
        String mode = a.optString("mode", "click");
        Integer slotArg = a.has("slot") ? a.integer("slot", -999, 10_000) : null;
        int button = "right".equals(a.optString("button", "left")) ? 1 : 0;
        boolean shift = a.optBool("shift", false);
        Integer hotbar = a.has("hotbar") ? a.integer("hotbar", 0, 40) : null;
        List<Integer> dragSlots = a.optIntList("slots", 0, 10_000);
        long wait = a.optLong("waitMs", 500, 0, 30_000);
        boolean tagged = tagged(a);
        Integer option = a.has("option") ? a.integer("option", 0, 1000) : null;
        if (mode.equals("option") && option == null) throw new ToolException("mode option needs option.");
        if (!mode.equals("drag") && !mode.equals("option") && slotArg == null) throw new ToolException("slot is required for mode " + mode + ".");
        if (slotArg != null && slotArg < 0 && !(slotArg == -999 && mode.equals("click"))) {
            throw new ToolException("slot must be 0 or more (-999 only with mode click, to drop the cursor stack).");
        }
        if (mode.equals("swap") && (hotbar == null || (hotbar > 8 && hotbar != 40))) {
            throw new ToolException("mode swap needs hotbar 0-8 or 40 (off-hand).");
        }
        if (mode.equals("drag") && (dragSlots == null || dragSlots.isEmpty())) throw new ToolException("mode drag needs slots.");
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            AbstractContainerMenu menu = openMenu(mc);
            if (menu == null) throw new ToolException("No window open.");
            List<Integer> check = mode.equals("drag") ? dragSlots : mode.equals("option") || slotArg == -999 ? List.of() : List.of(slotArg);
            for (int s : check) {
                if (s >= menu.slots.size()) throw new ToolException("slot must be below " + menu.slots.size() + " for this window");
            }
            long c = log.lastId();
            var gm = mc.gameMode;
            int id = menu.containerId;
            switch (mode) {
                case "click" -> gm.handleContainerInput(id, slotArg, button,
                        shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, mc.player);
                case "swap" -> gm.handleContainerInput(id, slotArg, hotbar, ContainerInput.SWAP, mc.player);
                case "double" -> {
                    // 和遊戲一樣：第一下拿起，第二下（雙擊）收集同種物品
                    gm.handleContainerInput(id, slotArg, 0, ContainerInput.PICKUP, mc.player);
                    gm.handleContainerInput(id, slotArg, 0, ContainerInput.PICKUP_ALL, mc.player);
                }
                case "drop" -> gm.handleContainerInput(id, slotArg, button, ContainerInput.THROW, mc.player);
                case "clone" -> {
                    if (!mc.player.hasInfiniteMaterials()) throw new ToolException("Middle-click clone only works in creative mode.");
                    gm.handleContainerInput(id, slotArg, 2, ContainerInput.CLONE, mc.player);
                }
                case "drag" -> {
                    if (menu.getCarried().isEmpty()) throw new ToolException("Nothing on the cursor to drag; pick up a stack first.");
                    int type = button == 0 ? AbstractContainerMenu.QUICKCRAFT_TYPE_CHARITABLE : AbstractContainerMenu.QUICKCRAFT_TYPE_GREEDY;
                    gm.handleContainerInput(id, -999, AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_START, type),
                            ContainerInput.QUICK_CRAFT, mc.player);
                    for (int s : dragSlots) {
                        gm.handleContainerInput(id, s, AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_CONTINUE, type),
                                ContainerInput.QUICK_CRAFT, mc.player);
                    }
                    gm.handleContainerInput(id, -999, AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_END, type),
                            ContainerInput.QUICK_CRAFT, mc.player);
                }
                case "option" -> {
                    boolean valid = switch (menu) {
                        case net.minecraft.world.inventory.EnchantmentMenu e -> option < 3 && e.costs[option] > 0;
                        case net.minecraft.world.inventory.StonecutterMenu sc -> option < sc.getNumberOfVisibleRecipes();
                        case net.minecraft.world.inventory.LoomMenu l -> option < l.getSelectablePatterns().size();
                        default -> throw new ToolException("This window has no options to choose (enchanting table, stonecutter, loom).");
                    };
                    if (!valid) throw new ToolException("No option " + option + " here; see get-window for the list.");
                    gm.handleInventoryButtonClick(id, option);
                }
                case "toggle" -> {
                    if (!(menu instanceof net.minecraft.world.inventory.CrafterMenu crafter)) throw new ToolException("mode toggle only works in a crafter.");
                    if (slotArg > 8) throw new ToolException("A crafter grid slot is 0-8.");
                    if (menu.slots.get(slotArg).hasItem()) throw new ToolException("Only an empty crafter slot can be toggled.");
                    gm.handleSlotStateChanged(slotArg, id, crafter.isSlotDisabled(slotArg));
                }
                default -> throw new ToolException("Unknown mode " + mode);
            }
            return c;
        });
        sleep(wait);
        String window = onClient(() -> describeWindow(Minecraft.getInstance(), tagged));
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return ToolResult.text(window + (q.entries().isEmpty() ? "" : "Messages:\n" + formatEntries(q.entries(), false, tagged)));
    }
}
