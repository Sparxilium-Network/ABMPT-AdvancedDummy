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
 * 聊天簽章金鑰延後到真的需要時才向 Mojang 取：遊戲啟動（No Chat Reports 會在這時檢查）與打開多人遊戲畫面時都不取；
 * 進入伺服器後，只有 No Chat Reports 允許簽章時遊戲才會用到這個管理器，那時才取。
 */
@Mixin(AccountProfileKeyPairManager.class)
abstract class AccountProfileKeyPairManagerMixin {
    @Inject(method = "prepareKeyPair", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$notYet(CallbackInfoReturnable<CompletableFuture<Optional<ProfileKeyPair>>> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) cir.setReturnValue(CompletableFuture.completedFuture(Optional.empty()));
    }
}
