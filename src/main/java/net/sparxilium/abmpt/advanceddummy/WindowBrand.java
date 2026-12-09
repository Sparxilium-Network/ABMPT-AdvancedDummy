// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import com.mojang.blaze3d.platform.IconSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.resources.IoSupplier;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import net.sparxilium.abmpt.advanceddummy.mixin.WindowAccessor;
import net.sparxilium.abmpt.advanceddummy.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * 視窗圖示與標題換成 ABMPT Advanced Dummy 的，避免和一般 Minecraft 搞混：
 * {@code config/abmpt-advanceddummy/window.properties} 的 {@code brand}（預設 true）。
 * 標題後面加上名稱與 MCP 狀態（執行中／MCP 模式），狀態改變時更新。
 */
public final class WindowBrand {
    private static final Logger LOG = LoggerFactory.getLogger("ABMPT-AdvancedDummy");
    private static final String ICON = "/assets/abmpt-advanceddummy/icon.png";
    private static final String COMMENT = "ABMPT-AdvancedDummy: replace the window icon and title (brand = true or false).";
    private static Boolean enabled;
    private static PackMetadataResources vanillaResources;
    private static IconSet vanillaIcons;
    private static String lastSuffix = "";

    private WindowBrand() {}

    public static synchronized boolean enabled() {
        if (enabled == null) enabled = load();
        return enabled;
    }

    /** 寫入設定檔並立刻套用圖示與標題。 */
    public static void save(boolean brand) throws IOException {
        Path file = file();
        Files.createDirectories(file.getParent());
        Properties props = new Properties();
        props.setProperty("brand", Boolean.toString(brand));
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            props.store(w, COMMENT);
        }
        synchronized (WindowBrand.class) {
            enabled = brand;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            applyIcon(mc);
            mc.updateTitle();
        });
    }

    /** 由 mixin 在遊戲設定原版圖示時呼叫，記下原版來源；回傳 true 表示已經換成我們的圖示。 */
    public static boolean onSetIcon(WindowAccessor window, PackMetadataResources resources, IconSet icons) {
        vanillaResources = resources;
        vanillaIcons = icons;
        return enabled() && setOwnIcon(window);
    }

    private static void applyIcon(Minecraft mc) {
        if (enabled()) {
            setOwnIcon((WindowAccessor) (Object) mc.getWindow());
        } else if (vanillaResources != null) {
            try {
                mc.getWindow().setIcon(vanillaResources, vanillaIcons);
            } catch (IOException e) {
                LOG.warn("Failed to restore the Minecraft window icon", e);
            }
        }
    }

    private static boolean setOwnIcon(WindowAccessor window) {
        IoSupplier<InputStream> icon = () -> {
            InputStream in = WindowBrand.class.getResourceAsStream(ICON);
            if (in == null) throw new IOException("missing " + ICON);
            return in;
        };
        try {
            window.advanceddummy$setIcon(List.of(icon));
            return true;
        } catch (IOException | RuntimeException e) {
            LOG.warn("Failed to set the window icon; keeping the Minecraft icon", e);
            return false;
        }
    }

    /** 加在原版標題後面。 */
    public static String decorate(String title) {
        if (!enabled()) return title;
        return title + " · ABMPT Advanced Dummy" + suffix();
    }

    /** 每個 tick 檢查 MCP 狀態，有變化才更新標題。 */
    public static void tick(Minecraft mc) {
        String s = enabled() + suffix();
        if (!s.equals(lastSuffix)) {
            lastSuffix = s;
            mc.updateTitle();
        }
    }

    private static String suffix() {
        if (Activity.inMcpMode()) return " [" + I18n.get("abmpt-advanceddummy.title.mcpMode") + "]";
        McpService mcp = McpService.get();
        if (mcp != null && mcp.running()) return " [" + I18n.get("abmpt-advanceddummy.title.mcpRunning") + "]";
        return "";
    }

    private static Path file() {
        return Platform.configDir().resolve("abmpt-advanceddummy").resolve("window.properties");
    }

    private static boolean load() {
        Path file = file();
        Properties props = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    props.load(r);
                }
            } else {
                Files.createDirectories(file.getParent());
                props.setProperty("brand", "true");
                try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                    props.store(w, COMMENT);
                }
            }
        } catch (IOException e) {
            LOG.warn("Failed to read window.properties; using the default", e);
        }
        return !"false".equals(props.getProperty("brand", "true").trim());
    }
}
