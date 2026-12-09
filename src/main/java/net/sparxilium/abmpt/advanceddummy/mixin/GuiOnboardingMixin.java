// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 啟動時不顯示無障礙引導畫面（第一次啟動、或上次沒按「繼續」就關掉遊戲時都會出現），
 * 讓自動化一開始就在標題畫面。不改 options.txt，移除模組後遊戲照原本的行為。
 */
@Mixin(Gui.class)
abstract class GuiOnboardingMixin {
    @Redirect(method = "addInitialScreens", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Options;onboardAccessibility:Z", opcode = org.objectweb.asm.Opcodes.GETFIELD))
    private boolean advanceddummy$skipOnboarding(Options options) {
        return false;
    }
}
