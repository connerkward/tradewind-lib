// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.streams;

import io.github.connerkward.tradewindlib.KeepBand;
import io.github.connerkward.tradewindlib.KeepGround;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StreamsKeepBandTest {
    /** keep = chunks x 0..9, z 0..9 */
    static List<Long> square() {
        List<Long> k = new ArrayList<>();
        for (int x = 0; x < 10; x++) for (int z = 0; z < 10; z++) k.add(KeepGround.key(x, z));
        return k;
    }

    @Test void bandIsChebyshevDistanceToTheKeep() {
        KeepBand b = KeepBand.build(square(), 8);
        assertTrue(b.near(5, 5), "kept chunk");
        assertTrue(b.near(17, 5), "8 east of the keep edge");
        assertFalse(b.near(18, 5), "9 east");
        assertTrue(b.near(-8, -8), "8 diagonal");
        assertFalse(b.near(-9, -8));
        assertFalse(b.near(-8, 18), "9 south");
        assertFalse(b.near(500, 500));
    }

    @Test void bandWidthZeroIsTheKeepItself() {
        KeepBand b = KeepBand.build(square(), 0);
        assertTrue(b.near(0, 0));
        assertFalse(b.near(10, 0));
        assertNull(KeepBand.build(square(), -1));
        assertNull(KeepBand.build(List.of(), 8));
    }

    @Test void bandMatchesBruteForce() {
        List<Long> keep = List.of(KeepGround.key(0, 0), KeepGround.key(20, -7), KeepGround.key(-13, 4), KeepGround.key(3, 30));
        KeepBand b = KeepBand.build(keep, 5);
        for (int x = -30; x <= 40; x++) for (int z = -30; z <= 50; z++) {
            boolean want = false;
            for (long k : keep) want |= Math.max(Math.abs(x - (int) (k >> 32)), Math.abs(z - (int) k)) <= 5;
            assertEquals(want, b.near(x, z), x + "," + z);
        }
    }

    @Test void onlyStreamsFeaturesInTheBandAreSkipped() {
        KeepBand b = KeepBand.build(square(), 8);
        // the gen8 case in miniature: a stream feature 2 chunks off the keep (blended ground) is skipped, 9 chunks off it is placed
        assertTrue(StreamsKeepBand.skip(b, "streamsreflowing", 12 * 16 + 3, 4 * 16));
        assertFalse(StreamsKeepBand.skip(b, "streamsreflowing", 19 * 16, 4 * 16));
        assertFalse(StreamsKeepBand.skip(b, "minecraft", 12 * 16, 4 * 16), "other features are untouched");
        assertFalse(StreamsKeepBand.skip(b, "wythers", 12 * 16, 4 * 16), "Navigable Rivers / WWOO untouched");
        assertFalse(StreamsKeepBand.skip(null, "streamsreflowing", 12 * 16, 4 * 16), "no keep = off");
    }

    @Test void runtimeRuleIsOffWithoutKeepOrOutsideOverworldOrAtWidthZero() {
        KeepGround g = new KeepGround();
        short[] a = new short[256];
        for (long k : square()) g.put((int) (k >> 32), (int) k, a, a, a);
        KeepGround.setCurrent(g);
        try {
            assertTrue(StreamsKeepBand.skip("streamsreflowing", true, 12 * 16, 4 * 16, 8));
            assertFalse(StreamsKeepBand.skip("streamsreflowing", false, 12 * 16, 4 * 16, 8), "nether/end");
            assertFalse(StreamsKeepBand.skip("streamsreflowing", true, 12 * 16, 4 * 16, 0), "config 0 = off");
            assertFalse(StreamsKeepBand.skip("streamsreflowing", true, 12 * 16, 4 * 16, 1), "width 1: 2 chunks off is outside");
        } finally { KeepGround.setCurrent(null); }
        assertFalse(StreamsKeepBand.skip("streamsreflowing", true, 12 * 16, 4 * 16, 8), "no keep table in the world");
    }

    @Test void bandedPlanHasNoChannelOrFallInTheBand() {
        StreamsPlan.Cell c = new StreamsPlan.Cell(90, 2, 1, 0);
        Falls.Fall f = new Falls.Fall(200, 60, 210, 60, 100, 90, 10, 10, 2);
        StreamsPlan raw = new StreamsPlan() {
            public boolean ready(int a, int b, int x, int d) { return true; }
            public boolean waterWithin(int a, int b, int x, int d, int p, int y) { return true; }
            public List<Falls.Fall> falls(int a, int b, int x, int d) { return List.of(f); }
            public Cell cell(int x, int z) { return c; }
            public String name() { return "t"; }
        };
        KeepBand b = KeepBand.build(square(), 8);
        StreamsPlan p = new KeepBanded(raw, () -> b);
        assertNull(p.cell(12 * 16, 4 * 16), "in the band");
        assertSame(c, p.cell(19 * 16, 4 * 16));
        assertTrue(p.falls(0, 0, 999, 999).isEmpty(), "lip at chunk 12 is in the band");
        assertTrue(p.waterWithin(0, 0, 1, 1, 0, 0), "veto answers pass through");
        assertSame(c, new KeepBanded(raw, () -> null).cell(12 * 16, 4 * 16), "rule off");
    }
}
