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

    /** The town is flagged coastal (style / T3 harbour cap): the sea is near, or the site is an estuary. */
    public static boolean coastal(int ocean, boolean estuary) { return ocean >= 2 || estuary; }

    /** An estuary site: accepted through the few-river-samples path above. */
    public static boolean estuary(int rivers, int ocean, Knobs k) { return k.relaxed() && k.estuary() && rivers < 4 && ocean >= 3; }
}
