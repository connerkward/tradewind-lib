package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.BridgeGen;

/**
 * Block generator for the two gorge (canyon) bridge variants, DECISIONS 2026-12-09: the ancient gorge bridge (ruined stone
 * arc, later timber retrofit) and the illager gorge bridge (main span blown out, haphazard repairs, camps on both rims).
 *
 * <p>Same frame and cell vocabulary as {@link BridgeGen} (x across = site u, z along = site v, y up), but y 0 is the rim,
 * not a water surface: the deck walks at its own row height {@code hh[s]}, and the gorge is the rows where
 * {@code top[s] <= -MIN_DEPTH}. Nothing stands on the gorge floor. The crossing is carried by a 2-thick stone ring whose
 * intrados springs from both walls, so the only supports are the walls themselves - what the span research asks for
 * (docs/research/2026-12-09-realistic-spans.md: Puente Nuevo, Pont du Diable - spring the arch from the gorge walls,
 * never legs from the floor).</p>
 *
 * <p>Camp parts are not here: they are {@link BridgeGen}'s (tent, tower, barricade, fire, cage, razed house), placed by
 * {@code BridgeStructure} on the flat ground beside each rim.</p>
 */
public final class GorgeGen {
    private GorgeGen() {}

    public static final String ANCIENT = "ancient_gorge", ILLAGER = "illager_gorge";
    public static final int HALF = 2, BODY = 3;
    public static final int MIN_DEPTH = 10;
    /** Ground this close under the deck is carried on fill and stairs; deeper than this the ring spans it. */
    public static final int EMBANK = 3;
    /** Deepest springing the ring uses; a deeper gorge gets a taller open arch, never a taller pier. */
    public static final int MAX_RISE = 12;

    public static boolean isGorge(String variant) {
        return ANCIENT.equals(variant) || ILLAGER.equals(variant);
    }

    /** {@code top[s]}: surface height at u = 0 relative to the rim (negative inside the gorge). */
    public record Bridge(int[] top, int deck, long seed, String kind, BridgeGen.Wood wood, double ruin) {
        int L() { return top.length; }

        int[] gorge() {
            int a = -1, b = -1;
            for (int s = 0; s < top.length; s++) if (top[s] <= -MIN_DEPTH) { if (a < 0) a = s; b = s; }
            return a < 0 ? null : new int[]{a, b};
        }

        int depth(int a, int b) {
            int d = 0;
            for (int s = a; s <= b; s++) d = Math.max(d, -top[s]);
            return d;
        }
    }

    public static BridgeGen.Grid bridge(Bridge p) {
        BridgeGen.Grid g = new BridgeGen.Grid();
        int[] gr = p.gorge();
        if (gr == null) throw new IllegalArgumentException("no gorge rows");
        final int L = p.L();
        final long seed = p.seed;
        final BridgeGen.Cell M = BridgeGen.c("stone_bricks");
        final int rise = Math.min(MAX_RISE, Math.max(2, p.depth(gr[0], gr[1]) - 7));
        // The ring runs on until the ground is back within EMBANK of the deck: a sloped wall is bridged by the arc, not
        // buried under a solid embankment (the span check wants the cross-section under the deck open).
        int a1 = gr[0], b1 = gr[1];
        while (a1 > 0 && p.top[a1 - 1] < -EMBANK) a1--;
        while (b1 < L - 1 && p.top[b1 + 1] < -EMBANK) b1++;
        final int a = a1, b = b1;

        // 1. deck height per row: 0 across the gorge, then one step at most per row outward along each approach
        int[] hh = new int[L];
        for (int s = a; s <= b; s++) hh[s] = 0;
        for (int s = a - 1; s >= 0; s--) hh[s] = Math.max(hh[s + 1] - 1, Math.min(hh[s + 1] + 1, p.top[s]));
        for (int s = b + 1; s < L; s++) hh[s] = Math.max(hh[s - 1] - 1, Math.min(hh[s - 1] + 1, p.top[s]));

        // 2. the crossing: approach fill + half-block stairs on the rims, an open ring across the gorge
        for (int s = 0; s < L; s++) {
            boolean inGorge = s >= a && s <= b;
            int soffit = inGorge ? soffit(s - a, b - a + 1, rise) : 0;
            int nbr = inGorge ? 0 : hh[s < a ? s + 1 : s - 1];
            int stepDir = inGorge ? 0 : Integer.compare(hh[s], nbr); // +1 rises away from bridge, -1 drops away
            String toBridge = s < a ? "s+" : "s-";
            String away = s < a ? "s-" : "s+";
            int deckY = stepDir < 0 ? nbr : hh[s];
            for (int u = -BODY; u <= BODY; u++) {
                boolean edge = Math.abs(u) == BODY;
                int from = inGorge ? soffit : p.top[s] + 1;
                int fillTop = edge ? hh[s] - 1 : (stepDir < 0 ? hh[s] : hh[s] - 1);
                if (inGorge) {
                    // open-spandrel ring: a 2-thick band along the intrados (rows overlap in y so it stays one piece on the
                    // steep springing), spandrel posts under the parapet every 5th row, deck on top - not a solid fill
                    int j = s - a, n = b - a + 1;
                    int towardCrown = soffit(Math.min(Math.max(j + (j < n / 2 ? 1 : -1), 0), n - 1), n, rise);
                    int ringTop = Math.max(soffit, towardCrown);
                    if (soffit >= -2) ringTop = Math.max(ringTop, -1);   // the crown touches the deck
                    for (int y = soffit; y <= ringTop; y++) g.set(u, s, y, M);   // no fill flag: nothing grows down to the gorge floor
                    if (edge && (j % 5 == 0 || j == n - 1)) for (int y = ringTop + 1; y <= hh[s] - 1; y++) g.set(u, s, y, M);
                    fillTop = hh[s] - 1;
                } else
                for (int y = from; y <= fillTop; y++) g.set(u, s, y, y == from ? BridgeGen.fill(M) : M);
                if (edge) {
                    g.set(u, s, hh[s], M);
                    g.set(u, s, hh[s] + 1, M);
                } else if (inGorge || stepDir == 0) {
                    g.set(u, s, hh[s], M);
                } else {
                    g.set(u, s, deckY, BridgeGen.stairs("stone_brick", stepDir > 0 ? away : toBridge));
                }
                int clearFrom = edge ? hh[s] + 2 : deckY + 1;
                int clearTo = Math.max(hh[s], deckY) + 3;
                for (int y = clearFrom; y <= clearTo; y++) g.clear(u, s, y);
            }
        }

        // 3. weathering: moss, cracks, missing parapet
        double moss = 0.18 + 0.4 * p.ruin;
        java.util.Map<Long, BridgeGen.Cell> next = new java.util.HashMap<>();
        for (java.util.Map.Entry<Long, BridgeGen.Cell> en : new java.util.HashMap<>(g.m).entrySet()) {
            BridgeGen.Cell x = en.getValue();
            String id = x.id();
            if (!id.equals("minecraft:stone_bricks") && !id.equals("minecraft:stone_brick_stairs")) continue;
            long k = en.getKey();
            double r = BridgeGen.h(seed, (int) (k >> 40), (int) (k >> 20 & 0xFFFFF), (int) (k & 0xFFFFF) + 7);
            String nid = id.endsWith("stairs")
                    ? (r < moss ? "mossy_stone_brick_stairs" : r < moss + 0.15 ? "cobblestone_stairs" : "stone_brick_stairs")
                    : (r < moss ? "mossy_stone_bricks" : r < moss + 0.12 + 0.2 * p.ruin ? "cracked_stone_bricks"
                        : r < moss + 0.18 + 0.32 * p.ruin ? "cobblestone" : "stone_bricks");
            next.put(k, new BridgeGen.Cell("minecraft:" + nid, x.props().replace("ring=1", ""), x.fill()));
        }
        g.m.putAll(next);
        for (int s = 0; s < L; s++) for (int sgn : new int[]{-1, 1}) {
            if (g.get(sgn * BODY, s, hh[s] + 1) != null && BridgeGen.clump(seed, s, sgn, 3, 3) < p.ruin * 0.7) g.remove(sgn * BODY, s, hh[s] + 1);
        }

        // 4. the main span comes down: the middle third of the gorge loses deck and ring
        int c0 = a + (b - a + 1) / 3, c1 = b - (b - a + 1) / 3;
        if (c1 <= c0) { c0 = a + 1; c1 = b - 1; }
        for (int s = c0; s <= c1; s++) for (int u = -BODY; u <= BODY; u++) for (int y = -16; y <= hh[s] + 2; y++) g.remove(u, s, y);
        // one ragged row either side: some deck goes, the ring stays rooted in the walls
        for (int s : new int[]{c0 - 1, c1 + 1}) {
            if (s < a || s > b) continue;
            for (int u = -BODY; u <= BODY; u++) if (BridgeGen.h(seed, s, u, 17) < 0.55) g.remove(u, s, hh[s]);
        }

        // 5. the later hand
        if (ILLAGER.equals(p.kind)) illagerRepair(g, p, c0, c1, a, b, hh);
        else ancientRepair(g, p, c0, c1, a, b, hh);
        return g;
    }

    /**
     * Intrados depth of row {@code j} of an {@code n}-row span: deepest at both walls (the springing) and shallowest at
     * the crown, so the ring is an arc rooted in the rock, not a belly hanging under the deck.
     */
    public static int soffit(int j, int n, int rise) {
        if (n <= 1) return -2 - rise;
        double t = n <= 2 ? 0 : Math.sin(Math.PI * j / (n - 1));
        return -2 - (int) Math.round(rise * (1 - t));
    }

    /** The competent later hand: log stringers, a plank deck, fence rails, and the deck tied back into the surviving stone. */
    private static void ancientRepair(BridgeGen.Grid g, Bridge p, int c0, int c1, int a, int b, int[] hh) {
        final BridgeGen.Wood w = p.wood;
        final long seed = p.seed;
        for (int s = c0 - 1; s <= c1 + 1; s++) {
            if (s < a || s > b) continue;
            for (int u = -HALF; u <= HALF; u++) g.set(u, s, hh[s], w.planks(seed, u, s, 1));
            for (int u : new int[]{-2, 0, 2}) g.set(u, s, hh[s] - 1, w.log(seed, u, s, 2, "s"));
            for (int sgn : new int[]{-1, 1}) {
                g.set(sgn * BODY, s, hh[s], w.log(seed, sgn, s, 3, "s"));
                g.set(sgn * BODY, s, hh[s] + 1, w.fence(seed, sgn, s, 4));
            }
            for (int y = hh[s] + 1; y <= hh[s] + 2; y++) for (int u = -HALF; u <= HALF; u++) g.clear(u, s, y);
        }
        // corbels tying the new stringers into the surviving stone at each break
        for (int s : new int[]{c0 - 2, c1 + 2}) {
            if (s < a || s > b) continue;
            for (int u : new int[]{-2, 2}) if (g.get(u, s, hh[s]) != null) g.set(u, s, hh[s] - 1, w.log(seed, u, s, 5, "s"));
        }
    }

    /** The hurried hand: mismatched planks, scrap fence, scaffolding bundles dumped at both broken ends. */
    private static void illagerRepair(BridgeGen.Grid g, Bridge p, int c0, int c1, int a, int b, int[] hh) {
        final BridgeGen.Wood w = p.wood;
        final long seed = p.seed;
        for (int s = c0 - 1; s <= c1 + 1; s++) {
            if (s < a || s > b) continue;
            for (int u = -1; u <= 1; u++) g.set(u, s, hh[s], w.planks(seed, u, s, 1));
            // the ragged row either side is walked on the same planks; the outer bays stay haphazard
            if (s > c0 && s < c1) for (int u : new int[]{-2, 2}) if (BridgeGen.h(seed, u, s, 2) < 0.7) g.set(u, s, hh[s], w.planks(seed, u, s, 3));
            for (int u : new int[]{-1, 1}) if ((s - c0) % 3 == 0) g.set(u, s, hh[s] - 1, w.log(seed, u, s, 4, "s"));
            if (BridgeGen.h(seed, s, 0, 6) < 0.55 && g.solid(-2, s, hh[s])) g.set(-2, s, hh[s] + 1, w.fence(seed, s, 0, 7));
            if (BridgeGen.h(seed, s, 1, 6) < 0.8 && g.solid(2, s, hh[s])) g.set(2, s, hh[s] + 1, w.fence(seed, s, 1, 7));
            for (int y = hh[s] + 1; y <= hh[s] + 2; y++) for (int u = -1; u <= 1; u++) g.clear(u, s, y);
        }
        // scaffolding stacked on the rim of the stone at both breaks, never reaching down into the gorge
        for (int s : new int[]{c0 - 1, c1 + 1}) {
            if (s < a || s > b) continue;
            for (int sgn : new int[]{-1, 1}) {
                if (g.get(sgn * BODY, s, hh[s]) == null) continue;
                if (BridgeGen.h(seed, s, sgn, 8) < 0.75) {
                    for (int y = hh[s] + 1; y <= hh[s] + 3; y++) g.set(sgn * BODY, s, y, BridgeGen.c("scaffolding", "bottom=false;distance=0"));
                }
            }
        }
        // temporary fence posts with ominous banners on the surviving stone approaches
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? c0 - 2 : c1 + 2;
            int u = i == 0 ? BODY : -BODY;
            if (s >= a && s <= b && g.solid(u, s, hh[s])) {
                g.set(u, s, hh[s] + 1, w.fence(seed, s, u, 11));
                g.set(u, s, hh[s] + 2, BridgeGen.c("$ominous_banner", "rotation=" + (i == 0 ? 4 : 12)));
            }
        }
    }
}
