// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** 物品的文字描述：物品 id、數量、顯示名稱（自訂名稱時標示）、lore。 */
public final class Items {
    private Items() {}

    public static String describe(ItemStack stack) {
        return describe(stack, false);
    }

    /** {@code tagged} 時名稱與 lore 以標記文字呈現，套用客戶端的預設樣式（自訂名稱斜體、lore 暗紫色斜體）。 */
    public static String describe(ItemStack stack, boolean tagged) {
        StringBuilder sb = new StringBuilder(id(stack));
        if (stack.getCount() != 1) sb.append(" x").append(stack.getCount());
        Component custom = stack.getCustomName();
        sb.append(" \"").append(name(stack, tagged)).append('"');
        if (custom != null) sb.append(" (custom name)");
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null && !lore.lines().isEmpty()) {
            sb.append("\n      lore:");
            for (Component line : tagged ? lore.styledLines() : lore.lines()) {
                sb.append("\n        ").append(tagged ? Texts.tagged(line, Style.EMPTY) : Texts.plain(line));
            }
        }
        return sb.toString();
    }

    /** 一行的簡短描述：{@code minecraft:diamond x3 "名稱"}。 */
    public static String brief(ItemStack stack) {
        if (stack.isEmpty()) return "nothing";
        return id(stack) + (stack.getCount() != 1 ? " x" + stack.getCount() : "") + " \"" + name(stack, false) + "\"";
    }

    public static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public static String name(ItemStack stack, boolean tagged) {
        return tagged ? Texts.tagged(stack.getStyledHoverName(), Style.EMPTY) : Texts.plain(stack.getHoverName());
    }
}
