// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import net.sparxilium.abmpt.advanceddummy.McpService;
import net.sparxilium.abmpt.advanceddummy.privacy.PrivacyConfig;

import java.io.IOException;

/**
 * 遊戲內設定（選項 → ABMPT-AdvancedDummy）：MCP 開關、埠號、狀態、複製 token，背景模式，減少對外連線。
 * MCP 與背景模式按「套用」或「完成」時當場生效；減少對外連線要重新啟動遊戲。
 * 只給使用者操作：MCP 工具不能操作這個畫面（見 ScreenTools）。
 */
public final class SettingsScreen extends Screen {
    private static final String KEY = "abmpt-advanceddummy.settings.";
    private static final int FULL = 310;
    private static final int HALF = 150;

    private final Screen lastScreen;
    private HeaderAndFooterLayout layout;
    private final McpService mcp = McpService.get();

    // 畫面重建（套用、調整視窗大小）時保留尚未存檔的值
    private boolean mcpEnabled;
    private String port;
    private boolean background;
    private boolean blockMojang;
    private Component message;

    private EditBox portBox;

    public SettingsScreen(Screen lastScreen) {
        super(Component.translatable(KEY + "title"));
        this.lastScreen = lastScreen;
        mcpEnabled = mcp == null || mcp.enabled();
        port = Integer.toString(mcp == null ? 3410 : mcp.port());
        background = BackgroundMode.enabled();
        blockMojang = PrivacyConfig.saved();
    }

    @Override
    protected void init() {
        // 每次重建（套用、切換、調整視窗大小）都用新的 layout，否則舊的元件會留在 layout 裡再被加一次
        layout = new HeaderAndFooterLayout(this, 33, 33);
        layout.addTitleHeader(title, font);
        LinearLayout col = layout.addToContents(LinearLayout.vertical().spacing(6));

        col.addChild(new StringWidget(Component.translatable(KEY + "mcp").withStyle(ChatFormatting.YELLOW), font));
        col.addChild(new MultiLineTextWidget(status(), font).setMaxWidth(FULL));

        LinearLayout row1 = col.addChild(LinearLayout.horizontal().spacing(10));
        row1.addChild(CycleButton.onOffBuilder(mcpEnabled).create(0, 0, HALF, 20,
                Component.translatable(KEY + "mcp.enabled"), (b, v) -> mcpEnabled = v));
        portBox = new EditBox(font, 0, 0, HALF, 20, Component.translatable(KEY + "mcp.port"));
        portBox.setMaxLength(5);
        portBox.setValue(port);
        portBox.setResponder(v -> port = v);
        portBox.setHint(Component.translatable(KEY + "mcp.port"));
        portBox.setTooltip(Tooltip.create(Component.translatable(KEY + "mcp.port.tooltip")));
        row1.addChild(portBox);

        LinearLayout row2 = col.addChild(LinearLayout.horizontal().spacing(10));
        row2.addChild(Button.builder(Component.translatable(KEY + "apply"), b -> {
            if (save()) rebuildWidgets();
        }).width(HALF).build());
        Button copy = Button.builder(Component.translatable(KEY + "mcp.copyToken"), b -> {
            minecraft.keyboardHandler.setClipboard(mcpJson(mcp.port(), mcp.token()));
            message = Component.translatable(KEY + "mcp.copied").withStyle(ChatFormatting.GREEN);
            rebuildWidgets();
        }).width(HALF).tooltip(Tooltip.create(Component.translatable(KEY + "mcp.copyToken.tooltip"))).build();
        copy.active = mcp != null;
        row2.addChild(copy);

        col.addChild(new StringWidget(Component.translatable(KEY + "client").withStyle(ChatFormatting.YELLOW), font));
        col.addChild(CycleButton.onOffBuilder(background).create(0, 0, FULL, 20,
                Component.translatable(KEY + "background"), (b, v) -> background = v))
                .setTooltip(Tooltip.create(Component.translatable(KEY + "background.tooltip")));
        col.addChild(CycleButton.onOffBuilder(blockMojang).create(0, 0, FULL, 20,
                Component.translatable(KEY + "privacy"), (b, v) -> {
                    blockMojang = v;
                    rebuildWidgets();
                }))
                .setTooltip(Tooltip.create(Component.translatable(KEY + "privacy.tooltip")));
        if (blockMojang != PrivacyConfig.enabled()) {
            col.addChild(new StringWidget(Component.translatable(KEY + "privacy.restart").withStyle(ChatFormatting.GOLD), font));
        }
        if (message != null) col.addChild(new MultiLineTextWidget(message, font).setMaxWidth(FULL));

        layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).width(200).build());
        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    /** 複製到剪貼簿的 MCP 用戶端設定（貼進 .mcp.json 的 mcpServers）。 */
    static String mcpJson(int port, String token) {
        return """
                "abmpt-advanced": {
                  "type": "http",
                  "url": "http://127.0.0.1:%d/mcp",
                  "headers": { "Authorization": "Bearer %s" }
                },""".formatted(port, token);
    }

    private Component status() {
        if (mcp == null) return Component.translatable(KEY + "mcp.status.noConfig").withStyle(ChatFormatting.RED);
        if (mcp.running()) {
            return Component.translatable(KEY + "mcp.status.running", "http://127.0.0.1:" + mcp.port() + "/mcp")
                    .withStyle(ChatFormatting.GREEN);
        }
        if (!mcp.enabled()) return Component.translatable(KEY + "mcp.status.disabled").withStyle(ChatFormatting.GRAY);
        return Component.translatable(KEY + "mcp.status.error", String.valueOf(mcp.error())).withStyle(ChatFormatting.RED);
    }

    /** 存檔並套用；有錯誤時顯示在畫面上並回傳 false。 */
    private boolean save() {
        message = null;
        int p;
        try {
            p = Integer.parseInt(port.trim());
            if (p < 1 || p > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            message = Component.translatable(KEY + "mcp.port.invalid").withStyle(ChatFormatting.RED);
            rebuildWidgets();
            return false;
        }
        try {
            if (mcp != null) mcp.apply(mcpEnabled, p, background);
            else BackgroundMode.set(background);
            if (blockMojang != PrivacyConfig.saved()) PrivacyConfig.save(blockMojang);
        } catch (IOException e) {
            message = Component.translatable(KEY + "saveFailed", e.getMessage()).withStyle(ChatFormatting.RED);
            rebuildWidgets();
            return false;
        }
        return true;
    }

    @Override
    protected void repositionElements() {
        if (layout != null) layout.arrangeElements();
    }

    @Override
    public void onClose() {
        if (save()) minecraft.gui.setScreen(lastScreen);
    }
}
