// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.Minecraft;
import net.sparxilium.abmpt.advanceddummy.WindowBrand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 視窗標題後面加上 ABMPT Advanced Dummy 與 MCP 狀態（設定可關）。 */
@Mixin(Minecraft.class)
abstract class WindowTitleMixin {
    @Inject(method = "createTitle", at = @At("RETURN"), cancellable = true)
    private void advanceddummy$brandTitle(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(WindowBrand.decorate(cir.getReturnValue()));
    }
}
