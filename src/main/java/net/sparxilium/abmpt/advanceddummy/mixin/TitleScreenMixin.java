// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.FriendsButton;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.sparxilium.abmpt.advanceddummy.ui.SettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 在標題畫面的圖示按鈕列（模組、好友、語言、協助工具）最後加一個只有圖示的 ABMPT 設定按鈕，
 * 再把整列照原版的間距（20 寬、間隔 4）重新置中；其他模組加在同一列的 20x20 按鈕也一起排。
 */
@Mixin(TitleScreen.class)
abstract class TitleScreenMixin extends Screen {
    private static final Identifier ADVANCEDDUMMY$SPRITE = Identifier.fromNamespaceAndPath("abmpt-advanceddummy", "icon/settings");
    private static final int ADVANCEDDUMMY$SIZE = 20;
    private static final int ADVANCEDDUMMY$GAP = 4;

    @Shadow
    private FriendsButton friends;

    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void advanceddummy$addSettingsIcon(CallbackInfo ci) {
        if (friends == null) return;
        int rowY = friends.getY();
        Screen self = this;
        Component name = Component.translatable("abmpt-advanceddummy.settings.title");
        SpriteIconButton button = SpriteIconButton.builder(name,
                        b -> Minecraft.getInstance().gui.setScreen(new SettingsScreen(self)), true)
                .width(ADVANCEDDUMMY$SIZE)
                .sprite(ADVANCEDDUMMY$SPRITE, 16, 16)
                .build();
        button.setTooltip(Tooltip.create(name));
        button.setY(rowY);
        addRenderableWidget(button);

        // 同一列的圖示按鈕（原本的排序加上我們的），照原版公式重新置中
        List<AbstractWidget> row = new ArrayList<>();
        for (var child : children()) {
            if (child instanceof AbstractWidget w && w != button && w.getY() == rowY
                    && w.getWidth() == ADVANCEDDUMMY$SIZE && w.getHeight() == ADVANCEDDUMMY$SIZE) {
                row.add(w);
            }
        }
        row.sort(Comparator.comparingInt(AbstractWidget::getX));
        row.add(button);
        int total = row.size() * ADVANCEDDUMMY$SIZE + (row.size() - 1) * ADVANCEDDUMMY$GAP;
        int x = width / 2 - total / 2;
        for (AbstractWidget w : row) {
            w.setX(x);
            x += ADVANCEDDUMMY$SIZE + ADVANCEDDUMMY$GAP;
        }
    }
}
