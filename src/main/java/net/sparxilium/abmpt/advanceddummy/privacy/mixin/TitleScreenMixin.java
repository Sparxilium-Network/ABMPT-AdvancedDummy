// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy.mixin;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 標題畫面的 Realms 按鈕（menu.online）灰掉；原本它和多人遊戲按鈕共用啟用狀態。 */
@Mixin(TitleScreen.class)
abstract class TitleScreenMixin {
    @Inject(method = "init", at = @At("RETURN"))
    private void advanceddummy$disableRealms(CallbackInfo ci) {
        for (GuiEventListener child : ((TitleScreen) (Object) this).children()) {
            if (child instanceof Button b && b.getMessage().getContents() instanceof TranslatableContents t
                    && t.getKey().equals("menu.online")) {
                b.active = false;
            }
        }
    }
}
