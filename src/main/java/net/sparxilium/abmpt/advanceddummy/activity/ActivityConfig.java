// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.activity;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * AI 動作提示的設定：{@code config/abmpt-advanceddummy/activity.properties}。
 * 右上角動作紀錄、在聊天欄說明正在做什麼、MCP 操作時鎖定使用者輸入。設定畫面按「套用」時當場生效。
 */
public final class ActivityConfig {
    /** 右上角動作紀錄。 */
    public enum Hud { FADE, PINNED, OFF }

    /** 在聊天欄說明動作：關閉、只顯示在自己的聊天欄、送到伺服器（其他玩家看得到）。 */
    public enum ChatTarget { OFF, LOCAL, SERVER }

    /** 哪些工具要在聊天欄說明：只有會改變狀態的動作，或全部（包含讀取）。 */
    public enum ChatScope { ACTIONS, ALL }

    public record Values(Hud hud, ChatTarget chatTarget, ChatScope chatScope, boolean inputLock) {
        public static final Values DEFAULT = new Values(Hud.FADE, ChatTarget.OFF, ChatScope.ACTIONS, true);
    }

    private static final String COMMENT = "ABMPT-AdvancedDummy: AI activity HUD (FADE, PINNED, OFF), chat announcements "
            + "(chatTarget OFF, LOCAL, SERVER; chatScope ACTIONS, ALL) and input lock while MCP is active.";

    private static volatile Values current = Values.DEFAULT;
    private static Path file;

    private ActivityConfig() {}

    public static Values get() {
        return current;
    }

    /** 讀取設定檔；檔案不存在時寫入預設值。格式錯誤的項目用預設值。 */
    public static void load(Path dir) {
        file = dir.resolve("activity.properties");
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
        Values d = Values.DEFAULT;
        current = new Values(
                parse(Hud.class, props.getProperty("hud"), d.hud()),
                parse(ChatTarget.class, props.getProperty("chatTarget"), d.chatTarget()),
                parse(ChatScope.class, props.getProperty("chatScope"), d.chatScope()),
                !"false".equalsIgnoreCase(props.getProperty("inputLock", "true").trim()));
        if (!Files.exists(file)) {
            try {
                save(current);
            } catch (IOException ignored) {
                // 下次再寫
            }
        }
    }

    public static void save(Values v) throws IOException {
        if (file == null) throw new IOException("activity config not loaded");
        Files.createDirectories(file.getParent());
        Properties props = new Properties();
        props.setProperty("hud", v.hud().name());
        props.setProperty("chatTarget", v.chatTarget().name());
        props.setProperty("chatScope", v.chatScope().name());
        props.setProperty("inputLock", Boolean.toString(v.inputLock()));
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            props.store(w, COMMENT);
        }
        current = v;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, E fallback) {
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
