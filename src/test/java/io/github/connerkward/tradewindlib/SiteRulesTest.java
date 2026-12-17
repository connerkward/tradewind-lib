package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** MM-D507 Q201 C/E: the relaxed canal-town site decisions, and that bridges / the old test stay strict. */
class SiteRulesTest {
    static final int SEA = 63;
    static final SiteRules.Knobs R = SiteRules.Knobs.RELAXED, S = SiteRules.Knobs.STRICT;

    @Test void perchedRiversUpTo75() {
        assertTrue(SiteRules.waterYOk(SEA - 1, SEA, S));
        assertFalse(SiteRules.waterYOk(SEA + 5, SEA, S), "old rule: sea level only");
        assertTrue(SiteRules.waterYOk(SEA + 5, SEA, R));
        assertTrue(SiteRules.waterYOk(75, SEA, R));
        assertFalse(SiteRules.waterYOk(76, SEA, R));
        assertFalse(SiteRules.waterYOk(SEA - 2, SEA, R), "below sea level is not a river surface");
    }

    @Test void widthFourIsEnoughOnlyWhenRelaxed() {
        assertFalse(SiteRules.widthOk(5, S));
        assertTrue(SiteRules.widthOk(6, S));
        assertTrue(SiteRules.widthOk(4, R));
        assertFalse(SiteRules.widthOk(3, R));
    }

    @Test void tolerantBankTest() {
        assertFalse(SiteRules.bankOk(4, S));
        assertTrue(SiteRules.bankOk(3, S));
        assertTrue(SiteRules.bankOk(6, R));
        assertFalse(SiteRules.bankOk(7, R));
        assertTrue(SiteRules.probeBad(true, 70, 62, R), "water on the platform");
        assertTrue(SiteRules.probeBad(false, 62 + 11, 62, S));
        assertFalse(SiteRules.probeBad(false, 62 + 11, 62, R), "water+11 is inside the relaxed +16 window");
        assertTrue(SiteRules.probeBad(false, 62 + 17, 62, R));
        assertTrue(SiteRules.probeBad(false, 61, 62, R), "below the water surface");
    }

    @Test void estuaryNeedsTheSeaBesideFewRiverSamples() {
        assertTrue(SiteRules.riverSamplesOk(4, 0, 10, S));
        assertFalse(SiteRules.riverSamplesOk(2, 5, 10, S), "old rule: 4 river samples");
        assertTrue(SiteRules.riverSamplesOk(2, 5, 10, R), "river mouth: 2 river samples + sea");
        assertFalse(SiteRules.riverSamplesOk(2, 1, 10, R), "no sea beside it: just a stream");
        assertFalse(SiteRules.riverSamplesOk(1, 9, 10, R));
        assertFalse(SiteRules.riverSamplesOk(8, 0, 23, R), "nearest river farther than ~56 blocks");
        assertTrue(SiteRules.estuary(2, 5, R));
        assertFalse(SiteRules.estuary(5, 5, R), "a river with a normal sample count is not an estuary");
        assertTrue(SiteRules.coastal(0, true));
        assertTrue(SiteRules.coastal(2, false));
        assertFalse(SiteRules.coastal(1, false));
    }

    @Test void estuaryOffSwitch() {
        SiteRules.Knobs noEst = new SiteRules.Knobs(true, 75, 4, 6, 16, false);
        assertFalse(SiteRules.riverSamplesOk(2, 5, 10, noEst));
    }

    // ---- the platform must not dam the river (gen7 canal_town_razed at -601,1226) ----

    /** A river along x at z -10..-1 (water surface 62), land at 66 elsewhere, plus extra water cells from {@code more}. */
    static Site.Columns terrain(java.util.function.BiPredicate<Integer, Integer> more) {
        return (x, z) -> (z >= -10 && z < 0) || more.test(x, z) ? new Site.Probe(true, 62, 40) : new Site.Probe(false, 66, 66);
    }
    static final Site.Coarse COARSE = new Site.Coarse(true, 1, 0, 0, 10, 0, -10, 0);

    @Test void aTownBesideAStraightRiverIsSited() {
        Site s = Site.fine(COARSE, terrain((x, z) -> false), SEA, R, true);
        assertNotNull(s);
        assertEquals(62, s.waterY);
    }

    @Test void aRiverThatBendsBackUnderThePlatformRefusesTheSite() {
        // water spans the whole width of the pad at v 60 (a river arm / bay mouth along the far edge): 5 of 5 probes in that row
        Site s = Site.fine(COARSE, terrain((x, z) -> z >= 58 && z <= 62), SEA, R, true);
        assertNull(s, "water across the full width of the pad dams it");
    }

    @Test void aStrayPondOrCreekBendOnThePadIsNotADam() {
        // red (the first version): one water probe refused the site, and gen7 had no canal town within 3000 blocks. A pond at one probe, a 2 probe creek bend: sited.
        assertNotNull(Site.fine(COARSE, terrain((x, z) -> x >= 20 && x <= 28 && z >= 22 && z <= 26), SEA, R, true), "one probe");
        assertNotNull(Site.fine(COARSE, terrain((x, z) -> x >= -28 && x <= -20 && z >= 22 && z <= 44), SEA, R, true), "two probes in one column");
    }

    @Test void aChannelAcrossThePadOrALakeRefusesTheSite() {
        java.util.List<String> log = new java.util.ArrayList<>();
        Site.REJECTS = log::add;
        try {
            assertNull(Site.fine(COARSE, terrain((x, z) -> x >= 22 && x <= 26 && z >= 0), SEA, R, true));
            assertTrue(log.stream().anyMatch(l -> l.contains("F5 platform-water")), "refused by the platform-water rule, not by something else: " + log);
        } finally { Site.REJECTS = m -> {}; }
        assertNull(Site.fine(COARSE, terrain((x, z) -> x >= 22 && x <= 26 && z >= 0), SEA, R, true), "a channel from the bank to the far edge of the pad");
        assertNull(Site.fine(COARSE, terrain((x, z) -> x >= -52 && x <= -10 && z >= 20 && z <= 64), SEA, R, true), "a lake: more than a quarter of the probes");
    }

    @Test void platformWaterRuleOnTheGrid() {
        boolean[][] none = new boolean[SiteRules.PU][SiteRules.PV];
        assertTrue(SiteRules.platformWaterOk(none, false));
        boolean[][] one = new boolean[SiteRules.PU][SiteRules.PV]; one[2][1] = true;
        assertTrue(SiteRules.platformWaterOk(one, false));
        boolean[][] row = new boolean[SiteRules.PU][SiteRules.PV]; for (int u = 0; u < 4; u++) row[u][3] = true;
        assertFalse(SiteRules.platformWaterOk(row, false), "4 of 5 across a row");
        boolean[][] col = new boolean[SiteRules.PU][SiteRules.PV]; for (int v = 0; v < SiteRules.PV; v++) col[1][v] = true;
        assertFalse(SiteRules.platformWaterOk(col, false), "a full column");
        boolean[][] six = new boolean[SiteRules.PU][SiteRules.PV]; six[0][0] = six[1][1] = six[2][2] = six[3][0] = six[4][1] = six[0][2] = true;
        assertFalse(SiteRules.platformWaterOk(six, false), "6 of 20 scattered: over a quarter inland");
        assertTrue(SiteRules.platformWaterOk(six, true), "but 30% is a cove at a coastal site");
    }

    @Test void landHeightToleranceIsStillRelaxed() {
        // 5 high-ground probes are still fine (the 6-of-20 land tolerance stays): only WATER is zero-tolerance
        Site.Columns hills = (x, z) -> (z >= -10 && z < 0) ? new Site.Probe(true, 62, 40) : new Site.Probe(false, z > 40 ? 62 + 40 : 66, 66);
        assertNull(Site.fine(COARSE, hills, SEA, R, true), "12 probes too high: bank test refuses");
        Site.Columns few = (x, z) -> (z >= -10 && z < 0) ? new Site.Probe(true, 62, 40) : new Site.Probe(false, z > 55 && x < 10 ? 62 + 40 : 66, 66);
        assertNotNull(Site.fine(COARSE, few, SEA, R, true));
    }
}
