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
}
