// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HttpGuardTest {
    private final HttpGuard guard = new HttpGuard("0123456789abcdef0123", 3410);

    @Test
    void token() {
        assertTrue(guard.tokenOk("Bearer 0123456789abcdef0123"));
        assertTrue(guard.tokenOk("bearer 0123456789abcdef0123"));
        assertFalse(guard.tokenOk("Bearer 0123456789abcdef012"));
        assertFalse(guard.tokenOk("0123456789abcdef0123"));
        assertFalse(guard.tokenOk(null));
    }

    @Test
    void rejectsShortToken() {
        assertThrows(IllegalArgumentException.class, () -> new HttpGuard("short", 1));
    }

    @Test
    void hostMustBeLocalWithPort() {
        assertTrue(guard.hostOk("127.0.0.1:3410"));
        assertTrue(guard.hostOk("localhost:3410"));
        assertFalse(guard.hostOk("evil.example:3410"));
        assertFalse(guard.hostOk("127.0.0.1:80"));
        assertFalse(guard.hostOk(null));
    }

    @Test
    void originMustBeLocalWhenPresent() {
        assertTrue(guard.originOk(null));
        assertTrue(guard.originOk("http://localhost:3410"));
        assertTrue(guard.originOk("http://127.0.0.1"));
        assertFalse(guard.originOk("https://evil.example"));
        assertFalse(guard.originOk("null"));
    }

    // 文件用的位址（RFC 5737），不會是這台電腦的網卡位址
    private final HttpGuard lan = new HttpGuard("0123456789abcdef0123", 3410, HttpGuard.parseIp("203.0.113.20"),
            HttpGuard.parseAllowed("198.51.100.7, 192.0.2.0/24"));

    @Test
    void loopbackGuardOnlyAllowsThisComputer() {
        assertTrue(guard.clientOk(HttpGuard.parseIp("127.0.0.1")));
        assertTrue(guard.clientOk(HttpGuard.parseIp("::1")));
        assertFalse(guard.clientOk(HttpGuard.parseIp("198.51.100.7")));
        assertFalse(guard.clientOk(null));
        assertTrue(guard.loopbackOnly());
    }

    @Test
    void allowedClients() {
        assertFalse(lan.loopbackOnly());
        assertTrue(lan.clientOk(HttpGuard.parseIp("127.0.0.1")));
        assertTrue(lan.clientOk(HttpGuard.parseIp("203.0.113.20")), "the bound address itself is this computer");
        assertTrue(lan.clientOk(HttpGuard.parseIp("198.51.100.7")));
        assertFalse(lan.clientOk(HttpGuard.parseIp("198.51.100.8")));
        assertTrue(lan.clientOk(HttpGuard.parseIp("192.0.2.1")));
        assertTrue(lan.clientOk(HttpGuard.parseIp("192.0.2.254")));
        assertFalse(lan.clientOk(HttpGuard.parseIp("192.0.3.1")));
        assertFalse(lan.clientOk(HttpGuard.parseIp("2001:db8::1")));
    }

    @Test
    void lanHostAcceptsIpLiteralsButNotNames() {
        assertTrue(lan.hostOk("203.0.113.20:3410"));
        assertTrue(lan.hostOk("127.0.0.1:3410"));
        assertTrue(lan.hostOk("[2001:db8::1]:3410"));
        assertFalse(lan.hostOk("203.0.113.20:80"));
        assertFalse(lan.hostOk("evil.example:3410"), "DNS rebinding uses a host name");
        assertFalse(lan.hostOk("1.2.3.4.evil.example:3410"));
        assertTrue(lan.originOk("http://203.0.113.20:3410"));
        assertFalse(lan.originOk("https://evil.example"));
        assertFalse(guard.hostOk("203.0.113.20:3410"), "a loopback-only server keeps the strict check");
    }

    @Test
    void parsing() {
        assertEquals(0, HttpGuard.parseAllowed("").size());
        assertEquals(3, HttpGuard.parseAllowed("10.0.0.1,  10.0.0.0/8 fd00::/8").size());
        assertThrows(IllegalArgumentException.class, () -> HttpGuard.parseIp("localhost"));
        assertThrows(IllegalArgumentException.class, () -> HttpGuard.parseIp("example.com"));
        assertThrows(IllegalArgumentException.class, () -> HttpGuard.parseIp("300.1.1.1"));
        assertThrows(IllegalArgumentException.class, () -> HttpGuard.parseAllowed("10.0.0.0/33"));
        assertThrows(IllegalArgumentException.class, () -> HttpGuard.parseAllowed("10.0.0.0/x"));
        assertTrue(HttpGuard.parseIp("0.0.0.0").isAnyLocalAddress());
        assertTrue(HttpGuard.parseIp("[::1]").isLoopbackAddress());
    }
}
