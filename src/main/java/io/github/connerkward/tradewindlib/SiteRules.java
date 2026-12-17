package io.github.connerkward.tradewindlib;

/**
 * The canal-town site test's decisions (MM-D507 Q201 C and E), free of Minecraft types so they are unit-testable. {@link Site#find} calls these.
 * Bridges ({@code flat == false}) always use {@link Knobs#STRICT}: only canal towns get the relaxed test.
 */
public final class SiteRules {
    private SiteRules() {}

    public record Knobs(boolean relaxed, int perchedMaxY, int minWidth, int badMax, int riseMax, boolean estuary) {
        /** The old test: sea-level rivers 6+ wide, at most 3 bad probes of 20, platform within water+0..+10, no estuaries. */
        public static final Knobs STRICT = new Knobs(false, 62, 6, 3, 10, false);
        public static final Knobs RELAXED = new Knobs(true, 75, 4, 6, 16, true);
    }

    /** Enough river-biome samples on the 11 x 11 grid, nearest within ~56 blocks. A mouth has few river samples but the sea beside it (ocean/beach samples). */
    public static boolean riverSamplesOk(int rivers, int ocean, int bestD, Knobs k) {
        if (bestD > 22) return false;
        if (rivers >= 4) return true;
        return k.relaxed() && k.estuary() && rivers >= 2 && ocean >= 3;
    }

    /** Water surface y: sea level only (strict) or sea level up to the perched cap (a river on a slope). */
    public static boolean waterYOk(int waterY, int sea, Knobs k) {
        if (!k.relaxed()) return waterY == sea - 1;
        return waterY >= sea - 1 && waterY <= k.perchedMaxY();
    }

    public static boolean widthOk(int width, Knobs k) { return width >= k.minWidth(); }

    /** Flat-platform probe: land, water+0..+rise. */
    public static boolean probeBad(boolean water, int top, int waterY, Knobs k) {
        return water || top < waterY || top > waterY + k.riseMax();
    }

    public static boolean bankOk(int bad, Knobs k) { return bad <= k.badMax(); }

    /** the platform probe grid: u -48..48 step 24 (5 columns along the river), v 6..60 step 18 (4 rows away from the bank) */
    public static final int PU = 5, PV = 4;

    /**
     * The platform must not dam the river: water probes on it are fine unless water SPANS it. {@code wet[iu][iv]} is the probe grid ({@link #PU} x {@link #PV}).
     * Refused: a row of probes along the river that is (nearly) all water ({@code PU - 1} of {@code PU}: the river or a bay mouth runs the full width of the
     * pad, gen7 canal_town_razed at -601,1226), a column that is all water (a channel cuts the pad from the bank to its far edge), or more than a quarter of
     * all probes (a quarter, a third at a coastal site). A stray probe or two (a pond, a creek bend, the cove edge) is not a dam: the town cuts its own canal
     * slots through the pad. The first version refused ANY water probe inland, and on gen7 that left no canal town within 3000 blocks.
     */
    public static boolean platformWaterOk(boolean[][] wet, boolean coastal) {
        int total = 0, n = 0;
        for (int iu = 0; iu < PU; iu++) {
            int col = 0;
            for (int iv = 0; iv < PV; iv++) if (wet[iu][iv]) { col++; n++; }
            if (col == PV) return false;
            total += PV;
        }
        for (int iv = 0; iv < PV; iv++) {
            int row = 0;
            for (int iu = 0; iu < PU; iu++) if (wet[iu][iv]) row++;
            if (row >= PU - 1) return false;
        }
        return n <= total * (coastal ? 0.35 : 0.25);
    }

    /** The town is flagged coastal (style / T3 harbour cap): the sea is near, or the site is an estuary. */
    public static boolean coastal(int ocean, boolean estuary) { return ocean >= 2 || estuary; }

    /** An estuary site: accepted through the few-river-samples path above. */
    public static boolean estuary(int rivers, int ocean, Knobs k) { return k.relaxed() && k.estuary() && rivers < 4 && ocean >= 3; }
}
