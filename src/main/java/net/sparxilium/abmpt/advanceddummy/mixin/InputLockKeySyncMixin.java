// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.KeyMapping;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 防誤觸：關閉畫面或視窗重新取得焦點時，遊戲會用 setAll() 直接讀取實體鍵盤狀態，繞過按鍵事件。
 * 鎖定中跳過這次同步，免得使用者按住的鍵（例如 W）又生效。MCP 工具用 setDown，不受影響。
 */
@Mixin(KeyMapping.class)
abstract class InputLockKeySyncMixin {
    @Inject(method = "setAll", at = @At("HEAD"), cancellable = true)
    private static void advanceddummy$lockSync(CallbackInfo ci) {
        if (Activity.locked()) ci.cancel();
    }
}
