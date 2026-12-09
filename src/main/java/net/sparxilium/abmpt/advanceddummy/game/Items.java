// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** 物品的文字描述：物品 id、數量、顯示名稱（自訂名稱時標示）、lore。 */
public final class Items {
    private Items() {}

    public static String describe(ItemStack stack) {
        StringBuilder sb = new StringBuilder(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        if (stack.getCount() != 1) sb.append(" x").append(stack.getCount());
        Component custom = stack.getCustomName();
        sb.append(" \"").append(Texts.plain(stack.getHoverName())).append('"');
        if (custom != null) sb.append(" (custom name)");
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null && !lore.lines().isEmpty()) {
            sb.append("\n      lore:");
            for (Component line : lore.lines()) sb.append("\n        ").append(Texts.plain(line));
        }
        return sb.toString();
    }
}
