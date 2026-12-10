// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import com.mojang.blaze3d.platform.IconSet;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.resources.IoSupplier;
import net.sparxilium.abmpt.advanceddummy.activity.Activity;
import net.sparxilium.abmpt.advanceddummy.mixin.WindowAccessor;
import net.sparxilium.abmpt.advanceddummy.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * 視窗圖示與標題換成 ABMPT Advanced Dummy 的，避免和一般 Minecraft 搞混。
 * {@code config/abmpt-advanceddummy/window.properties}：{@code icon}、{@code title} 各自決定何時換
 * （ALWAYS／MCP_RUNNING／MCP_MODE／OFF，預設 ALWAYS）。圖示可以換成自訂的 {@code custom-icon.png}
 * （正方形 PNG，16–1024 像素），從設定畫面拖曳匯入或直接放進設定資料夾。狀態改變時才更新。
 */
public final class WindowBrand {
    private static final Logger LOG = LoggerFactory.getLogger("ABMPT-AdvancedDummy");
    private static final String ICON = "/assets/abmpt-advanceddummy/icon.png";
    private static final String COMMENT = "ABMPT-AdvancedDummy: when to replace the window icon and title "
            + "(icon / title = ALWAYS, MCP_RUNNING, MCP_MODE or OFF). Custom icon: custom-icon.png in this folder.";
    public static final String CUSTOM_ICON = "custom-icon.png";
    public static final int MIN_SIZE = 16;
    public static final int MAX_SIZE = 1024;
    private static final long MAX_BYTES = 4L * 1024 * 1024;

    /** 何時換成我們的圖示或標題。 */
    public enum When { ALWAYS, MCP_RUNNING, MCP_MODE, OFF }

    public record Settings(When icon, When title) {
        public static final Settings DEFAULT = new Settings(When.ALWAYS, When.ALWAYS);
    }

    private static Settings settings;
    private static PackMetadataResources vanillaResources;
    private static IconSet vanillaIcons;
    /** 目前套用的圖示：vanilla、default 或 custom:<大小>:<修改時間>；null 表示還沒設定過。 */
    private static String appliedIcon;
    private static String lastTitle = "";

    private WindowBrand() {}

    public static synchronized Settings settings() {
        if (settings == null) settings = load();
        return settings;
    }

    /** 寫入設定檔，下一個 tick 套用。 */
    public static void save(Settings s) throws IOException {
        Path file = file();
        Files.createDirectories(file.getParent());
        Properties props = new Properties();
        props.setProperty("icon", s.icon().name());
        props.setProperty("title", s.title().name());
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            props.store(w, COMMENT);
        }
        synchronized (WindowBrand.class) {
            settings = s;
        }
    }

    /** 這個時機目前是否成立。 */
    public static boolean active(When when) {
        return switch (when) {
            case ALWAYS -> true;
            case OFF -> false;
            case MCP_MODE -> Activity.inMcpMode();
            case MCP_RUNNING -> {
                McpService mcp = McpService.get();
                yield Activity.inMcpMode() || (mcp != null && mcp.running());
            }
        };
    }

    // ---- 圖示 ----

    /** 由 mixin 在遊戲設定原版圖示時呼叫，記下原版來源；回傳 true 表示已經換成我們的圖示。 */
    public static boolean onSetIcon(WindowAccessor window, PackMetadataResources resources, IconSet icons) {
        vanillaResources = resources;
        vanillaIcons = icons;
        if (!active(settings().icon())) {
            appliedIcon = "vanilla";
            return false;
        }
        String key = ownKey();
        if (setOwnIcon(window, key)) {
            appliedIcon = key;
            return true;
        }
        appliedIcon = "vanilla";
        return false;
    }

    /** 每個 tick 檢查：圖示與標題該換的時候才換。 */
    public static void tick(Minecraft mc) {
        if (appliedIcon != null) {
            String want = active(settings().icon()) ? ownKey() : "vanilla";
            if (!want.equals(appliedIcon)) {
                appliedIcon = want;
                if (want.equals("vanilla")) restoreVanilla(mc);
                else if (!setOwnIcon((WindowAccessor) (Object) mc.getWindow(), want)) restoreVanilla(mc);
            }
        }
        String t = titleSuffix();
        if (!t.equals(lastTitle)) {
            lastTitle = t;
            mc.updateTitle();
        }
    }

    private static void restoreVanilla(Minecraft mc) {
        if (vanillaResources == null) return;
        try {
            mc.getWindow().setIcon(vanillaResources, vanillaIcons);
        } catch (IOException e) {
            LOG.warn("Failed to restore the Minecraft window icon", e);
        }
    }

    /** 要用的我們的圖示：有自訂圖示就用它（含大小與修改時間，檔案換了會重新套用），否則內建的。 */
    private static String ownKey() {
        Path custom = customIcon();
        try {
            if (Files.isRegularFile(custom)) return "custom:" + Files.size(custom) + ":" + Files.getLastModifiedTime(custom).toMillis();
        } catch (IOException ignored) {
            // 讀不到就用內建的
        }
        return "default";
    }

    private static boolean setOwnIcon(WindowAccessor window, String key) {
        if (key.startsWith("custom:")) {
            try {
                byte[] png = readCustom();
                window.advanceddummy$setIcon(List.of(() -> new ByteArrayInputStream(png)));
                return true;
            } catch (IOException | RuntimeException e) {
                LOG.warn("Custom window icon {} is not usable ({}); using the built-in icon", CUSTOM_ICON, e.getMessage());
            }
        }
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

    /** 讀自訂圖示並檢查格式；不符合時丟出說明原因的 IOException。 */
    private static byte[] readCustom() throws IOException {
        Path custom = customIcon();
        if (Files.size(custom) > MAX_BYTES) throw new IOException("larger than 4 MB");
        byte[] png = Files.readAllBytes(custom);
        check(png);
        return png;
    }

    private static void check(byte[] png) throws IOException {
        if (png.length < 8 || (png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
            throw new IOException("not a PNG file");
        }
        try (NativeImage img = NativeImage.read(png)) {
            int w = img.getWidth(), h = img.getHeight();
            if (w != h) throw new IOException("not square (" + w + "x" + h + ")");
            if (w < MIN_SIZE || w > MAX_SIZE) throw new IOException("size " + w + "x" + h + " is outside " + MIN_SIZE + "-" + MAX_SIZE);
        }
    }

    /** 匯入自訂圖示（設定畫面拖曳）：檢查後複製成 custom-icon.png。回傳圖片邊長。 */
    public static int importIcon(Path source) throws IOException {
        if (!Files.isRegularFile(source)) throw new IOException("not a file");
        if (Files.size(source) > MAX_BYTES) throw new IOException("larger than 4 MB");
        byte[] png = Files.readAllBytes(source);
        check(png);
        int size;
        try (NativeImage img = NativeImage.read(png)) {
            size = img.getWidth();
        }
        Path target = customIcon();
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(CUSTOM_ICON + ".tmp");
        Files.write(tmp, png);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        return size;
    }

    /** 刪除自訂圖示，改回內建的；回傳是否真的有刪。 */
    public static boolean resetIcon() throws IOException {
        return Files.deleteIfExists(customIcon());
    }

    /** 設定畫面顯示用：null 表示沒有自訂圖示；否則是邊長或無效的原因。 */
    public static String customIconStatus() {
        if (!Files.isRegularFile(customIcon())) return null;
        try {
            byte[] png = readCustom();
            try (NativeImage img = NativeImage.read(png)) {
                return img.getWidth() + "x" + img.getHeight();
            }
        } catch (IOException | RuntimeException e) {
            return "!" + e.getMessage();
        }
    }

    public static Path folder() {
        return Platform.configDir().resolve("abmpt-advanceddummy");
    }

    private static Path customIcon() {
        return folder().resolve(CUSTOM_ICON);
    }

    // ---- 標題 ----

    /** 加在原版標題後面。 */
    public static String decorate(String title) {
        String s = titleSuffix();
        return s.isEmpty() ? title : title + s;
    }

    private static String titleSuffix() {
        if (!active(settings().title())) return "";
        String state = "";
        if (Activity.inMcpMode()) state = " [" + I18n.get("abmpt-advanceddummy.title.mcpMode") + "]";
        else {
            McpService mcp = McpService.get();
            if (mcp != null && mcp.running()) state = " [" + I18n.get("abmpt-advanceddummy.title.mcpRunning") + "]";
        }
        return " · ABMPT Advanced Dummy" + state;
    }

    // ---- 設定檔 ----

    private static Path file() {
        return folder().resolve("window.properties");
    }

    private static Settings load() {
        Path file = file();
        Properties props = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    props.load(r);
                }
            } else {
                save(Settings.DEFAULT);
                return Settings.DEFAULT;
            }
        } catch (IOException e) {
            LOG.warn("Failed to read window.properties; using the defaults", e);
            return Settings.DEFAULT;
        }
        // 舊版只有 brand=true/false
        When legacy = "false".equals(props.getProperty("brand", "true").trim()) ? When.OFF : When.ALWAYS;
        return new Settings(when(props, "icon", legacy), when(props, "title", legacy));
    }

    private static When when(Properties props, String key, When def) {
        String v = props.getProperty(key);
        if (v == null) return def;
        try {
            return When.valueOf(v.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            LOG.warn("Unknown {}={} in window.properties; using {}", key, v, def);
            return def;
        }
    }
}
