// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy.mixin;

import com.mojang.realmsclient.client.RealmsClient;
import com.mojang.realmsclient.client.RealmsError;
import com.mojang.realmsclient.client.Request;
import com.mojang.realmsclient.exception.RealmsServiceException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/** 所有 Realms 請求都經過 execute：一律不送出（建立 RealmsClient 時就會查詢 feature flags）。 */
@Mixin(RealmsClient.class)
abstract class RealmsClientMixin {
    /** 建立 RealmsClient 時的 feature flags 查詢：直接回傳空集合，不留錯誤 log。 */
    @Inject(method = "fetchFeatureFlags", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$noFeatureFlags(CallbackInfoReturnable<Set<String>> cir) {
        cir.setReturnValue(Set.of());
    }

    @Inject(method = "execute", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$noRealms(Request<?> request, CallbackInfoReturnable<String> cir) throws RealmsServiceException {
        throw new RealmsServiceException(RealmsError.parse(503, "{\"errorCode\":503,\"errorMsg\":\"Realms is disabled by ABMPT-AdvancedDummy\"}"));
    }
}
