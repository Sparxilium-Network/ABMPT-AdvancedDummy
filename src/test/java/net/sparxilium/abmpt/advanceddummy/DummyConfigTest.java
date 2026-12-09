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
}
