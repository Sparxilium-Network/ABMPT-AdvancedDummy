// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.Texts;

import java.util.List;

/**
 * get-window 的額外文字資訊，讓 AI 不用截圖：玩家背包在視窗裡的格號、熔爐與釀造台的進度、
 * 附魔台的三個選項、切石機與織布機可選的項目（用 click-window mode option 選）、合成器停用的格子。
 */
final class WindowDetails {
    private WindowDetails() {}

    static void append(StringBuilder sb, Minecraft mc, AbstractContainerMenu menu, boolean tagged) {
        inventoryRanges(sb, mc, menu);
        if (menu instanceof AbstractFurnaceMenu f) {
            sb.append("  furnace: ").append(f.isLit() ? "burning" : "not burning")
              .append(", smelting progress ").append(percent(f.getBurnProgress()))
              .append(", fuel left in the current item ").append(f.isLit() ? percent(f.getLitProgress()) : "0%")
              .append(" (slot 0 = input, 1 = fuel, 2 = result)\n");
        } else if (menu instanceof BrewingStandMenu b) {
            int total = b.getTotalBrewingTicks();
            int left = b.getBrewingTicks();
            sb.append("  brewing stand: ")
              .append(left > 0 && total > 0 ? "brewing, " + percent(1f - (float) left / total) + " done (" + (left / 20) + " s left)" : "idle")
              .append(", blaze fuel ").append(b.getFuel()).append('/').append(b.getTotalFuel())
              .append(" (slots 0-2 = bottles, 3 = ingredient, 4 = blaze powder)\n");
        } else if (menu instanceof AnvilMenu anvil) {
            int cost = anvil.getCost();
            sb.append("  anvil: ").append(cost > 0 ? "cost " + cost + " levels" : "no result yet")
              .append(" (slot 0 + 1 = inputs, 2 = result; rename with fill-screen)\n");
        } else if (menu instanceof EnchantmentMenu e) {
            enchanting(sb, mc, e, tagged);
        } else if (menu instanceof StonecutterMenu s) {
            stonecutter(sb, mc, s, tagged);
        } else if (menu instanceof LoomMenu l) {
            loom(sb, l);
        } else if (menu instanceof CrafterMenu c) {
            StringBuilder off = new StringBuilder();
            for (int i = 0; i < 9; i++) if (c.isSlotDisabled(i)) off.append(off.isEmpty() ? "" : ", ").append(i);
            int result = -1;
            for (Slot s : c.slots) if (!(s.container instanceof Inventory) && s.index > 8) result = s.index;
            sb.append("  crafter: ").append(c.isPowered() ? "powered" : "not powered").append(", disabled slots: ")
              .append(off.isEmpty() ? "none" : off).append(" (slots 0-8 = grid; toggle an empty one with click-window mode toggle")
              .append(result >= 0 ? "; slot " + result + " = result preview" : "").append(")\n");
        }
    }

    /** 玩家背包在這個視窗裡的格號（各種容器的位置不同）。 */
    private static void inventoryRanges(StringBuilder sb, Minecraft mc, AbstractContainerMenu menu) {
        if (menu == mc.player.inventoryMenu) {
            sb.append("  player inventory: slot 0 = crafting result, 1-4 = 2x2 crafting grid, 5-8 = armor, 9-35 = main inventory, "
                    + "36-44 = hotbar, 45 = off-hand\n");
            return;
        }
        int mainFirst = -1, mainLast = -1, hotFirst = -1, hotLast = -1;
        for (Slot s : menu.slots) {
            if (!(s.container instanceof Inventory)) continue;
            int inv = s.getContainerSlot();
            if (inv >= 9 && inv <= 35) {
                if (mainFirst < 0) mainFirst = s.index;
                mainLast = s.index;
            } else if (inv >= 0 && inv <= 8) {
                if (hotFirst < 0) hotFirst = s.index;
                hotLast = s.index;
            }
        }
        if (mainFirst < 0 && hotFirst < 0) return;
        sb.append("  your inventory in this window:");
        if (mainFirst >= 0) sb.append(" main ").append(mainFirst).append('-').append(mainLast);
        if (hotFirst >= 0) sb.append(mainFirst >= 0 ? "," : "").append(" hotbar ").append(hotFirst).append('-').append(hotLast)
                .append(" (hotbar slot N = window slot ").append(hotFirst).append(" + N)");
        sb.append('\n');
    }

    private static void enchanting(StringBuilder sb, Minecraft mc, EnchantmentMenu e, boolean tagged) {
        sb.append("  enchanting (slot 0 = item, 1 = lapis; choose with click-window mode option, option 0-2):\n");
        var registry = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        int lapis = e.getGoldCount();
        boolean any = false;
        for (int i = 0; i < 3; i++) {
            int cost = e.costs[i];
            if (cost <= 0) continue;
            any = true;
            String clue = "?";
            if (e.enchantClue[i] >= 0) {
                var holder = registry.get(e.enchantClue[i]);
                if (holder.isPresent()) clue = Texts.render(Enchantment.getFullname((Holder<Enchantment>) holder.get(), e.levelClue[i]), tagged);
            }
            boolean affordable = mc.player.hasInfiniteMaterials() || (mc.player.experienceLevel >= cost && lapis >= i + 1);
            sb.append("    option ").append(i).append(": ").append(clue).append(" (the clue; the result may add more), needs level ")
              .append(cost).append(", costs ").append(i + 1).append(" lapis and ").append(i + 1).append(" level(s)")
              .append(affordable ? "" : " [cannot afford]").append('\n');
        }
        if (!any) sb.append("    (no options: put an enchantable item in slot 0; bookshelves raise the levels)\n");
    }

    private static void stonecutter(StringBuilder sb, Minecraft mc, StonecutterMenu s, boolean tagged) {
        var recipes = s.getVisibleRecipes().entries();
        if (recipes.isEmpty()) {
            sb.append("  stonecutter: put a block in slot 0 to see the options (slot 1 = result)\n");
            return;
        }
        var ctx = SlotDisplayContext.fromLevel(mc.level);
        sb.append("  stonecutter options (choose with click-window mode option, then take slot 1):\n");
        for (int i = 0; i < recipes.size(); i++) {
            ItemStack out = recipes.get(i).recipe().optionDisplay().resolveForFirstStack(ctx);
            sb.append("    option ").append(i).append(": ").append(Items.brief(out))
              .append(i == s.getSelectedRecipeIndex() ? " [selected]" : "").append('\n');
        }
    }

    private static void loom(StringBuilder sb, LoomMenu l) {
        List<Holder<BannerPattern>> patterns = l.getSelectablePatterns();
        if (patterns.isEmpty()) {
            sb.append("  loom: put a banner in slot 0 and a dye in slot 1 to see the patterns (2 = pattern item, 3 = result)\n");
            return;
        }
        sb.append("  loom patterns (choose with click-window mode option, then take slot 3):\n");
        for (int i = 0; i < patterns.size(); i++) {
            Holder<BannerPattern> p = patterns.get(i);
            String name = Texts.plain(Component.translatable(p.value().translationKey() + ".white")).replaceFirst("^White ", "");
            sb.append("    option ").append(i).append(": ").append(p.value().assetId().getPath()).append(" \"").append(name).append('"')
              .append(i == l.getSelectedBannerPatternIndex() ? " [selected]" : "").append('\n');
        }
    }

    private static String percent(float f) {
        return Math.round(Math.max(0f, Math.min(1f, f)) * 100) + "%";
    }
}
