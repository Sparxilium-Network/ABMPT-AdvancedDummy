// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** 設定畫面用的扁平深色元件：不用原版的方塊按鈕貼圖，只畫半透明色塊與文字。 */
final class FlatWidgets {
    static final int PANEL = 0xD0101214;
    static final int SECTION = 0x60000000;
    static final int HOVER = 0x1EFFFFFF;
    static final int SELECTED = 0x2CFFFFFF;
    static final int ACCENT = 0xFF8FE3C9;
    static final int TEXT = 0xFFE6E6E6;
    static final int DIM = 0xFF8C9399;
    static final int ON = 0xFF7BD88F;
    static final int OFF = 0xFFE57373;
    static final int WARN = 0xFFE5C07B;

    private FlatWidgets() {
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    /** 不能點的文字列（區段標題、狀態、訊息）。 */
    static final class Label extends AbstractWidget {
        private final Supplier<Component> text;
        private final IntSupplier color;
        private final boolean section;

        Label(int x, int y, int width, int height, Supplier<Component> text, IntSupplier color, boolean section) {
            super(x, y, width, height, text.get());
            this.text = text;
            this.color = color;
            this.section = section;
        }

        @Override
        public Component getMessage() {
            return text.get();
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Component t = text.get();
            if (section) {
                g.fill(getX(), getY(), getRight(), getBottom(), SECTION);
                g.text(font(), "◆", getX() + 6, getY() + (height - 8) / 2, ACCENT, false);
                g.text(font(), t, getX() + 16, getY() + (height - 8) / 2, ACCENT, false);
            } else if (!t.getString().isEmpty()) {
                g.textWithWordWrap(font(), t, getX() + 6, getY() + (height <= 18 ? (height - 8) / 2 : 2), width - 12,
                        color.getAsInt(), false);
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            return false;
        }

        /**
         * 點擊不落在標籤上：畫面把點擊交給第一個 isMouseOver 的元件，整列寬的標籤會擋住同一列右邊的輸入框。
         * 提示文字用的是 areCoordinatesInRectangle，不受影響。
         */
        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return false;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** 一列設定：左邊名稱，右邊目前的值；整列可以點（切換或執行動作）。 */
    static final class Row extends AbstractButton {
        private final Component label;
        private final Supplier<Component> value;
        private final IntSupplier valueColor;
        private final Runnable action;

        Row(int x, int y, int width, Component label, Supplier<Component> value, IntSupplier valueColor, Runnable action) {
            super(x, y, width, 18, label);
            this.label = label;
            this.value = value;
            this.valueColor = valueColor;
            this.action = action;
        }

        @Override
        public Component getMessage() {
            return Component.empty().append(label).append(": ").append(value.get());
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            if (isHoveredOrFocused()) g.fill(getX(), getY(), getRight(), getBottom(), HOVER);
            int ty = getY() + (height - 8) / 2;
            g.text(font(), label, getX() + 6, ty, TEXT, false);
            Component v = value.get();
            g.text(font(), v, getRight() - 6 - font().width(v), ty, valueColor.getAsInt(), false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** 側欄的分類。 */
    static final class Category extends AbstractButton {
        private final BooleanSupplier selected;
        private final Runnable action;

        Category(int x, int y, int width, Component label, BooleanSupplier selected, Runnable action) {
            super(x, y, width, 18, label);
            this.selected = selected;
            this.action = action;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            boolean sel = selected.getAsBoolean();
            if (sel) {
                g.fill(getX(), getY(), getRight(), getBottom(), SELECTED);
                g.fill(getRight() - 2, getY(), getRight(), getBottom(), ACCENT);
            } else if (isHoveredOrFocused()) {
                g.fill(getX(), getY(), getRight(), getBottom(), HOVER);
            }
            g.text(font(), getMessage(), getX() + 8, getY() + (height - 8) / 2, sel ? TEXT : ACCENT, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** 右下角的扁平按鈕（套用、完成）。 */
    static final class Flat extends AbstractButton {
        private final Runnable action;

        Flat(int x, int y, int width, Component label, Runnable action) {
            super(x, y, width, 20, label);
            this.action = action;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            g.fill(getX(), getY(), getRight(), getBottom(), active && isHoveredOrFocused() ? 0xD0303438 : PANEL);
            g.centeredText(font(), getMessage(), getX() + width / 2, getY() + (height - 8) / 2, active ? TEXT : DIM);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
