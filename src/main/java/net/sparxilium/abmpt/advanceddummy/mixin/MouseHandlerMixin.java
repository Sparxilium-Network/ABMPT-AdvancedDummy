// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.MouseHandler;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 背景模式：不自動鎖定（隱藏並捕捉）滑鼠，例如連上伺服器或關閉畫面時。使用者自己點擊遊戲畫面或按鍵
 * （例如 Esc 回到遊戲）造成的鎖定照常放行，才能轉視角。MCP 工具不需要滑鼠鎖定。
 */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$neverGrab(CallbackInfo ci) {
        if (BackgroundMode.grabBlocked()) ci.cancel();
    }
}
