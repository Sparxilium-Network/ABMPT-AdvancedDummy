// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

/**
 * 伺服器送來的音效與粒子（最多 1000 筆）。和訊息紀錄分開，因為粒子可能很頻繁。
 * 只記伺服器送的，不含客戶端自己產生的（腳步聲、環境音）。
 */
public final class EffectLog {
    public static final EffectLog INSTANCE = new EffectLog();
    private static final int MAX = 1000;

    /** @param entityId 音效跟著的實體，沒有時為 -1 */
    public record Entry(long id, Instant time, String type, String name, String detail, double x, double y, double z, int entityId) {}

    private final Deque<Entry> entries = new ArrayDeque<>();
    private long nextId = 1;

    public synchronized void add(String type, String name, String detail, double x, double y, double z, int entityId) {
        entries.addLast(new Entry(nextId++, Instant.now(), type, name, detail, x, y, z, entityId));
        while (entries.size() > MAX) entries.removeFirst();
        notifyAll();
    }

    public synchronized long lastId() {
        return nextId - 1;
    }

    public synchronized List<Entry> since(long sinceId, Predicate<Entry> filter) {
        List<Entry> r = new ArrayList<>();
        for (Entry e : entries) if (e.id > sinceId && filter.test(e)) r.add(e);
        return r;
    }

    /** 等到有符合的紀錄或逾時，回傳符合的紀錄（可能是空的）。 */
    public synchronized List<Entry> await(long sinceId, Predicate<Entry> filter, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            List<Entry> r = since(sinceId, filter);
            long left = deadline - System.currentTimeMillis();
            if (!r.isEmpty() || left <= 0) return r;
            wait(left);
        }
    }
}
