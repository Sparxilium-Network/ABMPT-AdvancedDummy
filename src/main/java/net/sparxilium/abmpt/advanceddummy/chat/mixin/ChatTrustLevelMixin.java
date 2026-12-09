// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.chat.mixin;

import net.minecraft.client.multiplayer.chat.ChatTrustLevel;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 聊天訊息旁不顯示「不安全」「已修改」的簽章標記。 */
@Mixin(ChatTrustLevel.class)
abstract class ChatTrustLevelMixin {
    @Inject(method = "createTag", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$noTag(PlayerChatMessage message, CallbackInfoReturnable<GuiMessageTag> cir) {
        cir.setReturnValue(null);
    }
}
