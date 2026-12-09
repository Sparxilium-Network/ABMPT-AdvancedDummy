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
}
