package com.p2s.workbench;

import com.p2s.compat.P2SInputCompat;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class WbRegionsClipTest {

    @Test
    void pushClipConstrainsClickAndTooltipZonesToViewport() {
        WbUi.Regions regions = new WbUi.Regions();
        AtomicInteger scrolledClicks = new AtomicInteger();
        AtomicInteger stickyClicks = new AtomicInteger();

        regions.pushClip(100, 50, 200, 100);
        // Partially overlapping top (y=40..60) and bottom (y=140..180)
        regions.addClick(110, 40, 80, 20, scrolledClicks::incrementAndGet);
        regions.addClick(110, 140, 80, 40, scrolledClicks::incrementAndGet);
        regions.popClip();

        // Sticky button below the scroll viewport (y=156..176)
        regions.addClick(110, 156, 120, 20, stickyClicks::incrementAndGet);

        // Clicking inside clipped region triggers scrolledClicks
        assertTrue(regions.handleClick(120, 55, P2SInputCompat.MOUSE_LEFT));
        assertEquals(1, scrolledClicks.get());
        assertEquals(0, stickyClicks.get());

        // Clicking above viewport (in tab bar at y=45) must NOT trigger clipped region
        assertFalse(regions.handleClick(120, 45, P2SInputCompat.MOUSE_LEFT));
        assertEquals(1, scrolledClicks.get());

        // Clicking below viewport (on sticky Save button at y=160) hits stickyClicks, never scrolledClicks
        assertTrue(regions.handleClick(120, 160, P2SInputCompat.MOUSE_LEFT));
        assertEquals(1, scrolledClicks.get());
        assertEquals(1, stickyClicks.get());
    }
}
