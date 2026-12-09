// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import net.sparxilium.abmpt.advanceddummy.game.ToastCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 右上角提示一律記進訊息紀錄；背景模式下不顯示。 */
@Mixin(ToastManager.class)
abstract class ToastManagerMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$captureToast(Toast toast, CallbackInfo ci) {
        ToastCapture.record(toast);
        if (BackgroundMode.toastsHidden()) ci.cancel();
    }
}
