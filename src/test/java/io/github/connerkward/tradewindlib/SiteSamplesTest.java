package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Canal-town / bridge site test: the biome half reads no height, the fine half at most Site.FINE_MAX columns, both deterministic. */
class SiteSamplesTest {
    static final int SEA = 63;
    /** A river 20 wide along X centred on z = 0 (biome and water), flat land at SEA+2 beside it. */
    static final Site.Biomes BIOMES = (x, z) -> Math.abs(z) <= 10 ? Site.RIVER : Site.LAND;

    static final class Counting implements Site.Columns {
        int n;
        @Override public Site.Probe at(int x, int z) {
            n++;
            return Math.abs(z) <= 10 ? new Site.Probe(true, SEA - 1, SEA - 6) : new Site.Probe(false, SEA + 2, SEA + 2);
        }
    }

    @Test void coarseIsBiomeOnlyAndDeterministic() {
        Site.Coarse a = Site.coarse(BIOMES, 8, 8, SiteRules.Knobs.RELAXED, true);
        Site.Coarse b = Site.coarse(BIOMES, 8, 8, SiteRules.Knobs.RELAXED, true);
        assertNotNull(a);
        assertEquals(a, b);
        assertTrue(a.alongX());
        assertTrue(a.width() >= 16 && a.width() <= 24, "biome width " + a.width());
        assertNull(Site.coarse((x, z) -> Site.LAND, 8, 8, SiteRules.Knobs.RELAXED, true), "no river biome, no town");
    }

    @Test void coarseCountsBiomeLookupsOnly() {
        int[] n = {0};
        Site.coarse((x, z) -> { n[0]++; return BIOMES.at(x, z); }, 8, 8, SiteRules.Knobs.RELAXED, true);
        assertTrue(n[0] <= 143, "biome lookups " + n[0]);
    }

    @Test void fineIsBoundedAndMatchesTheOldTest() {
        Site.Coarse c = Site.coarse(BIOMES, 8, 8, SiteRules.Knobs.RELAXED, true);
        Counting cols = new Counting();
        Site s = Site.fine(c, cols, SEA, SiteRules.Knobs.RELAXED, true);
        assertNotNull(s);
        assertEquals(SEA - 1, s.waterY);
        assertTrue(cols.n <= Site.FINE_MAX, "fine columns " + cols.n);
        System.out.println("SiteSamples: town fine pass " + cols.n + " columns, coarse 0");
        Counting again = new Counting();
        Site s2 = Site.fine(c, again, SEA, SiteRules.Knobs.RELAXED, true);
        assertEquals(cols.n, again.n);
        assertEquals(s.ox, s2.ox); assertEquals(s.oz, s2.oz);
        Counting bridge = new Counting();
        assertNotNull(Site.fine(Site.coarse(BIOMES, 8, 8, SiteRules.Knobs.STRICT, false), bridge, SEA, SiteRules.Knobs.STRICT, false));
        System.out.println("SiteSamples: bridge fine pass " + bridge.n + " columns");
        assertTrue(bridge.n <= 44);
    }

    @Test void terrainRefusalDoesNotChangeBiomeExistence() {
        Site.Coarse c = Site.coarse(BIOMES, 8, 8, SiteRules.Knobs.RELAXED, true);
        Site.Columns steep = (x, z) -> Math.abs(z) <= 10 ? new Site.Probe(true, SEA - 1, SEA - 6) : new Site.Probe(false, SEA + 40, SEA + 40);
        assertNull(Site.fine(c, steep, SEA, SiteRules.Knobs.RELAXED, true));
        assertNotNull(c.site(SEA), "the biome site is still there: real generation falls back to it, the oracle never asked the terrain");
    }
}
