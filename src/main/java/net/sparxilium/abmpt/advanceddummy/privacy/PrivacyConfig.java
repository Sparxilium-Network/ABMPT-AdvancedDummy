// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 減少對外連線的設定：{@code config/abmpt-advanceddummy/privacy.properties}，和 MCP 的設定分開。
 * 在 mixin 載入時讀取（不能引用 Minecraft 的類別），改了要重新啟動遊戲。
 */
public final class PrivacyConfig {
    private static Boolean enabled;

    private PrivacyConfig() {}

    public static synchronized boolean enabled() {
        if (enabled == null) enabled = load();
        return enabled;
    }

    /** 設定檔目前的值（遊戲內設定畫面改過、還沒重新啟動時會和 {@link #enabled()} 不同）。 */
    public static boolean saved() {
        return load();
    }

    /** 寫入設定檔，下次啟動遊戲生效。 */
    public static void save(boolean blockMojangServices) throws IOException {
        Path file = file();
        Files.createDirectories(file.getParent());
        Properties props = new Properties();
        props.setProperty("blockMojangServices", Boolean.toString(blockMojangServices));
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            props.store(w, COMMENT);
        }
    }

    private static final String COMMENT = "ABMPT-AdvancedDummy: block telemetry, Realms, friends, account properties, block list and early "
            + "profile key requests to Mojang. Restart the game after changing.";

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("abmpt-advanceddummy").resolve("privacy.properties");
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
                props.setProperty("blockMojangServices", "true");
                try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                    props.store(w, COMMENT);
                }
            }
        } catch (IOException e) {
            System.err.println("[abmpt-advanceddummy] Cannot read " + file + ", blocking Mojang services: " + e);
            return true;
        }
        // 只有明確寫 false 才關閉（安全優先）
        return !"false".equals(props.getProperty("blockMojangServices", "true").trim());
    }
}
