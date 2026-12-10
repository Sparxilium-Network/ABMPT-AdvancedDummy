// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.sparxilium.abmpt.advanceddummy.AdvancedDummyClient;
import net.sparxilium.abmpt.advanceddummy.BackgroundMode;
import net.sparxilium.abmpt.advanceddummy.DummyConfig;
import net.sparxilium.abmpt.advanceddummy.McpService;
import net.sparxilium.abmpt.advanceddummy.WindowBrand;
import net.sparxilium.abmpt.advanceddummy.activity.ActivityConfig;
import net.sparxilium.abmpt.advanceddummy.activity.McpModeKey;
import net.sparxilium.abmpt.advanceddummy.privacy.PrivacyConfig;
import net.sparxilium.abmpt.advanceddummy.ui.FlatWidgets.Category;
import net.sparxilium.abmpt.advanceddummy.ui.FlatWidgets.Flat;
import net.sparxilium.abmpt.advanceddummy.ui.FlatWidgets.Label;
import net.sparxilium.abmpt.advanceddummy.ui.FlatWidgets.Row;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * 遊戲內設定（選項 → ABMPT-AdvancedDummy）：左邊分類（MCP 服務、AI 動作、客戶端），右邊分區的設定列，右下角套用與完成。
 * 扁平深色風格，不用原版的方塊按鈕。MCP、AI 動作與背景模式按「套用」或「完成」時當場生效；減少對外連線要重新啟動遊戲。
 * 只給使用者操作：MCP 工具不能操作這個畫面（見 ScreenTools）。
 */
public final class SettingsScreen extends Screen {
    private static final String KEY = "abmpt-advanceddummy.settings.";
    private static final Identifier ICON = Identifier.fromNamespaceAndPath(AdvancedDummyClient.MOD_ID, "icon.png");
    private static final int MARGIN = 8;
    private static final int SIDEBAR = 160;
    private static final int ROW = 18;

    private final Screen lastScreen;
    private final McpService mcp = McpService.get();

    // 切換分類、調整視窗大小時保留尚未存檔的值
    private int category;
    private boolean mcpEnabled;
    private String port;
    private String bind;
    private String allowed;
    private boolean background;
    private BackgroundMode.Options bg;
    private boolean blockMojang;
    private WindowBrand.When iconWhen;
    private WindowBrand.When titleWhen;
    private ActivityConfig.Hud hud;
    private ActivityConfig.ChatTarget chatTarget;
    private ActivityConfig.ChatScope chatScope;
    private ActivityConfig.LockMode lockMode;
    private Component message = Component.empty();
    private int messageColor = FlatWidgets.ON;

    private Flat apply;
    private int contentX;
    private int contentWidth;
    private int contentBottom;
    private final java.util.List<EditBox> boxes = new java.util.ArrayList<>();

    public SettingsScreen(Screen lastScreen) {
        super(Component.translatable(KEY + "title"));
        this.lastScreen = lastScreen;
        mcpEnabled = mcp == null || mcp.enabled();
        port = Integer.toString(mcp == null ? 3410 : mcp.port());
        bind = mcp == null ? "127.0.0.1" : mcp.bindAddress();
        allowed = mcp == null ? "" : mcp.allowedClients();
        background = BackgroundMode.enabled();
        bg = BackgroundMode.options();
        blockMojang = PrivacyConfig.saved();
        iconWhen = WindowBrand.settings().icon();
        titleWhen = WindowBrand.settings().title();
        ActivityConfig.Values a = ActivityConfig.get();
        hud = a.hud();
        chatTarget = a.chatTarget();
        chatScope = a.chatScope();
        lockMode = a.lockMode();
    }

    @Override
    protected void init() {
        // 側欄：分類
        int y = MARGIN + 40;
        String[] names = {"mcp", "activity", "client", "window"};
        for (int i = 0; i < names.length; i++) {
            int index = i;
            addRenderableWidget(new Category(MARGIN, y, SIDEBAR, Component.translatable(KEY + names[i]),
                    () -> category == index, () -> {
                        category = index;
                        rebuildWidgets();
                    }));
            y += ROW;
        }

        // 內容
        contentX = MARGIN + SIDEBAR + 6;
        contentWidth = Math.min(330, width - contentX - MARGIN);
        y = MARGIN;
        boxes.clear();
        if (category == 0) {
            y = section(y, "mcp");
            addRenderableWidget(new Label(contentX, y, contentWidth, ROW, this::status, this::statusColor, false));
            y += ROW;
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "mcp.enabled"),
                    () -> onOff(mcpEnabled), () -> mcpEnabled ? FlatWidgets.ON : FlatWidgets.OFF, () -> mcpEnabled = !mcpEnabled));
            y += ROW;
            y = editRow(y, "mcp.port", 40, 5, port, v -> port = v);
            y = editRow(y, "mcp.bind", 110, 45, bind, v -> bind = v);
            y = editRow(y, "mcp.allowed", 170, 400, allowed, v -> allowed = v);
            // 綁定非本機位址時的紅字警告（依目前輸入的值）
            addRenderableWidget(new Label(contentX, y, contentWidth, 24, this::exposureWarning, () -> FlatWidgets.OFF, false));
            y += 24; // 警告可能換成兩行
            // 複製 MCP 設定：各家 AI 用戶端的格式不同；兩欄排列，避免碰到右下角的「套用」「完成」
            McpClientConfig[] clients = McpClientConfig.values();
            int half = (contentWidth - 4) / 2;
            for (int i = 0; i < clients.length; i++) {
                McpClientConfig client = clients[i];
                int cx = contentX + (i % 2) * (half + 4);
                Row copy = addRenderableWidget(new Row(cx, y, half, Component.translatable(KEY + "mcp.copy." + client.key),
                        () -> Component.translatable(KEY + "mcp.copy"), () -> FlatWidgets.ACCENT, () -> copy(client)));
                copy.setTooltip(Tooltip.create(Component.translatable(KEY + "mcp.copy." + client.key + ".tooltip")));
                copy.active = mcp != null;
                if (i % 2 == 1 || i == clients.length - 1) y += ROW;
            }
        } else if (category == 1) {
            y = section(y, "activity");
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "activity.hud"),
                    () -> Component.translatable(KEY + "activity.hud." + lower(hud)),
                    () -> hud == ActivityConfig.Hud.OFF ? FlatWidgets.OFF : FlatWidgets.ON, () -> hud = next(hud)))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "activity.hud.tooltip")));
            y += ROW;
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "activity.chat"),
                    () -> Component.translatable(KEY + "activity.chat." + lower(chatTarget)),
                    () -> switch (chatTarget) {
                        case OFF -> FlatWidgets.OFF;
                        case LOCAL -> FlatWidgets.ON;
                        case SERVER -> FlatWidgets.WARN;
                    }, () -> chatTarget = next(chatTarget)))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "activity.chat.tooltip")));
            y += ROW;
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "activity.scope"),
                    () -> Component.translatable(KEY + "activity.scope." + lower(chatScope)),
                    () -> chatTarget == ActivityConfig.ChatTarget.OFF ? FlatWidgets.DIM : FlatWidgets.TEXT, () -> chatScope = next(chatScope)))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "activity.scope.tooltip")));
            y += ROW;
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "activity.lock"),
                    () -> Component.translatable(KEY + "activity.lock." + lower(lockMode)),
                    () -> lockMode == ActivityConfig.LockMode.OFF ? FlatWidgets.OFF : FlatWidgets.ON, () -> lockMode = next(lockMode)))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "activity.lock.tooltip", McpModeKey.keyName())));
            y += ROW;
            addRenderableWidget(new Label(contentX, y, contentWidth, ROW,
                    () -> Component.translatable(KEY + "activity.key", McpModeKey.keyName()), () -> FlatWidgets.DIM, false));
            y += ROW;
        } else if (category == 2) {
            y = section(y, "client");
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "background"),
                    () -> onOff(background), () -> background ? FlatWidgets.ON : FlatWidgets.OFF, () -> background = !background))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "background.tooltip")));
            y += ROW;
            // 背景模式的各項（總開關關閉時變暗、不生效）
            y = subRow(y, "background.noPause", () -> onOff(bg.noPause()), bg.noPause(),
                    () -> bg = new BackgroundMode.Options(!bg.noPause(), bg.sound(), bg.hideToasts(), bg.noAutoGrab()));
            y = subRow(y, "background.sound", () -> Component.translatable(KEY + "background.sound." + lower(bg.sound())),
                    bg.sound() != BackgroundMode.Sound.OFF,
                    () -> bg = new BackgroundMode.Options(bg.noPause(), next(bg.sound()), bg.hideToasts(), bg.noAutoGrab()));
            y = subRow(y, "background.hideToasts", () -> onOff(bg.hideToasts()), bg.hideToasts(),
                    () -> bg = new BackgroundMode.Options(bg.noPause(), bg.sound(), !bg.hideToasts(), bg.noAutoGrab()));
            y = subRow(y, "background.noAutoGrab", () -> onOff(bg.noAutoGrab()), bg.noAutoGrab(),
                    () -> bg = new BackgroundMode.Options(bg.noPause(), bg.sound(), bg.hideToasts(), !bg.noAutoGrab()));
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "privacy"),
                    () -> onOff(blockMojang), () -> blockMojang ? FlatWidgets.ON : FlatWidgets.OFF, () -> blockMojang = !blockMojang))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "privacy.tooltip")));
            y += ROW;
            addRenderableWidget(new Label(contentX, y, contentWidth, ROW,
                    () -> blockMojang != PrivacyConfig.enabled() ? Component.translatable(KEY + "privacy.restart") : Component.empty(),
                    () -> FlatWidgets.WARN, false));
            y += ROW;
        } else {
            y = section(y, "window");
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "window.icon"),
                    () -> Component.translatable(KEY + "window.when." + lower(iconWhen)),
                    () -> iconWhen == WindowBrand.When.OFF ? FlatWidgets.OFF : FlatWidgets.ON, () -> iconWhen = next(iconWhen)))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "window.icon.tooltip")));
            y += ROW;
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "window.title"),
                    () -> Component.translatable(KEY + "window.when." + lower(titleWhen)),
                    () -> titleWhen == WindowBrand.When.OFF ? FlatWidgets.OFF : FlatWidgets.ON, () -> titleWhen = next(titleWhen)))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "window.title.tooltip")));
            y += ROW;
            // 自訂圖示：點一下開啟設定資料夾；把 PNG 拖曳到這個畫面就匯入
            addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "window.custom"),
                    this::customIconValue, this::customIconColor, this::openFolder))
                    .setTooltip(Tooltip.create(Component.translatable(KEY + "window.custom.tooltip", WindowBrand.CUSTOM_ICON,
                            WindowBrand.MIN_SIZE, WindowBrand.MAX_SIZE)));
            y += ROW;
            Row reset = addRenderableWidget(new Row(contentX, y, contentWidth, Component.translatable(KEY + "window.reset"),
                    () -> Component.translatable(KEY + "window.reset.action"), () -> FlatWidgets.ACCENT, this::resetIcon));
            reset.setTooltip(Tooltip.create(Component.translatable(KEY + "window.reset.tooltip")));
            y += ROW;
            addRenderableWidget(new Label(contentX, y, contentWidth, ROW,
                    () -> Component.translatable(KEY + "window.drop"), () -> FlatWidgets.DIM, false));
            y += ROW;
        }
        addRenderableWidget(new Label(contentX, y, contentWidth, 30, () -> message, () -> messageColor, false));
        contentBottom = y + 30;

        // 右下角
        int bx = width - MARGIN - 80;
        int by = height - MARGIN - 20;
        addRenderableWidget(new Flat(bx, by, 80, CommonComponents.GUI_DONE, this::onClose));
        apply = addRenderableWidget(new Flat(bx, by - 24, 80, Component.translatable(KEY + "apply"), () -> save()));
    }

    /** 左邊是名稱、右邊是輸入框的一列。 */
    private int editRow(int y, String key, int boxWidth, int maxLength, String value, java.util.function.Consumer<String> responder) {
        Label label = addRenderableWidget(new Label(contentX, y, contentWidth, ROW,
                () -> Component.translatable(KEY + key), () -> FlatWidgets.TEXT, false));
        label.setTooltip(Tooltip.create(Component.translatable(KEY + key + ".tooltip")));
        EditBox box = new EditBox(font, contentX + contentWidth - 6 - boxWidth, y + 5, boxWidth, 10, Component.translatable(KEY + key));
        box.setBordered(false);
        box.setMaxLength(maxLength);
        box.setTextShadow(false);
        box.setValue(value);
        box.setResponder(responder);
        addRenderableWidget(box);
        boxes.add(box);
        return y + ROW;
    }

    /** 綁定位址不是本機時的警告；位址打錯時提示格式。 */
    private Component exposureWarning() {
        java.net.InetAddress a;
        try {
            a = net.sparxilium.abmpt.advanceddummy.mcp.HttpGuard.parseIp(bind);
        } catch (IllegalArgumentException e) {
            return Component.translatable(KEY + "mcp.bind.invalid");
        }
        if (a.isLoopbackAddress()) return Component.empty();
        return Component.translatable(KEY + (a.isAnyLocalAddress() ? "mcp.bind.warnAll" : "mcp.bind.warn"));
    }

    private int section(int y, String key) {
        addRenderableWidget(new Label(contentX, y, contentWidth, 16, () -> Component.translatable(KEY + key), () -> FlatWidgets.ACCENT, true));
        return y + 18;
    }

    /** 背景模式底下縮排的一列；值的顏色依開關，總開關關閉時變暗。 */
    private int subRow(int y, String key, Supplier<Component> value, boolean ignored, Runnable toggle) {
        Row row = addRenderableWidget(new Row(contentX, y, contentWidth, Component.literal("  ").append(Component.translatable(KEY + key)),
                value, () -> !background ? FlatWidgets.DIM : FlatWidgets.TEXT, toggle));
        row.setTooltip(Tooltip.create(Component.translatable(KEY + key + ".tooltip")));
        return y + ROW;
    }

    private static String lower(Enum<?> e) {
        return e.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static <E extends Enum<E>> E next(E e) {
        E[] all = e.getDeclaringClass().getEnumConstants();
        return all[(e.ordinal() + 1) % all.length];
    }

    private ActivityConfig.Values activity() {
        return new ActivityConfig.Values(hud, chatTarget, chatScope, lockMode);
    }

    private static Component onOff(boolean on) {
        return on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
    }

    private void copy(McpClientConfig client) {
        minecraft.keyboardHandler.setClipboard(client.format(mcp.url(), mcp.token()));
        message = Component.translatable(KEY + "mcp.copied", Component.translatable(KEY + "mcp.copy." + client.key));
        messageColor = FlatWidgets.ON;
    }

    private Component customIconValue() {
        String st = WindowBrand.customIconStatus();
        if (st == null) return Component.translatable(KEY + "window.custom.none");
        if (st.startsWith("!")) return Component.translatable(KEY + "window.custom.invalid");
        return Component.literal(st);
    }

    private int customIconColor() {
        String st = WindowBrand.customIconStatus();
        if (st == null) return FlatWidgets.DIM;
        return st.startsWith("!") ? FlatWidgets.OFF : FlatWidgets.ON;
    }

    private void openFolder() {
        try {
            java.nio.file.Files.createDirectories(WindowBrand.folder());
            com.mojang.blaze3d.Blaze3D.openPath(WindowBrand.folder());
        } catch (IOException | RuntimeException e) {
            message = Component.translatable(KEY + "saveFailed", e.getMessage());
            messageColor = FlatWidgets.OFF;
        }
    }

    private void resetIcon() {
        try {
            message = Component.translatable(KEY + (WindowBrand.resetIcon() ? "window.reset.done" : "window.reset.none"));
            messageColor = FlatWidgets.ON;
        } catch (IOException e) {
            message = Component.translatable(KEY + "saveFailed", e.getMessage());
            messageColor = FlatWidgets.OFF;
        }
    }

    /** 把 PNG 拖曳到設定畫面：匯入成自訂圖示（只取第一個檔案）。 */
    @Override
    public void onFilesDrop(java.util.List<java.nio.file.Path> files) {
        if (files.isEmpty()) return;
        java.nio.file.Path f = files.getFirst();
        try {
            int size = WindowBrand.importIcon(f);
            message = Component.translatable(KEY + "window.imported", f.getFileName().toString(), size + "x" + size);
            messageColor = FlatWidgets.ON;
        } catch (IOException | RuntimeException e) {
            message = Component.translatable(KEY + "window.importFailed", f.getFileName().toString(), String.valueOf(e.getMessage()));
            messageColor = FlatWidgets.OFF;
        }
        if (category != 3) {
            category = 3;
            rebuildWidgets();
        }
    }

    private Component status() {
        if (mcp == null) return Component.translatable(KEY + "mcp.status.noConfig");
        if (mcp.running()) return Component.translatable(KEY + "mcp.status.running", mcp.url());
        if (!mcp.enabled()) return Component.translatable(KEY + "mcp.status.disabled");
        return Component.translatable(KEY + "mcp.status.error", String.valueOf(mcp.error()));
    }

    private int statusColor() {
        if (mcp != null && mcp.running()) return FlatWidgets.ON;
        if (mcp != null && !mcp.enabled()) return FlatWidgets.DIM;
        return FlatWidgets.OFF;
    }

    /** 有沒有還沒套用的變更。 */
    private boolean dirty() {
        if (background != BackgroundMode.enabled() || blockMojang != PrivacyConfig.saved()) return true;
        if (!new WindowBrand.Settings(iconWhen, titleWhen).equals(WindowBrand.settings())) return true;
        if (!bg.equals(BackgroundMode.options())) return true;
        if (!activity().equals(ActivityConfig.get())) return true;
        if (mcp == null) return false;
        return mcpEnabled != mcp.enabled() || !port.trim().equals(Integer.toString(mcp.port()))
                || !bind.trim().equals(mcp.bindAddress()) || !DummyConfig.normalizeAllowed(allowed).equals(mcp.allowedClients());
    }

    /** 存檔並套用；有錯誤時顯示在畫面上並回傳 false。 */
    private boolean save() {
        message = Component.empty();
        int p;
        try {
            p = Integer.parseInt(port.trim());
            if (p < 1 || p > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            message = Component.translatable(KEY + "mcp.port.invalid");
            messageColor = FlatWidgets.OFF;
            return false;
        }
        try {
            if (mcp != null) {
                try {
                    DummyConfig.checkNetwork(bind, allowed);
                } catch (IOException e) {
                    message = Component.translatable(KEY + "mcp.network.invalid", e.getMessage());
                    messageColor = FlatWidgets.OFF;
                    return false;
                }
                mcp.apply(mcpEnabled, p, bind, allowed, background);
            }
            else BackgroundMode.set(background);
            if (blockMojang != PrivacyConfig.saved()) PrivacyConfig.save(blockMojang);
            WindowBrand.Settings w = new WindowBrand.Settings(iconWhen, titleWhen);
            if (!w.equals(WindowBrand.settings())) WindowBrand.save(w);
            if (!bg.equals(BackgroundMode.options())) BackgroundMode.save(bg);
            if (!activity().equals(ActivityConfig.get())) ActivityConfig.save(activity());
        } catch (IOException e) {
            message = Component.translatable(KEY + "saveFailed", e.getMessage());
            messageColor = FlatWidgets.OFF;
            return false;
        }
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        // 側欄與內容的底板
        g.fill(MARGIN, MARGIN, MARGIN + SIDEBAR, height - MARGIN, FlatWidgets.PANEL);
        g.fill(contentX, MARGIN, contentX + contentWidth, contentBottom, FlatWidgets.PANEL);
        // 側欄標頭：圖示、名稱、版本
        g.blit(RenderPipelines.GUI_TEXTURED, ICON, MARGIN + 6, MARGIN + 7, 0f, 0f, 24, 24, 256, 256, 256, 256);
        g.text(font, "ABMPT-AdvancedDummy", MARGIN + 36, MARGIN + 9, FlatWidgets.TEXT, false);
        g.text(font, AdvancedDummyClient.version, MARGIN + 36, MARGIN + 20, FlatWidgets.DIM, false);
        // 輸入框的底
        for (EditBox box : boxes) {
            g.fill(box.getX() - 4, box.getY() - 3, box.getRight() + 2, box.getBottom() + 1, 0x80000000);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (apply != null) apply.active = dirty();
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (save()) minecraft.gui.setScreen(lastScreen);
    }
}
