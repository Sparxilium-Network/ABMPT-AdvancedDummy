// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import net.sparxilium.abmpt.advanceddummy.activity.McpModeKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 防誤觸：MCP 模式中（或自動鎖定中）擋掉使用者的鍵盤輸入。切換鍵（預設右 Alt）進入／退出 MCP 模式、解除自動鎖定。
 * 放開按鍵仍然放行，避免鎖定前按住的鍵一直卡住。MCP 工具不經過這裡（直接操作按鍵對應與畫面元件）。
 */
@Mixin(KeyboardHandler.class)
abstract class InputLockKeyboardMixin {
    private static final int GLFW_RELEASE = 0; // InputConstants.RELEASE
    private static final int GLFW_PRESS = 1;

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockKeys(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (McpModeKey.matches(event) && action != GLFW_RELEASE) {
            // 按住不放的重複事件不再切換
            if (action == GLFW_PRESS && Activity.toggleKey()) ci.cancel();
            else if (Activity.locked()) ci.cancel();
            return;
        }
        if (!Activity.locked() || action == GLFW_RELEASE) {
            if (action != GLFW_RELEASE) BackgroundMode.userInput();
            return;
        }
        ci.cancel();
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockChars(long window, CharacterEvent event, CallbackInfo ci) {
        if (Activity.locked()) ci.cancel();
    }
}
