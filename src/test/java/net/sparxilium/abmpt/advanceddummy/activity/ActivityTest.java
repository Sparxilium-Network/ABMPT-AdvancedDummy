// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.activity;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActivityTest {
    @BeforeEach
    void reset() {
        Activity.reset();
    }

    @Test
    void describeHidesConnectionAndCompatArgs() {
        String d = Activity.describe("connect", JsonParser.parseString("{\"host\":\"server.example\",\"port\":25565,\"bot\":\"x\"}").getAsJsonObject());
        assertEquals("connect", d);
        d = Activity.describe("click-window", JsonParser.parseString("{\"slot\":3,\"button\":\"left\"}").getAsJsonObject());
        assertEquals("click-window slot=3 button=left", d);
    }

    @Test
    void describeTruncatesAndStripsFormatting() {
        String d = Activity.describe("send-chat", JsonParser.parseString("{\"message\":\"§cabcdefghijklmnopqrstuvwxyz0123456789\"}").getAsJsonObject());
        assertTrue(d.length() <= 64, d);
        assertFalse(d.contains("§"), d);
        assertTrue(d.endsWith("…"), d);
    }

    @Test
    void keepsLastFiveEntries() {
        for (int i = 0; i < 7; i++) Activity.onToolCall("look", JsonParser.parseString("{\"yaw\":" + i + "}").getAsJsonObject());
        List<Activity.Entry> r = Activity.recent();
        assertEquals(5, r.size());
        assertEquals("look yaw=6", r.get(4).text());
    }

    @Test
    void manualModeLocksOnlyAfterToggleKey() {
        // 預設是手動：MCP 動作不會自己鎖定
        Activity.onToolCall("look", JsonParser.parseString("{}").getAsJsonObject());
        assertFalse(Activity.locked());
        assertTrue(Activity.toggleKey());
        assertTrue(Activity.locked());
        assertTrue(Activity.inMcpMode());
        assertTrue(Activity.toggleKey());
        assertFalse(Activity.locked());
    }

    @Test
    void announcementsAreOffByDefault() {
        List<String> said = new ArrayList<>();
        Activity.setAnnouncer((text, toServer) -> said.add(text));
        Activity.onToolCall("use-item", JsonParser.parseString("{}").getAsJsonObject());
        assertTrue(said.isEmpty());
    }

    @Test
    void leavingMcpModeStopsTheBackgroundJob() {
        List<String> stopped = new ArrayList<>();
        assertTrue(Activity.toggleKey()); // 進入 MCP 模式
        Activity.jobStarted(() -> stopped.add("stop"));
        assertTrue(Activity.jobRunning());
        assertTrue(Activity.locked());
        assertTrue(Activity.toggleKey()); // 使用者退出 MCP 模式
        assertEquals(List.of("stop"), stopped);
        assertFalse(Activity.locked());
        Activity.jobEnded();
        assertFalse(Activity.jobRunning());
    }

    @Test
    void readOnlyToolsAreKnown() {
        assertTrue(Activity.readOnly("job-status"));
        assertTrue(Activity.readOnly("read-chat"));
        assertFalse(Activity.readOnly("batch-dig"));
    }
}
