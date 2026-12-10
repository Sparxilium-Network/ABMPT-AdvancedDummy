// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DummyConfigTest {
    @Test
    void mcpIsOffByDefault(@TempDir Path dir) throws Exception {
        DummyConfig c = DummyConfig.load(dir);
        assertFalse(c.mcpEnabled());
        assertEquals(DummyConfig.DEFAULT_PORT, c.port());
        assertTrue(c.token().startsWith(DummyConfig.TOKEN_PREFIX));
        assertTrue(Files.readString(dir.resolve("config.properties")).contains("mcpEnabled=false"));
    }

    @Test
    void missingKeyAlsoMeansOff(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("config.properties"), "port=3411\n");
        assertFalse(DummyConfig.load(dir).mcpEnabled());
    }

    @Test
    void bindsToLoopbackByDefault(@TempDir Path dir) throws Exception {
        DummyConfig c = DummyConfig.load(dir);
        assertEquals("127.0.0.1", c.bindAddress());
        assertEquals("", c.allowedClients());
    }

    @Test
    void networkSettings(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("config.properties"), "bindAddress=192.168.1.20\nallowedClients=192.168.1.50 ,192.168.1.0/24\n");
        DummyConfig c = DummyConfig.load(dir);
        assertEquals("192.168.1.20", c.bindAddress());
        assertEquals("192.168.1.50, 192.168.1.0/24", c.allowedClients());
    }

    @Test
    void rejectsHostNamesAndBadNetworks(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("config.properties"), "bindAddress=example.com\n");
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () -> DummyConfig.load(dir));
        Files.writeString(dir.resolve("config.properties"), "allowedClients=10.0.0.0/40\n");
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () -> DummyConfig.load(dir));
    }
}
