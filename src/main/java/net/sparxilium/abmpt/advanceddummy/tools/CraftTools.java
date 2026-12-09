// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * 合成：在背包的 2x2 格或已開啟的工作台上合成。先像玩家點配方書一樣請伺服器擺材料，
 * 伺服器沒擺（配方書被插件關掉等）就照配方自己一格一格擺。AI 也可以直接給 grid 手動擺。
 */
public final class CraftTools {
    private static final long RESULT_WAIT_MS = 1500;
    private final MessageLog log;

    public CraftTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("craft",
                "Craft an item like a player. Uses the open crafting table, or opens your inventory (2x2 grid) when no window is "
                        + "open. First clicks the recipe in the recipe book (the server places the ingredients); if the server does "
                        + "not place them, puts the ingredients into the grid one by one. Then shift-clicks the result into your "
                        + "inventory. Only recipes in your recipe book are known (they unlock when you pick up an ingredient); for "
                        + "others pass grid. 3x3 recipes need a crafting table: open one with interact-block first.",
                formatParam(withBot(Schema.object()
                        .string("item", "Item to craft, e.g. crafting_table or minecraft:oak_planks.", false)
                        .integer("count", "How many times to craft (default 1, at most 64). Each craft makes one result stack, e.g. 4 planks.", false)
                        .enumeration("method", "auto (default): recipe book, then manual. book: recipe book only. manual: place the "
                                + "ingredients yourself.", false, "auto", "book", "manual")
                        .stringArray("grid", "Place these items yourself instead of using a known recipe: 4 entries for the 2x2 "
                                + "inventory grid or 9 for a crafting table, row by row, \"\" for an empty cell. "
                                + "Example for a crafting table in the 2x2 grid: [\"oak_planks\",\"oak_planks\",\"oak_planks\",\"oak_planks\"].", false))).build(),
                a -> craft(new Args(a))));
    }

    private ToolResult craft(Args a) throws Exception {
        String item = a.has("item") ? normalize(a.string("item")) : null;
        List<String> grid = a.optStringList("grid");
        int count = (int) a.optLong("count", 1, 1, 64);
        String method = a.optString("method", "auto");
        boolean tagged = tagged(a);
        if (item == null && grid == null) throw new ToolException("Pass item, or grid to place the ingredients yourself.");
        if (grid != null && grid.size() != 4 && grid.size() != 9) throw new ToolException("grid needs 4 entries (2x2) or 9 entries (3x3).");

        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long c = log.lastId();
            AbstractContainerMenu open = openMenu(mc);
            if (open == null) {
                if (mc.gui.screen() != null) throw new ToolException("Close the current screen first: " + screenName(mc.gui.screen()));
                mc.gui.setScreen(new InventoryScreen(mc.player));
            } else if (!(open instanceof AbstractCraftingMenu)) {
                throw new ToolException("The open window is not a crafting grid. Close it, or open a crafting table with interact-block.");
            }
            return c;
        });

        StringBuilder report = new StringBuilder();
        int before = item == null ? 0 : onClient(() -> countInInventory(Minecraft.getInstance(), item));
        int done = 0;
        String stop = null;
        for (int i = 0; i < count; i++) {
            Attempt r = craftOnce(item, grid, method);
            if (r.error != null) {
                stop = r.error;
                break;
            }
            done++;
            if (i == 0 || !r.method.equals("book")) report.append("craft ").append(i + 1).append(": ").append(r.method).append('\n');
        }
        int crafted = done;
        String result = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            StringBuilder sb = new StringBuilder();
            sb.append("Crafted ").append(crafted).append(" of ").append(count).append(" time(s).");
            if (item != null) sb.append(" ").append(item).append(" in inventory: ").append(before).append(" -> ")
                    .append(countInInventory(mc, item)).append('.');
            sb.append('\n');
            return sb.toString();
        });
        String window = onClient(() -> describeWindow(Minecraft.getInstance(), tagged));
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return ToolResult.text(result + (stop == null ? "" : "Stopped: " + stop + "\n") + report + window
                + (q.entries().isEmpty() ? "" : "Messages:\n" + formatEntries(q.entries(), false, tagged)));
    }

    private record Attempt(String method, String error) {
        static Attempt ok(String method) {
            return new Attempt(method, null);
        }

        static Attempt fail(String error) {
            return new Attempt(null, error);
        }
    }

    /** 計畫：配方書的條目（可能為 null）與每一格要放的候選物品（空集合表示留空）。 */
    private record Plan(RecipeDisplayEntry entry, List<Set<String>> cells) {}

    private Attempt craftOnce(String item, List<String> grid, String method) throws Exception {
        Plan plan = onClient(() -> plan(Minecraft.getInstance(), item, grid));
        boolean useBook = grid == null && !method.equals("manual");
        if (useBook) {
            ItemStack expectBefore = onClient(() -> resultSlot(Minecraft.getInstance()).getItem().copy());
            onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                AbstractCraftingMenu menu = craftingMenu(mc);
                mc.gameMode.handlePlaceRecipe(menu.containerId, plan.entry().id(), false);
                return null;
            });
            if (waitForResult(item)) {
                return takeResult(item, expectBefore) ? Attempt.ok("book") : Attempt.fail("Could not move the result into your inventory (full?).");
            }
            if (method.equals("book")) {
                return Attempt.fail("The server did not place the ingredients from the recipe book (recipe book disabled or changed by a plugin?).");
            }
        }
        String placed = onClient(() -> placeManually(Minecraft.getInstance(), plan.cells()));
        if (placed != null) return Attempt.fail(placed);
        if (!waitForResult(item)) {
            String got = onClient(() -> {
                ItemStack r = resultSlot(Minecraft.getInstance()).getItem();
                return r.isEmpty() ? "nothing" : Items.brief(r);
            });
            return Attempt.fail("The ingredients are in the grid but the result is " + got
                    + (item == null ? "" : ", not " + item) + ". The server may use a different recipe. Check with get-window.");
        }
        return takeResult(item, ItemStack.EMPTY) ? Attempt.ok(useBook ? "manual (recipe book did not place)" : "manual")
                : Attempt.fail("Could not move the result into your inventory (full?).");
    }

    private Plan plan(Minecraft mc, String item, List<String> grid) throws ToolException {
        requireInWorld(mc);
        AbstractCraftingMenu menu = craftingMenu(mc);
        int gw = menu.getGridWidth(), gh = menu.getGridHeight();
        if (grid != null) {
            int size = grid.size() == 4 ? 2 : 3;
            if (size > gw) throw new ToolException("A 3x3 grid needs a crafting table; this window has a " + gw + "x" + gh + " grid.");
            List<Set<String>> cells = new ArrayList<>();
            for (int i = 0; i < gw * gh; i++) cells.add(Set.of());
            for (int r = 0; r < size; r++) {
                for (int c = 0; c < size; c++) {
                    String id = grid.get(r * size + c).trim();
                    if (!id.isEmpty() && !id.equals("air") && !id.equals("minecraft:air")) cells.set(r * gw + c, Set.of(normalize(id)));
                }
            }
            return new Plan(null, cells);
        }

        ContextMap ctx = SlotDisplayContext.fromLevel(mc.level);
        StackedItemContents stacked = new StackedItemContents();
        mc.player.getInventory().fillStackedContents(stacked);
        menu.fillCraftSlotsStackedContents(stacked);
        RecipeDisplayEntry best = null;
        boolean bestCraftable = false;
        boolean tooBig = false;
        for (RecipeCollection col : mc.player.getRecipeBook().getCollections()) {
            for (RecipeDisplayEntry e : col.getRecipes()) {
                if (!(e.display() instanceof ShapedCraftingRecipeDisplay) && !(e.display() instanceof ShapelessCraftingRecipeDisplay)) continue;
                List<ItemStack> results = e.resultItems(ctx);
                if (results.isEmpty() || !Items.id(results.getFirst()).equals(item)) continue;
                if (!fits(e.display(), gw, gh)) {
                    tooBig = true;
                    continue;
                }
                boolean craftable = e.canCraft(stacked);
                if (best == null || (craftable && !bestCraftable)) {
                    best = e;
                    bestCraftable = craftable;
                }
            }
        }
        if (best == null) {
            if (tooBig) throw new ToolException(item + " needs a 3x3 crafting table. Open one with interact-block, then craft again.");
            throw new ToolException("No recipe for " + item + " in your recipe book. Recipes unlock when you pick up an ingredient; "
                    + "or pass grid to place the ingredients yourself.");
        }
        List<Set<String>> cells = layout(best.display(), gw, gh, ctx);
        if (!bestCraftable) {
            throw new ToolException("Missing ingredients for " + item + ". The recipe needs: " + describeRecipe(best.display(), ctx) + ".");
        }
        return new Plan(best, cells);
    }

    private static boolean fits(RecipeDisplay d, int gw, int gh) {
        if (d instanceof ShapedCraftingRecipeDisplay s) return s.width() <= gw && s.height() <= gh;
        if (d instanceof ShapelessCraftingRecipeDisplay s) return s.ingredients().size() <= gw * gh;
        return false;
    }

    /** 配方擺在格子左上角時，每一格可以放的物品。 */
    private static List<Set<String>> layout(RecipeDisplay d, int gw, int gh, ContextMap ctx) {
        List<Set<String>> cells = new ArrayList<>();
        for (int i = 0; i < gw * gh; i++) cells.add(Set.of());
        if (d instanceof ShapedCraftingRecipeDisplay s) {
            for (int r = 0; r < s.height(); r++) {
                for (int c = 0; c < s.width(); c++) cells.set(r * gw + c, options(s.ingredients().get(r * s.width() + c), ctx));
            }
        } else if (d instanceof ShapelessCraftingRecipeDisplay s) {
            for (int i = 0; i < s.ingredients().size(); i++) cells.set(i, options(s.ingredients().get(i), ctx));
        }
        return cells;
    }

    private static Set<String> options(SlotDisplay display, ContextMap ctx) {
        Set<String> ids = new HashSet<>();
        for (ItemStack s : display.resolveForStacks(ctx)) if (!s.isEmpty()) ids.add(Items.id(s));
        return ids;
    }

    /** 配方的材料，標籤顯示成 {@code #minecraft:planks}，例如「row 1: #minecraft:planks, #minecraft:planks」。 */
    private static String describeRecipe(RecipeDisplay d, ContextMap ctx) {
        if (d instanceof ShapedCraftingRecipeDisplay s) {
            List<String> rows = new ArrayList<>();
            for (int r = 0; r < s.height(); r++) {
                List<String> row = new ArrayList<>();
                for (int c = 0; c < s.width(); c++) row.add(label(s.ingredients().get(r * s.width() + c), ctx));
                rows.add("row " + (r + 1) + ": " + String.join(", ", row));
            }
            return String.join("; ", rows);
        }
        if (d instanceof ShapelessCraftingRecipeDisplay s) {
            List<String> parts = new ArrayList<>();
            for (SlotDisplay i : s.ingredients()) parts.add(label(i, ctx));
            return "any arrangement of " + String.join(", ", parts);
        }
        return "?";
    }

    private static String label(SlotDisplay display, ContextMap ctx) {
        if (display instanceof SlotDisplay.TagSlotDisplay t) {
            var key = t.tag().unwrapKey();
            if (key.isPresent()) return "#" + key.get().location();
        }
        Set<String> ids = options(display, ctx);
        if (ids.isEmpty()) return "empty";
        return ids.size() <= 3 ? String.join(" or ", ids) : ids.iterator().next() + " (or " + (ids.size() - 1) + " others)";
    }

    /** 清空格子，再從背包一格一格放：拿起整疊、右鍵放一個、放回原位。回傳錯誤訊息或 null。 */
    private static String placeManually(Minecraft mc, List<Set<String>> cells) throws ToolException {
        AbstractCraftingMenu menu = craftingMenu(mc);
        var gm = mc.gameMode;
        int id = menu.containerId;
        if (!menu.getCarried().isEmpty()) return "Something is on the cursor; put it down first (click-window).";
        List<Slot> gridSlots = menu.getInputGridSlots();
        for (Slot s : gridSlots) {
            if (s.hasItem()) gm.handleContainerInput(id, s.index, 0, ContainerInput.QUICK_MOVE, mc.player);
        }
        for (Slot s : gridSlots) {
            if (s.hasItem()) return "Could not clear the crafting grid (inventory full?).";
        }
        for (int i = 0; i < cells.size() && i < gridSlots.size(); i++) {
            Set<String> want = cells.get(i);
            if (want.isEmpty()) continue;
            Slot source = null;
            for (Slot s : menu.slots) {
                if (s.container instanceof Inventory && s.hasItem() && want.contains(Items.id(s.getItem()))) {
                    source = s;
                    break;
                }
            }
            if (source == null) return "No " + String.join(" or ", want) + " in your inventory for grid cell " + (i + 1) + ".";
            gm.handleContainerInput(id, source.index, 0, ContainerInput.PICKUP, mc.player);
            gm.handleContainerInput(id, gridSlots.get(i).index, 1, ContainerInput.PICKUP, mc.player);
            gm.handleContainerInput(id, source.index, 0, ContainerInput.PICKUP, mc.player);
        }
        return null;
    }

    /** 等伺服器把成品放進成品格。 */
    private static boolean waitForResult(String item) throws Exception {
        long end = System.currentTimeMillis() + RESULT_WAIT_MS;
        while (System.currentTimeMillis() < end) {
            boolean ready = onClient(() -> {
                ItemStack r = resultSlot(Minecraft.getInstance()).getItem();
                return !r.isEmpty() && (item == null || Items.id(r).equals(item));
            });
            if (ready) return true;
            sleep(50);
        }
        return false;
    }

    /** Shift 點成品格，把一份成品移進背包。 */
    private static boolean takeResult(String item, ItemStack ignored) throws Exception {
        int before = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            int n = item == null ? 0 : countInInventory(mc, item);
            AbstractCraftingMenu menu = craftingMenu(mc);
            mc.gameMode.handleContainerInput(menu.containerId, menu.getResultSlot().index, 0, ContainerInput.QUICK_MOVE, mc.player);
            return n;
        });
        if (item == null) {
            sleep(300);
            return true;
        }
        long end = System.currentTimeMillis() + RESULT_WAIT_MS;
        while (System.currentTimeMillis() < end) {
            if (onClient(() -> countInInventory(Minecraft.getInstance(), item)) > before) return true;
            sleep(50);
        }
        return false;
    }

    private static AbstractCraftingMenu craftingMenu(Minecraft mc) throws ToolException {
        if (mc.player == null) throw new ToolException("Not connected to a server. Use connect first.");
        AbstractContainerMenu menu = openMenu(mc);
        if (menu instanceof AbstractCraftingMenu c) return c;
        throw new ToolException("The crafting window was closed.");
    }

    private static Slot resultSlot(Minecraft mc) throws ToolException {
        return craftingMenu(mc).getResultSlot();
    }

    private static int countInInventory(Minecraft mc, String item) {
        Inventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && Items.id(s).equals(item)) n += s.getCount();
        }
        return n;
    }

    private static String normalize(String id) {
        String s = id.trim().toLowerCase(Locale.ROOT);
        return s.contains(":") ? s : "minecraft:" + s;
    }
}
