package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.io.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class KeepBufferTest {
    static short[] fill(int v) { short[] a = new short[256]; java.util.Arrays.fill(a, (short) v); return a; }
    /** One kept chunk at (10, 10) = blocks 160..175. */
    static KeepGround g() {
        KeepGround g = new KeepGround();
        g.put(10, 10, fill(70), fill(40), fill(63));
        return g;
    }

    @Test void tableRoundTrip() throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        g().write(o);
        KeepGround r = KeepGround.read(new ByteArrayInputStream(o.toByteArray()));
        assertEquals(1, r.size());
        assertTrue(r.isKeptBlock(165, 170));
        assertEquals(70, r.surface(165, 170));
        assertEquals(40, r.floor(165, 170));
        assertTrue(r.wet(165, 170));
    }

    @Test void bufferVeto() {
        KeepGround g = g();
        // box 100 blocks west of the kept chunk: chunks 3..4 vs kept chunk 10: gap of 5 chunks
        assertFalse(KeepBuffer.veto(g, 48, 160, 79, 175, 4, null, "x:v"));   // box chunks 3..4, 10 is 6 away
        assertTrue(KeepBuffer.veto(g, 80, 160, 111, 175, 4, null, "x:v"));  // box chunks 5..6, 10 is 4 away
        assertFalse(KeepBuffer.veto(g, 80, 160, 111, 175, 3, null, "x:v"));
        assertTrue(KeepBuffer.veto(g, 160, 160, 175, 175, 0, null, "x:v"));  // direct overlap
        assertFalse(KeepBuffer.veto(g, 0, 0, 10, 10, -1, null, "x:v"));      // off
        assertFalse(KeepBuffer.veto(null, 160, 160, 175, 175, 4, null, "x:v")); // no table
    }

    @Test void exceptionRegex() {
        Pattern p = Pattern.compile("^special:");
        assertFalse(KeepBuffer.veto(g(), 160, 160, 175, 175, 4, p, "special:town"));
        assertTrue(KeepBuffer.veto(g(), 160, 160, 175, 175, 4, p, "other:town"));
    }

    /** MM-D556 Q273 A: a port town may face kept water; the town keeps its own pieces clear, the veto only refuses a box centred in a kept chunk. */
    @Test void portTownFacesKeptWater() {
        KeepGround g = g();   // kept chunk 10,10 = blocks 160..175
        assertTrue(KeepBuffer.veto(g, 100, 160, 150, 175, 4, null, "tradewind_harbor_villages:port_town"), "the plain buffer refuses a town 10 blocks off");
        assertFalse(KeepBuffer.facingVeto(g, 100, 160, 150, 175), "facing: 10 blocks off the kept chunk is allowed");
        assertFalse(KeepBuffer.facingVeto(g, 100, 100, 200, 158), "a hull reaching round the kept chunk (no piece in it) is allowed");
        assertTrue(KeepBuffer.facingVeto(g, 150, 150, 180, 180), "centred in the kept chunk");
        assertTrue(KeepBuffer.PORT_TOWNS.matcher("tradewind_harbor_villages:port_town").find());
        assertFalse(KeepBuffer.PORT_TOWNS.matcher("tradewind_canal_villages:canal_town").find());
    }

    /** 0.7.18: a mod (ports) turns the facing rule on for port towns through TradewindLib.setKeepFacing; off by default and while its switch is off. */
    @Test void keepFacingHookFollowsItsSwitch() {
        String id = "tradewind_harbor_villages:port_town";
        assertFalse(TradewindLib.keepFacing(id), "nothing registered: the plain buffer");
        boolean[] on = {false};
        TradewindLib.setKeepFacing(KeepBuffer.PORT_TOWNS, () -> on[0]);
        try {
            assertFalse(TradewindLib.keepFacing(id), "switch off");
            on[0] = true;
            assertTrue(TradewindLib.keepFacing(id), "switch on");
            assertFalse(TradewindLib.keepFacing("tradewind_canal_villages:canal_town"), "other structures unaffected");
        } finally { TradewindLib.setKeepFacing(null, () -> false); }
    }
}
