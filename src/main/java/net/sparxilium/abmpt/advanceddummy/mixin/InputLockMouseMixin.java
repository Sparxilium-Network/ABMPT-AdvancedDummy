// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** 防誤觸：MCP 模式中（或自動鎖定中）擋掉使用者的滑鼠點擊、滾輪、移動與拖放檔案（放開按鈕仍然放行）。 */
@Mixin(MouseHandler.class)
abstract class InputLockMouseMixin {
    private static final int GLFW_RELEASE = 0;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action == GLFW_RELEASE) return;
        if (Activity.locked()) ci.cancel();
        else BackgroundMode.userInput();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockScroll(long window, double x, double y, CallbackInfo ci) {
        if (Activity.locked()) ci.cancel();
    }

    @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockMove(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
        if (Activity.locked()) ci.cancel();
    }

    @Inject(method = "onDrop", at = @At("HEAD"), cancellable = true)
    private void advanceddummy$lockDrop(long window, List<String> paths, CallbackInfo ci) {
        if (Activity.locked()) ci.cancel();
    }
}
