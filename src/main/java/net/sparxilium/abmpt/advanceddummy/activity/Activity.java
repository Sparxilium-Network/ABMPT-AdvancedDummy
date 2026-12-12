// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.activity;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;

/**
 * 記錄 MCP 工具呼叫，給右上角動作紀錄、聊天欄說明與輸入鎖定使用。
 * 不依賴 Minecraft，可以單獨做單元測試；聊天欄說明由 {@link #setAnnouncer} 交給遊戲端送出。
 */
public final class Activity {
    public static final int MAX_ENTRIES = 5;
    public static final long FADE_MS = 10_000;
    public static final long LOCK_MS = 15_000;

    /** 只讀取狀態、不改變遊戲的工具（聊天欄說明選「只有動作」時不說明）。 */
    static final Set<String> READ_ONLY = Set.of("bot-status", "block-info", "find-blocks", "get-hud", "get-screen", "get-window", "job-status",
            "list-entities", "list-inventory", "read-book", "read-chat", "read-effects", "scan-area", "screenshot", "wait-for-message", "world-time");

    /** 不顯示的參數：相容用、格式、連線位址（可能是內部 IP）、游標與逾時。 */
    private static final Set<String> HIDDEN_ARGS = Set.of("bot", "format", "host", "port", "sinceId", "timeout", "timeoutMs");

    private static final int MAX_VALUE = 24;
    private static final int MAX_TEXT = 64;
    private static final long SAME_TEXT_MS = 3_000;
    private static final long MIN_SERVER_INTERVAL_MS = 1_000;

    public record Entry(long timeMs, String text) {}

    /** 聊天欄說明：text 是要說的內容，toServer 表示送到伺服器（否則只顯示在自己的聊天欄）。 */
    public interface Announcer {
        void announce(String text, boolean toServer);
    }

    private static final Deque<Entry> entries = new ConcurrentLinkedDeque<>();
    private static volatile long lastCallNanos;
    private static volatile boolean everCalled;
    private static volatile boolean released;
    private static volatile boolean mcpMode;
    private static volatile Announcer announcer;
    private static volatile boolean jobRunning;
    private static volatile Runnable releaseListener;
    private static String lastAnnounced = "";
    private static long lastAnnouncedMs;
    private static long lastServerMs;

    private Activity() {}

    public static void setAnnouncer(Announcer a) {
        announcer = a;
    }

    /** MCP 收到工具呼叫時（在執行工具之前）呼叫。可以從任何執行緒呼叫。 */
    public static void onToolCall(String tool, JsonObject args) {
        String text = describe(tool, args);
        long now = System.currentTimeMillis();
        entries.addLast(new Entry(now, text));
        while (entries.size() > MAX_ENTRIES) entries.pollFirst();
        lastCallNanos = System.nanoTime();
        everCalled = true;
        released = false;
        announce(tool, text, now);
    }

    private static synchronized void announce(String tool, String text, long now) {
        ActivityConfig.Values cfg = ActivityConfig.get();
        Announcer a = announcer;
        if (a == null || cfg.chatTarget() == ActivityConfig.ChatTarget.OFF) return;
        if (cfg.chatScope() == ActivityConfig.ChatScope.ACTIONS && READ_ONLY.contains(tool)) return;
        boolean toServer = cfg.chatTarget() == ActivityConfig.ChatTarget.SERVER;
        // 送到伺服器時：send-chat 本身就是聊天，不再重複；限制頻率避免觸發防洗頻
        if (toServer && tool.equals("send-chat")) return;
        if (text.equals(lastAnnounced) && now - lastAnnouncedMs < SAME_TEXT_MS) return;
        if (toServer && now - lastServerMs < MIN_SERVER_INTERVAL_MS) return;
        lastAnnounced = text;
        lastAnnouncedMs = now;
        if (toServer) lastServerMs = now;
        a.announce("[AI] " + text, toServer);
    }

    /** 工具是否只讀取狀態、不改變遊戲。 */
    public static boolean readOnly(String tool) {
        return READ_ONLY.contains(tool);
    }

    /**
     * 背景工作開始：工作期間一直算在 MCP 使用中（自動鎖定不會逾時解除）。使用者按切換鍵解除鎖定或退出 MCP 模式時，
     * 會呼叫 onRelease（停止工作，把控制權還給使用者）。
     */
    public static void jobStarted(Runnable onRelease) {
        releaseListener = onRelease;
        lastCallNanos = System.nanoTime();
        everCalled = true;
        released = false;
        jobRunning = true;
    }

    /** 背景工作結束：之後照一般的工具呼叫計算，15 秒後自動解除鎖定。 */
    public static void jobEnded() {
        jobRunning = false;
        releaseListener = null;
        lastCallNanos = System.nanoTime();
    }

    public static boolean jobRunning() {
        return jobRunning;
    }

    private static void notifyRelease() {
        Runnable r = releaseListener;
        if (jobRunning && r != null) r.run();
    }

    /** 最近的紀錄，舊的在前。 */
    public static List<Entry> recent() {
        return new ArrayList<>(entries);
    }

    /** 是否正在鎖定使用者輸入：在 MCP 模式中，或（自動模式）最近 15 秒內有 MCP 呼叫且使用者還沒解除。 */
    public static boolean locked() {
        ActivityConfig.LockMode mode = ActivityConfig.get().lockMode();
        if (mode == ActivityConfig.LockMode.OFF) return false;
        return mcpMode || (mode == ActivityConfig.LockMode.AUTO && autoLocked());
    }

    /** 是否在手動進入的 MCP 模式中（鎖定設定關閉時一律不是）。 */
    public static boolean inMcpMode() {
        return mcpMode && ActivityConfig.get().lockMode() != ActivityConfig.LockMode.OFF;
    }

    private static boolean autoLocked() {
        if (!everCalled || released) return false;
        if (jobRunning) return true;
        return System.nanoTime() - lastCallNanos < TimeUnit.MILLISECONDS.toNanos(LOCK_MS);
    }

    /**
     * 使用者按切換鍵：在 MCP 模式中就退出；自動鎖定中就解除到下一次 MCP 呼叫；否則進入 MCP 模式。
     * 鎖定設定關閉時不做任何事並回傳 false（按鍵照常交給遊戲）。
     */
    public static boolean toggleKey() {
        ActivityConfig.LockMode mode = ActivityConfig.get().lockMode();
        if (mode == ActivityConfig.LockMode.OFF) return false;
        if (mcpMode) {
            mcpMode = false;
            released = true;
            notifyRelease();
        } else if (mode == ActivityConfig.LockMode.AUTO && autoLocked()) {
            released = true;
            notifyRelease();
        } else {
            mcpMode = true;
        }
        return true;
    }

    /** 自動鎖定剩幾秒解除（MCP 模式或沒有自動鎖定時是 0）。 */
    public static int lockSecondsLeft() {
        if (mcpMode || ActivityConfig.get().lockMode() != ActivityConfig.LockMode.AUTO || !autoLocked()) return 0;
        if (jobRunning) return (int) (LOCK_MS / 1000);
        long left = TimeUnit.MILLISECONDS.toNanos(LOCK_MS) - (System.nanoTime() - lastCallNanos);
        return (int) Math.max(1, (left + 999_999_999L) / 1_000_000_000L);
    }

    /** 工具名稱加上重點參數，例如 {@code click-window slot=3}。值與整行都會截斷。 */
    public static String describe(String tool, JsonObject args) {
        StringBuilder sb = new StringBuilder(tool);
        if (args != null) {
            for (Map.Entry<String, JsonElement> e : args.entrySet()) {
                if (HIDDEN_ARGS.contains(e.getKey())) continue;
                String v = value(e.getValue());
                if (v == null) continue;
                sb.append(' ').append(e.getKey()).append('=').append(v);
                if (sb.length() >= MAX_TEXT) break;
            }
        }
        return clean(cut(sb.toString(), MAX_TEXT));
    }

    private static String value(JsonElement e) {
        if (e == null || e.isJsonNull()) return null;
        if (e.isJsonPrimitive()) return cut(e.getAsString(), MAX_VALUE);
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            List<String> parts = new ArrayList<>();
            for (Iterator<JsonElement> it = a.iterator(); it.hasNext(); ) {
                JsonElement x = it.next();
                parts.add(x.isJsonPrimitive() ? x.getAsString() : "…");
            }
            return cut(String.join(",", parts), MAX_VALUE);
        }
        return "{…}";
    }

    private static String cut(String s, int max) {
        s = s.replace('\n', ' ').replace('\r', ' ');
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    /** 去掉格式碼與控制字元，避免影響聊天顯示。 */
    private static String clean(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§' || Character.isISOControl(c)) continue;
            sb.append(c);
        }
        return sb.toString();
    }

    /** 測試用：清除狀態。 */
    static synchronized void reset() {
        entries.clear();
        everCalled = false;
        released = false;
        mcpMode = false;
        lastAnnounced = "";
        lastAnnouncedMs = 0;
        lastServerMs = 0;
        announcer = null;
        jobRunning = false;
        releaseListener = null;
    }
}
