// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.sparxilium.abmpt.advanceddummy.game.ChatCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 伺服器送來的 title／subtitle／action bar 寫進訊息紀錄。這些封包不經過聊天事件
 * （{@code /title actionbar} 直接呼叫 setOverlayMessage），所以在封包處理後擷取。
 */
@Mixin(ClientPacketListener.class)
abstract class TitleCaptureMixin {
    @Inject(method = "setTitleText", at = @At("TAIL"))
    private void advanceddummy$title(ClientboundSetTitleTextPacket packet, CallbackInfo ci) {
        ChatCapture chat = ChatCapture.instance;
        if (chat != null) chat.title(packet.text());
    }

    @Inject(method = "setSubtitleText", at = @At("TAIL"))
    private void advanceddummy$subtitle(ClientboundSetSubtitleTextPacket packet, CallbackInfo ci) {
        ChatCapture chat = ChatCapture.instance;
        if (chat != null) chat.subtitle(packet.text());
    }

    @Inject(method = "setActionBarText", at = @At("TAIL"))
    private void advanceddummy$actionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
        ChatCapture chat = ChatCapture.instance;
        if (chat != null) chat.system(packet.text(), true);
    }
}
