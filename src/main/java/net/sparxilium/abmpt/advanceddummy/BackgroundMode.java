// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * 背景模式（總開關在 config.properties 的 backgroundMode，預設開啟）：讓測試客戶端不干擾使用者。
 * 各項可以在設定畫面分別開關（{@code config/abmpt-advanceddummy/background.properties}），只在總開關開啟時生效：
 * <ul>
 *   <li>noPause：失焦或最小化時不自動打開暫停畫面</li>
 *   <li>sound：靜音（一律、只在失焦時、不靜音）</li>
 *   <li>hideToasts：不顯示右上角提示（內容仍記進訊息紀錄）</li>
 *   <li>noAutoGrab：不自動鎖定滑鼠；使用者自己點擊或按鍵造成的鎖定照常放行</li>
 * </ul>
 * 只在記憶體中生效（由 mixin 實作），不修改 options.txt。
 */
public final class BackgroundMode {
    public enum Sound { ALWAYS, UNFOCUSED, OFF }

    public record Options(boolean noPause, Sound sound, boolean hideToasts, boolean noAutoGrab) {
        public static final Options DEFAULT = new Options(true, Sound.UNFOCUSED, true, true);
    }

    /** 使用者按下按鍵或滑鼠後多久內的滑鼠鎖定算是使用者造成的。 */
    private static final long USER_GRAB_WINDOW_NANOS = 500_000_000L;
    private static final String COMMENT = "ABMPT-AdvancedDummy background mode options (used only when backgroundMode=true "
            + "in config.properties). sound: ALWAYS, UNFOCUSED or OFF.";

    private static volatile boolean enabled = true;
    private static volatile Options options = Options.DEFAULT;
    private static volatile long lastUserInputNanos;
    private static Path file;

    private BackgroundMode() {}

    public static boolean enabled() {
        return enabled;
    }

    public static void set(boolean value) {
        enabled = value;
    }

    public static Options options() {
        return options;
    }

    public static boolean pauseBlocked() {
        return enabled && options.noPause();
    }

    /** 是否把音量設為 0。focused 是遊戲視窗目前是否有焦點。 */
    public static boolean muted(boolean focused) {
        if (!enabled) return false;
        return switch (options.sound()) {
            case ALWAYS -> true;
            case UNFOCUSED -> !focused;
            case OFF -> false;
        };
    }

    public static boolean toastsHidden() {
        return enabled && options.hideToasts();
    }

    /** 是否擋掉這次滑鼠鎖定：使用者剛按過按鍵或滑鼠時放行。 */
    public static boolean grabBlocked() {
        if (!enabled || !options.noAutoGrab()) return false;
        return System.nanoTime() - lastUserInputNanos > USER_GRAB_WINDOW_NANOS;
    }

    /** 使用者真的按下按鍵或滑鼠（由輸入處理的 mixin 呼叫）。 */
    public static void userInput() {
        lastUserInputNanos = System.nanoTime();
    }

    /** 讀取各項設定；檔案不存在時寫入預設值。 */
    public static void load(Path dir) {
        file = dir.resolve("background.properties");
        Properties props = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    props.load(r);
                }
            }
        } catch (IOException ignored) {
            // 讀不到就用預設值
        }
        Options d = Options.DEFAULT;
        Sound sound = d.sound();
        try {
            String s = props.getProperty("sound");
            if (s != null) sound = Sound.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            // 用預設值
        }
        options = new Options(bool(props, "noPause", d.noPause()), sound,
                bool(props, "hideToasts", d.hideToasts()), bool(props, "noAutoGrab", d.noAutoGrab()));
        if (!Files.exists(file)) {
            try {
                save(options);
            } catch (IOException ignored) {
                // 下次再寫
            }
        }
    }

    public static void save(Options o) throws IOException {
        if (file == null) throw new IOException("background options not loaded");
        Files.createDirectories(file.getParent());
        Properties props = new Properties();
        props.setProperty("noPause", Boolean.toString(o.noPause()));
        props.setProperty("sound", o.sound().name());
        props.setProperty("hideToasts", Boolean.toString(o.hideToasts()));
        props.setProperty("noAutoGrab", Boolean.toString(o.noAutoGrab()));
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            props.store(w, COMMENT);
        }
        options = o;
    }

    private static boolean bool(Properties props, String key, boolean fallback) {
        String v = props.getProperty(key);
        if (v == null) return fallback;
        return !"false".equalsIgnoreCase(v.trim());
    }
}
