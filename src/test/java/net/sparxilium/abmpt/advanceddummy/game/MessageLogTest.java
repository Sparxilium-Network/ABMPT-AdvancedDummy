// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class MessageLogTest {
    @Test
    void capacityAndQueryOrder() {
        MessageLog log = new MessageLog(3);
        for (int i = 1; i <= 5; i++) log.add("system", "m" + i, null, null, null);
        assertEquals(5, log.lastId());
        var newest = log.query(new MessageLog.Filter(null, null, null), 2);
        assertEquals(java.util.List.of("m4", "m5"), newest.entries().stream().map(MessageLog.Entry::text).toList());
        assertTrue(newest.truncated());
        var since = log.query(new MessageLog.Filter(2L, null, null), 2);
        assertEquals(java.util.List.of("m3", "m4"), since.entries().stream().map(MessageLog.Entry::text).toList());
    }

    @Test
    void filterByTypeAndPattern() {
        MessageLog log = new MessageLog(10);
        log.add("chat", "hello world", "Bob", null, null);
        log.add("system", "Hello system", null, null, null);
        var q = log.query(new MessageLog.Filter(null, Set.of("system"), Pattern.compile("hello", Pattern.CASE_INSENSITIVE)), 10);
        assertEquals(1, q.entries().size());
        assertEquals("system", q.entries().getFirst().type());
    }

    @Test
    void waitForFutureAndExisting() throws Exception {
        MessageLog log = new MessageLog(10);
        log.add("system", "already", null, null, null);
        assertEquals("already", log.waitFor(new MessageLog.Filter(0L, null, Pattern.compile("already")), 10).text());
        assertNull(log.waitFor(new MessageLog.Filter(log.lastId(), null, Pattern.compile("later")), 50));

        Thread t = Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
            }
            log.add("system", "later", null, null, null);
        });
        assertEquals("later", log.waitFor(new MessageLog.Filter(log.lastId(), null, Pattern.compile("later")), 2000).text());
        t.join();
    }
}
