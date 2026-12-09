// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 按「多人遊戲」時不顯示「第三方線上遊戲」警告（SafetyScreen），直接到伺服器列表，降低自動化成本。
 * 標題畫面的按鈕是唯一讀這個設定的地方。不改 options.txt，移除模組後遊戲照原本的行為。
 */
@Mixin(TitleScreen.class)
abstract class MultiplayerWarningMixin {
    @Redirect(method = "lambda$createNormalMenuOptions$3", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Options;skipMultiplayerWarning:Z", opcode = org.objectweb.asm.Opcodes.GETFIELD))
    private boolean advanceddummy$skipWarning(Options options) {
        return true;
    }
}
