// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.Minecraft;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 背景模式：視窗失焦或最小化時不自動打開暫停畫面（不改 options 的 pauseOnLostFocus）。 */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    /** dig-block 挖掘中時由它處理左鍵（遊戲在沒按住左鍵時會中止挖掘）。 */
    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$dig(boolean leftClick, CallbackInfo ci) {
        if (net.sparxilium.abmpt.advanceddummy.game.Digging.tick((net.minecraft.client.Minecraft) (Object) this)) ci.cancel();
    }

    @Inject(method = "pauseIfInactive", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$noPauseWhenInactive(CallbackInfo ci) {
        if (BackgroundMode.pauseBlocked()) ci.cancel();
    }
}
