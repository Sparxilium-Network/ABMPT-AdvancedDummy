// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.world.item.ItemStack;
import net.sparxilium.abmpt.advanceddummy.game.ToastCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 記下配方提示中每個解鎖的物品（提示本身只寫「New recipes unlocked」）。 */
@Mixin(RecipeToast.class)
abstract class RecipeToastMixin {
    @Inject(method = "addItem", at = @At("HEAD"))
    private void advanceddummy$recordRecipe(ItemStack categoryItem, ItemStack unlockedItem, CallbackInfo ci) {
        ToastCapture.recipe(unlockedItem);
    }
}
