// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 背景模式：所有音效與音樂的音量為 0，可選一律或只在失焦時（不改 options 的音量設定）。 */
@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
    @Inject(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$mute(float volume, SoundSource source, CallbackInfoReturnable<Float> cir) {
        if (BackgroundMode.muted(net.minecraft.client.Minecraft.getInstance().isWindowActive())) cir.setReturnValue(0.0F);
    }
}
