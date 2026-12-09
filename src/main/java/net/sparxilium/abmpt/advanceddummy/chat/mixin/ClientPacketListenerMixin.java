// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.chat.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.entity.player.ProfileKeyPair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 聊天與指令不簽章：不取聊天金鑰、不建立聊天 session，所以不會送出 session 公鑰，
 * 聊天與指令都走原版的未簽章路徑（和離線帳號一樣）。
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
    /** 不向 Mojang 取聊天金鑰。 */
    @Inject(method = "prepareKeyPair", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$noKeyPair(CallbackInfo ci) {
        ci.cancel();
    }

    /** 保險：就算有金鑰也不建立 session、不送 ServerboundChatSessionUpdatePacket。 */
    @Inject(method = "setKeyPair", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$noChatSession(ProfileKeyPair keyPair, CallbackInfo ci) {
        ci.cancel();
    }

    /** 進伺服器時不顯示「此伺服器無法驗證聊天訊息」的提示。 */
    @Redirect(method = "handleLogin", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;enforcesSecureChat()Z"))
    private boolean advanceddummy$noInsecureServerToast(ClientPacketListener self) {
        return true;
    }
}
