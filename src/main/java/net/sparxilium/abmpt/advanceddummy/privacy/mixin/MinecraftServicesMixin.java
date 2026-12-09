// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy.mixin;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.services.FriendsService;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import net.minecraft.client.Minecraft;
import net.sparxilium.abmpt.advanceddummy.privacy.LocalUserApiService;
import net.sparxilium.abmpt.advanceddummy.privacy.NoFriendsService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 遊戲啟動時建立的 Mojang 服務：帳號服務換成本機版本，好友服務停用。 */
@Mixin(Minecraft.class)
abstract class MinecraftServicesMixin {
    @Inject(method = "createUserApiService", at = @At("RETURN"), cancellable = true)
    private static void advanceddummy$localUserApi(CallbackInfoReturnable<UserApiService> cir) {
        LocalUserApiService local = new LocalUserApiService(cir.getReturnValue());
        LocalUserApiService.current = local;
        cir.setReturnValue(local);
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/authlib/services/MinecraftServicesDiscoveryService;createFriendsService(Ljava/lang/String;)Lcom/mojang/authlib/services/FriendsService;"))
    private FriendsService advanceddummy$noFriends(MinecraftServicesDiscoveryService discovery, String accessToken) {
        return new NoFriendsService();
    }
}
