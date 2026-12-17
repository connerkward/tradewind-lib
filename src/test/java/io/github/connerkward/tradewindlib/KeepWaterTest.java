package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

/** MM-D533: villages within 8 chunks of kept water are vetoed (blended new chunks hide the water from getBaseHeight). */
class KeepWaterTest {
    static short[] fill(int v) { short[] a = new short[256]; java.util.Arrays.fill(a, (short) v); return a; }
    /** chunk (10,10) = open sea (floor 40, water 63); chunk (30,10) = dry land. */
    static KeepGround g() {
        KeepGround g = new KeepGround();
        g.put(10, 10, fill(63), fill(40), fill(63));
        g.put(30, 10, fill(70), fill(69), fill(KeepGround.NO_WATER));
        return g;
    }
    static String check(KeepGround g, int waterBuf, boolean floatChecked, boolean exempt, int cx, int cz) {
        return StartVeto.keepWaterProblem(g, true, 4, waterBuf, true, floatChecked, exempt, cx, cz, cx + 2, cz + 2);
    }

    @Test void wetChunkDetection() {
        assertTrue(g().isWetChunk(10, 10));
        assertFalse(g().isWetChunk(30, 10));
        assertFalse(g().isWetChunk(99, 99));
    }
    @Test void pondIsNotWater() {
        KeepGround g = new KeepGround();
        g.put(0, 0, fill(64), fill(62), fill(64));   // 2 deep
        assertFalse(g.isWetChunk(0, 0));
    }
    @Test void vetoWithinBufferOnly() {
        assertNotNull(check(g(), 8, true, false, 17, 10));      // box 17..19 is 7 chunks from the sea chunk
        assertNull(check(g(), 8, true, false, 19, 10));         // 9 chunks away
        assertNull(check(g(), 8, true, false, 28, 10), "next to dry kept land only: no rule");
    }
    @Test void offSwitchesAndExemptions() {
        assertNull(check(g(), 0, true, false, 12, 10), "buffer 0 = off");
        assertNull(check(g(), 8, false, false, 12, 10), "not float-checked (e.g. a bridge on terrain)");
        assertNull(check(g(), 8, true, true, 12, 10), "exempt id");
        assertNull(StartVeto.keepWaterProblem(g(), false, 4, 8, true, true, false, 12, 10, 14, 12), "not the overworld");
        assertNull(StartVeto.keepWaterProblem(g(), true, -1, 8, true, true, false, 12, 10, 14, 12), "keep area off");
        assertEquals("keep water", StartVeto.rule(check(g(), 8, true, false, 12, 10)));
    }
}
