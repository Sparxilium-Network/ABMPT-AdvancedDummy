// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.components.ItemDisplayWidget;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** get-screen 用：讀畫面上的元件與內容。 */
@Mixin(ItemDisplayWidget.class)
public interface ItemDisplayWidgetAccessor {
    @Accessor("itemStack")
    ItemStack advanceddummy$itemStack();
}
