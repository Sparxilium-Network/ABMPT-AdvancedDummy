// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy.mixin;

import net.minecraft.client.gui.screens.social.RemoteFriendListUpdateHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 不啟動好友列表的背景輪詢。 */
@Mixin(RemoteFriendListUpdateHandler.class)
abstract class RemoteFriendListUpdateHandlerMixin {
    @Inject(method = "start", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$noPolling(CallbackInfo ci) {
        ci.cancel();
    }
}
