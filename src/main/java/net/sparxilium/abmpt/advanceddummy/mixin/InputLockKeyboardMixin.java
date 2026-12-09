// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 防誤觸：MCP 最近有動作時擋掉使用者的鍵盤輸入，按 Alt 解除。
 * 放開按鍵仍然放行，避免鎖定前按住的鍵一直卡住。MCP 工具不經過這裡（直接操作按鍵對應與畫面元件）。
 */
@Mixin(KeyboardHandler.class)
abstract class InputLockKeyboardMixin {
    private static final int GLFW_RELEASE = 0;
    private static final int GLFW_KEY_LEFT_ALT = 342;
    private static final int GLFW_KEY_RIGHT_ALT = 346;

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockKeys(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (!Activity.locked() || action == GLFW_RELEASE) return;
        if (event.key() == GLFW_KEY_LEFT_ALT || event.key() == GLFW_KEY_RIGHT_ALT) Activity.release();
        ci.cancel();
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockChars(long window, CharacterEvent event, CallbackInfo ci) {
        if (Activity.locked()) ci.cancel();
    }
}
