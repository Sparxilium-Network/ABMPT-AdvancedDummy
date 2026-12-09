// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import com.mojang.blaze3d.platform.IconSet;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.server.packs.PackMetadataResources;
import net.sparxilium.abmpt.advanceddummy.WindowBrand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 遊戲設定原版視窗圖示時換成我們的（設定可關）。 */
@Mixin(Window.class)
abstract class WindowBrandMixin {
    @Inject(method = "setIcon(Lnet/minecraft/server/packs/PackMetadataResources;Lcom/mojang/blaze3d/platform/IconSet;)V",
            at = @At("HEAD"), cancellable = true)
    private void advanceddummy$brandIcon(PackMetadataResources resources, IconSet icons, CallbackInfo ci) {
        if (WindowBrand.onSetIcon((WindowAccessor) (Object) this, resources, icons)) ci.cancel();
    }
}
