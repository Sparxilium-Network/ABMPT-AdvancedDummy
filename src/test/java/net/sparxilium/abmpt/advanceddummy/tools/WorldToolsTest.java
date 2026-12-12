// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldToolsTest {
    @Test
    void clockStartsAtSixInTheMorning() {
        assertEquals("06:00", WorldTools.clock(0));
        assertEquals("12:00", WorldTools.clock(6000));
        assertEquals("18:00", WorldTools.clock(12000));
        assertEquals("00:00", WorldTools.clock(18000));
        assertEquals("05:59", WorldTools.clock(23999));
    }

    @Test
    void spanShowsTicksAndRealTime() {
        assertEquals("200 ticks (about 10 s)", WorldTools.span(200, 20));
        assertEquals("2400 ticks (about 2 min 0 s)", WorldTools.span(2400, 20));
        assertEquals("100 ticks (about 10 s)", WorldTools.span(100, 10));
    }
}
