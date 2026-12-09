// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.MouseHandler;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 背景模式：從不鎖定（隱藏並捕捉）使用者的滑鼠。玩家的操作一律由 MCP 工具直接送出，不需要滑鼠。 */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$neverGrab(CallbackInfo ci) {
        if (BackgroundMode.enabled()) ci.cancel();
    }
}
