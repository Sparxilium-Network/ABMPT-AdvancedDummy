// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import com.google.gson.JsonElement;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 有容量上限的訊息紀錄，語意與 TestDummy 的 MessageLog 相同：遞增 id 當游標、
 * 有 sinceId 時由舊到新、沒有時取最新幾筆、waitFor 等待符合的訊息。執行緒安全。
 */
public final class MessageLog {
    public static final List<String> TYPES = List.of("chat", "system", "actionbar", "title", "subtitle", "event");

    /**
     * {@code buttons} 是訊息中按鈕的說明行（見 {@link Texts#describe}），沒有時為空清單。
     * {@code component} 是遊戲收到的原始 Component（tagged 格式與 click-chat 用；測試時可為 null）。
     */
    public record Entry(long id, Instant time, String type, String text, String sender, JsonElement json, List<String> buttons, Object component) {}

    public record Filter(Long sinceId, Set<String> types, Pattern pattern) {
        boolean test(Entry e) {
            if (sinceId != null && e.id() <= sinceId) return false;
            if (types != null && !types.contains(e.type())) return false;
            return pattern == null || pattern.matcher(e.text()).find();
        }
    }

    public record Query(List<Entry> entries, long lastId, boolean truncated) {}

    private record Waiter(Filter filter, CompletableFuture<Entry> future) {}

    private final int capacity;
    private final Deque<Entry> entries = new ArrayDeque<>();
    private final Set<Waiter> waiters = new HashSet<>();
    private long nextId = 1;

    public MessageLog(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be >= 1");
        this.capacity = capacity;
    }

    public synchronized long lastId() {
        return nextId - 1;
    }

    public Entry add(String type, String text, String sender, JsonElement json, List<String> buttons) {
        return add(type, text, sender, json, buttons, null);
    }

    public Entry add(String type, String text, String sender, JsonElement json, List<String> buttons, Object component) {
        List<Waiter> done = new ArrayList<>();
        Entry e;
        synchronized (this) {
            e = new Entry(nextId++, Instant.now(), type, text, sender, json, buttons == null ? List.of() : List.copyOf(buttons), component);
            entries.addLast(e);
            while (entries.size() > capacity) entries.removeFirst();
            for (Waiter w : waiters) if (w.filter.test(e)) done.add(w);
            done.forEach(waiters::remove);
        }
        for (Waiter w : done) w.future.complete(e);
        return e;
    }

    /** 指定 id 的訊息；不在紀錄中（id 錯誤或已被移除）時回傳 null。 */
    public synchronized Entry get(long id) {
        for (Entry e : entries) if (e.id() == id) return e;
        return null;
    }

    public synchronized Query query(Filter f, int limit) {
        List<Entry> all = entries.stream().filter(f::test).toList();
        boolean truncated = all.size() > limit;
        List<Entry> r = f.sinceId() != null
                ? all.subList(0, Math.min(limit, all.size()))
                : all.subList(Math.max(0, all.size() - limit), all.size());
        return new Query(List.copyOf(r), lastId(), truncated);
    }

    /** 回傳第一則符合的訊息（含已在紀錄中的），逾時回傳 {@code null}。 */
    public Entry waitFor(Filter f, long timeoutMs) throws InterruptedException {
        CompletableFuture<Entry> fut = new CompletableFuture<>();
        Waiter w = new Waiter(f, fut);
        synchronized (this) {
            for (Entry e : entries) {
                if (f.test(e)) return e;
            }
            waiters.add(w);
        }
        try {
            return fut.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            return null;
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(e);
        } finally {
            synchronized (this) {
                waiters.remove(w);
            }
        }
    }
}
