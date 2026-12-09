// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import net.sparxilium.abmpt.advanceddummy.ui.SettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 在「選項」畫面的按鈕格最下面加一整排「ABMPT-AdvancedDummy…」按鈕，開啟遊戲內設定。 */
@Mixin(OptionsScreen.class)
abstract class OptionsScreenMixin {
    @Redirect(method = "init", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addToContents(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"))
    private LayoutElement advanceddummy$addSettingsButton(HeaderAndFooterLayout layout, LayoutElement contents) {
        if (contents instanceof GridLayout grid) {
            Screen self = (Screen) (Object) this;
            // 原版的按鈕是兩欄、10 個（第 0–4 排），加在第 10 排避免和將來新增的按鈕重疊
            grid.addChild(Button.builder(Component.translatable("abmpt-advanceddummy.settings.button"),
                    b -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new SettingsScreen(self))).width(310).build(), 10, 0, 1, 2);
        }
        return layout.addToContents(contents);
    }
}
