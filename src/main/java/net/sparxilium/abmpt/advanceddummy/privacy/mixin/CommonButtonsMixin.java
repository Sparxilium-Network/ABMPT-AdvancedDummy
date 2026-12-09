// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy.mixin;

import net.minecraft.client.gui.components.CommonButtons;
import net.minecraft.client.gui.components.FriendsButton;
import net.minecraft.client.gui.components.Button;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 好友按鈕（標題畫面等）一律灰掉：好友服務已停用。 */
@Mixin(CommonButtons.class)
abstract class CommonButtonsMixin {
    @Inject(method = "friends", at = @At("RETURN"))
    private static void advanceddummy$disableFriends(int width, Button.OnPress onPress, boolean narrate,
            CallbackInfoReturnable<FriendsButton> cir) {
        cir.getReturnValue().active = false;
    }
}
