// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.streams;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class StreamsSupportTest {
    /** One column as gen8 16,-123 had it before Streams: building floor y59, room air y60-62, building layer y63. 'F' floor, '.' air, 'B' building, '~' water. */
    static char[] city() { char[] c = new char[70]; java.util.Arrays.fill(c, '.'); c[59] = 'F'; c[63] = 'B'; return c; }

    /** Applies Streams' writes through the rule (as the mixin does) and returns the column. */
    static char[] write(char[] c, boolean streams, int... ys) {
        for (int y : ys) if (!StreamsSupport.drop(streams, true, c[y - 1] == '.')) c[y] = '~';
        return c;
    }

    static boolean floating(char[] c) {
        for (int y = 1; y < c.length; y++) if (c[y] == '~' && c[y - 1] == '.') return true;
        return false;
    }

    @Test void streamOverCityRoomKeepsTheBuildingLayer() {
        char[] c = write(city(), true, 63);
        assertEquals('B', c[63], "the building layer stays");
        assertFalse(floating(c));
    }

    @Test void withoutTheRuleTheWaterFloats() {
        char[] c = write(city(), false, 63);   // what gen8 got
        assertEquals('~', c[63]);
        assertTrue(floating(c));
    }

    @Test void streamOnGroundIsWritten() {
        char[] c = city(); c[62] = 'D';   // solid bed under the water level
        write(c, true, 63);
        assertEquals('~', c[63]);
    }

    @Test void bottomUpFillOfAPitIsWritten() {
        char[] c = city();   // a plunge pool filled from the floor up rests on itself at every step
        write(c, true, 60, 61, 62);
        assertEquals("~~~", new String(c, 60, 3));
        assertFalse(floating(c));
    }

    @Test void onlyStreamsWritesAndOnlyWater() {
        assertFalse(StreamsSupport.drop(false, true, true), "other features are untouched");
        assertFalse(StreamsSupport.drop(true, false, true), "air and banks are untouched");
        assertFalse(StreamsSupport.drop(true, true, false));
        assertTrue(StreamsSupport.drop(true, true, true));
    }

    @Test void nestedFeatureIsNotCovered() {
        Object level = new Object();
        StreamsSupport.enter(level, true);
        assertTrue(StreamsSupport.active(level));
        StreamsSupport.enter(level, false);          // a tree placed by the Streams feature
        assertFalse(StreamsSupport.active(level));
        StreamsSupport.exit();
        assertTrue(StreamsSupport.active(level));
        assertFalse(StreamsSupport.active(new Object()), "another chunk's region is not covered");
        StreamsSupport.exit();
        assertFalse(StreamsSupport.active(level));
    }
}
