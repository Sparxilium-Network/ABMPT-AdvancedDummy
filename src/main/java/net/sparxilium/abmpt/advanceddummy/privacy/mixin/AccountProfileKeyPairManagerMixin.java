// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.AccountProfileKeyPairManager;
import net.minecraft.world.entity.player.ProfileKeyPair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * 遊戲啟動與打開多人遊戲畫面時不向 Mojang 取聊天簽章金鑰。進入伺服器後的取用由 {@code chat} 子模組
 * （{@code ClientPacketListenerMixin}）取消，所以金鑰實際上不會取。
 */
@Mixin(AccountProfileKeyPairManager.class)
abstract class AccountProfileKeyPairManagerMixin {
    @Inject(method = "prepareKeyPair", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$notYet(CallbackInfoReturnable<CompletableFuture<Optional<ProfileKeyPair>>> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) cir.setReturnValue(CompletableFuture.completedFuture(Optional.empty()));
    }
}
