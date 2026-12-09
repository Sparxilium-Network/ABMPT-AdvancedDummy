// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy.mixin;

import com.mojang.realmsclient.RealmsAvailability;
import com.mojang.realmsclient.client.RealmsError;
import com.mojang.realmsclient.exception.RealmsServiceException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/** 不向 Realms 查詢是否可用（標題畫面的通知會先查一次）。按下 Realms 按鈕時顯示「已停用」的錯誤畫面。 */
@Mixin(RealmsAvailability.class)
abstract class RealmsAvailabilityMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private static void advanceddummy$unavailable(CallbackInfoReturnable<CompletableFuture<RealmsAvailability.Result>> cir) {
        RealmsServiceException disabled = new RealmsServiceException(
                RealmsError.parse(503, "{\"errorCode\":503,\"errorMsg\":\"Realms is disabled by ABMPT-AdvancedDummy\"}"));
        cir.setReturnValue(CompletableFuture.completedFuture(
                new RealmsAvailability.Result(RealmsAvailability.Type.UNEXPECTED_ERROR, disabled)));
    }
}
