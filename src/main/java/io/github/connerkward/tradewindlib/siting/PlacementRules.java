package io.github.connerkward.tradewindlib.siting;

import io.github.connerkward.tradewindlib.streams.StreamsPlan;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.DoubleSupplier;

/**
 * The named site rules of docs/design/2026-12-16-village-placement-pass.md s2.2, pure over a sampled {@link Grid}. Every rule returns a
 * {@link Verdict} naming itself, so a rejection is always attributable. Thresholds come from a {@link SiteSpec}.
 *
 * <pre>
 * C1 biome-gate      no footprint point in a forbidden biome        D1 continent-dry   Tectonic continent density (Unknown without it)
 * G1 relief          ground max-min over the footprint              G3 dry-pad         wet column share
 * G2 slope8          steepest step between samples 8 apart          G4 no-water-under  water reaching the pad floor
 * G6 pad-support     columns left hanging below the pad floor       S1 stream-keepoff  planned channel near the footprint
 * S2 stream-veto     SR would delete a non-jigsaw start here        K1 overlap         another start's pieces inside the footprint
 * W1 surface-water   third-party surface pieces over planned water (noise water, river disks' reach, Streams plan)
 * </pre>
 */
public final class PlacementRules {
    private PlacementRules() {}

    public static String describe(Grid g) { return g.nx + "x" + g.nz + " samples, stride " + g.fp.stride(); }

    /** G1: ground relief over the footprint at most {@code spec.maxRelief()}. */
    public static Verdict g1Relief(Grid g, SiteSpec spec) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int k = 0; k < g.size(); k++) { lo = Math.min(lo, g.ground[k]); hi = Math.max(hi, g.ground[k]); }
        return hi - lo > spec.maxRelief()
                ? Verdict.fail("G1 relief", "has " + (hi - lo) + " blocks of relief over its footprint (max " + spec.maxRelief() + "; " + describe(g) + ")") : Verdict.PASS;
    }

    /** G2: the steepest ground step between neighbouring samples (stride apart, 8 by default) at most {@code spec.maxSlope8()}; 0 = off. */
    public static Verdict g2Slope(Grid g, SiteSpec spec) {
        if (spec.maxSlope8() <= 0) return Verdict.PASS;
        int worst = 0;
        for (int j = 0; j < g.nz; j++) for (int i = 0; i < g.nx; i++) {
            int k = j * g.nx + i;
            if (i + 1 < g.nx) worst = Math.max(worst, Math.abs(g.ground[k] - g.ground[k + 1]));
            if (j + 1 < g.nz) worst = Math.max(worst, Math.abs(g.ground[k] - g.ground[k + g.nx]));
        }
        return worst > spec.maxSlope8() ? Verdict.fail("G2 slope8", "has a " + worst + " block step between samples " + g.fp.stride() + " apart (max " + spec.maxSlope8() + ")") : Verdict.PASS;
    }

    /** G3: the share of footprint columns holding water deeper than {@link TerrainView#MAX_WATER} at most {@code spec.maxWetShare()}. */
    public static Verdict g3DryPad(Grid g, SiteSpec spec) {
        int wet = 0;
        for (int k = 0; k < g.size(); k++) if (g.wet(k)) wet++;
        double share = wet / (double) g.size();
        return share > spec.maxWetShare()
                ? Verdict.fail("G3 dry-pad", "stands over deep water on " + wet + " of " + g.size() + " sampled columns (" + Math.round(share * 100) + "%, max " + Math.round(spec.maxWetShare() * 100) + "%; " + describe(g) + ")") : Verdict.PASS;
    }

    /**
     * G3s: the share of footprint columns holding ANY water (1 block or more over the ground, a ford or a shallow river) at most {@code spec.maxShallowShare()}.
     * G3 only counts water deeper than {@link TerrainView#MAX_WATER}, so a village laid along a 1-2 deep river passed it with a third of its columns wet (gen7
     * village_plains at -480,-2624: 35% wet, 85 road columns). 1.0 = off.
     */
    public static Verdict g3sShallowWater(Grid g, SiteSpec spec) {
        if (spec.maxShallowShare() >= 1.0) return Verdict.PASS;
        int wet = 0;
        for (int k = 0; k < g.size(); k++) if (g.surface[k] > g.ground[k]) wet++;
        double share = wet / (double) g.size();
        return share > spec.maxShallowShare()
                ? Verdict.fail("G3s shallow-water", "stands in or beside shallow water on " + wet + " of " + g.size() + " sampled columns (" + Math.round(share * 100) + "%, max " + Math.round(spec.maxShallowShare() * 100) + "%; " + describe(g) + ")") : Verdict.PASS;
    }

    /**
     * G4: columns of the footprint's INTERIOR (the grid without its outer quarter on each side) whose water surface reaches the pad floor (within 2 blocks
     * below it) are at most {@code spec.maxPadWaterShare()}: a pad standing in a lake. Skipped when the floor is unknown. Interior only since MM-D557 (G3 25%):
     * a village on a river bank has its deep water along one edge, at its floor; counting the edge made G4 refuse every bank site G3 now allows (the edge
     * share is G3's to judge, and the bank under edge pieces is built up by {@code VillageBank}).
     */
    public static Verdict g4NoWaterUnderPad(Grid g, SiteSpec spec) {
        if (spec.floorY() == SiteSpec.NO_FLOOR) return Verdict.PASS;
        int n = 0, all = 0;
        int i0 = g.nx / 4, i1 = g.nx - 1 - g.nx / 4, j0 = g.nz / 4, j1 = g.nz - 1 - g.nz / 4;
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            int k = j * g.nx + i;
            all++;
            if (g.wet(k) && g.surface[k] >= spec.floorY() - 2) n++;
        }
        double share = n / (double) Math.max(1, all);
        return share > spec.maxPadWaterShare()
                ? Verdict.fail("G4 no-water-under-pad", "has water at or above its floor (y " + spec.floorY() + ") on " + n + " of " + all + " sampled interior columns (max " + Math.round(spec.maxPadWaterShare() * 100) + "%)") : Verdict.PASS;
    }

    /** One line of every footprint share, for the log (the pipeline stops at the first failure, so later rules' numbers are otherwise never seen). */
    public static String shares(Grid g, SiteSpec spec) {
        int deep = 0, any = 0, pad = 0, inner = 0, n = g.size();
        int i0 = g.nx / 4, i1 = g.nx - 1 - g.nx / 4, j0 = g.nz / 4, j1 = g.nz - 1 - g.nz / 4;
        for (int k = 0; k < n; k++) {
            if (g.wet(k)) deep++;
            if (g.surface[k] > g.ground[k]) any++;
            int i = k % g.nx, j = k / g.nx;
            if (i >= i0 && i <= i1 && j >= j0 && j <= j1) { inner++; if (spec.floorY() != SiteSpec.NO_FLOOR && g.wet(k) && g.surface[k] >= spec.floorY() - 2) pad++; }
        }
        return "deep " + pct(deep, n) + " (G3 max " + Math.round(spec.maxWetShare() * 100) + "%), any water " + pct(any, n) + " (G3s max " + Math.round(spec.maxShallowShare() * 100)
                + "%), interior water at floor " + pct(pad, Math.max(1, inner)) + " (G4 max " + Math.round(spec.maxPadWaterShare() * 100) + "%), floor y " + spec.floorY();
    }

    private static String pct(int a, int n) { return Math.round(100.0 * a / n) + "%"; }

    // ---- W1 surface-water (MM, 2026-12-17): third-party surface structures out of rivers ----

    /** Sampling stride of W1 (blocks) and the most columns it reads per start. */
    public static final int W1_STRIDE = 4, W1_MAX_POINTS = 400;
    /** Blocks round each surface piece that must be dry too (a 3-block pad left standing in a river is an island, CarveShield.MARGIN = 3). */
    public static final int W1_MARGIN = 4;
    /** How far Navigable Rivers' disks reach from a river-biome placement (water disk radius up to 7) plus one sample step. */
    public static final int W1_RIVER_REACH = 8;
    /** Ground at most this far above sea level is in the disks' band (air disk: MOTION_BLOCKING +- 4 on a river surface at sea - 1). */
    public static final int W1_RIVER_BAND = 3;

    /**
     * W1 surface-water: a third-party surface structure's surface pieces (+{@link #W1_MARGIN}) must not lie over planned water. A sampled column is wet when
     * (a) the noise holds water there (surface above ground), (b) its ground is below sea level, or (c) its ground lies in the river disks' band
     * (at most sea + {@link #W1_RIVER_BAND}) and a river-biome column lies within {@link #W1_RIVER_REACH}: Navigable Rivers' feature-step-0 disks widen the
     * river there AFTER the start was fixed from noise heights, which is how illagerinvasion:labyrinth ended up a tower on a sand pad in
     * mid-river. Fails when the wet share exceeds {@code maxShare}, or when a Streams plan is ready and holds a channel within the margin at or above
     * the pieces' bottom - 6. {@code boxes} = surface piece boxes {minX, minZ, maxX, maxZ}; empty = nothing at the surface, pass.
     */
    public static Verdict w1SurfaceWater(List<int[]> boxes, TerrainView tv, BiPredicate<Integer, Integer> river, StreamsPlan plan, int bottomY, double maxShare) {
        if (boxes.isEmpty()) return Verdict.PASS;
        java.util.Set<Long> cols = new java.util.LinkedHashSet<>();
        int stride = W1_STRIDE;
        while (true) {
            cols.clear();
            for (int[] b : boxes) {
                for (int x = b[0] - W1_MARGIN; ; x += stride) {
                    int xx = Math.min(x, b[2] + W1_MARGIN);
                    for (int z = b[1] - W1_MARGIN; ; z += stride) {
                        int zz = Math.min(z, b[3] + W1_MARGIN);
                        cols.add(((long) xx << 32) | (zz & 0xffffffffL));
                        if (zz >= b[3] + W1_MARGIN) break;
                    }
                    if (xx >= b[2] + W1_MARGIN) break;
                }
            }
            if (cols.size() <= W1_MAX_POINTS) break;
            stride += 4;
        }
        java.util.Map<Long, Boolean> riverAt = new java.util.HashMap<>();
        int sea = tv.sea(), wet = 0, byNoise = 0, byRiver = 0;
        for (long c : cols) {
            int x = (int) (c >> 32), z = (int) c;
            int ground = tv.ground(x, z), surface = tv.surface(x, z);
            if (surface > ground || ground < sea - 1) { wet++; byNoise++; continue; }
            if (ground <= sea + W1_RIVER_BAND && riverNear(x, z, river, riverAt)) { wet++; byRiver++; }
        }
        double share = wet / (double) cols.size();
        if (share > maxShare)
            return Verdict.fail("W1 surface-water", "surface pieces (+" + W1_MARGIN + ") over planned water on " + wet + " of " + cols.size() + " sampled columns (" + Math.round(share * 100)
                    + "%, max " + Math.round(maxShare * 100) + "%; " + byNoise + " water or below sea in the noise, " + byRiver + " low ground within " + W1_RIVER_REACH + " of a river biome)");
        if (plan != null) {
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (int[] b : boxes) { minX = Math.min(minX, b[0]); minZ = Math.min(minZ, b[1]); maxX = Math.max(maxX, b[2]); maxZ = Math.max(maxZ, b[3]); }
            if (plan.ready(minX, minZ, maxX, maxZ) && plan.waterWithin(minX, minZ, maxX, maxZ, W1_MARGIN, bottomY - 6))
                return Verdict.fail("W1 surface-water", "a planned stream runs within " + W1_MARGIN + " blocks of the surface pieces (plan " + plan.name() + ")");
        }
        return Verdict.PASS;
    }

    /** River biome at the column or at 8 points {@link #W1_RIVER_REACH} round it (axes and diagonals); lookups cached per 4x4 quart. */
    static boolean riverNear(int x, int z, BiPredicate<Integer, Integer> river, java.util.Map<Long, Boolean> cache) {
        int r = W1_RIVER_REACH, d = (int) Math.round(r * 0.7071);
        int[][] pts = {{0, 0}, {r, 0}, {-r, 0}, {0, r}, {0, -r}, {d, d}, {d, -d}, {-d, d}, {-d, -d}};
        for (int[] p : pts) {
            int px = x + p[0], pz = z + p[1];
            long q = ((long) (px >> 2) << 32) | ((pz >> 2) & 0xffffffffL);
            if (cache.computeIfAbsent(q, k -> river.test(px, pz))) return true;
        }
        return false;
    }

    /** G6: a rigid structure's lowest y ({@code spec.floorY()}) over ground that lies more than 3 blocks below it hangs in the air; at most {@code spec.maxHangShare()} of the columns. */
    public static Verdict g6PadSupport(Grid g, SiteSpec spec) {
        if (spec.floorY() == SiteSpec.NO_FLOOR) return Verdict.PASS;
        int hang = 0;
        for (int k = 0; k < g.size(); k++) if (g.ground[k] < spec.floorY() - 3) hang++;
        double share = hang / (double) g.size();
        return share > spec.maxHangShare()
                ? Verdict.fail("G6 pad-support", "hangs over lower ground on " + hang + " of " + g.size() + " sampled columns (" + Math.round(share * 100) + "%, max " + Math.round(spec.maxHangShare() * 100) + "%; floor y " + spec.floorY() + ")") : Verdict.PASS;
    }

    /** C1: no footprint sample (x, z) in a forbidden biome. {@code forbidden} is asked per grid point. */
    public static Verdict c1BiomeGate(Grid g, BiPredicate<Integer, Integer> forbidden) {
        for (int k = 0; k < g.size(); k++) if (forbidden.test(g.x(k), g.z(k)))
            return Verdict.fail("C1 biome-gate", "has a forbidden biome at " + g.x(k) + "," + g.z(k));
        return Verdict.PASS;
    }

    /**
     * D1: Tectonic continent density clear of the shelf: at least {@value #D1_CENTRE} at the centre and {@value #D1_CORNER} at the corners (the coastal shelf point of
     * Tectonic's offset spline is -0.195, docs/research/terrain/tectonic.md). Calibrated on gen7 2026-12-16: the router's {@code continents} reads -0.067 under a
     * plains village and -0.131 under flower forest, both inland dry land, so the design's first thresholds (0.05 / -0.10) refused real land and are gone.
     * {@code density} returns NaN when the density function is not registered (vanilla or other terrain): the rule is then Unknown and skipped.
     */
    public static final double D1_CENTRE = -0.195, D1_CORNER = -0.25;
    public static Verdict d1ContinentDry(Footprint fp, java.util.function.BiFunction<Integer, Integer, Double> density) {
        int cx = (fp.minX() + fp.maxX()) / 2, cz = (fp.minZ() + fp.maxZ()) / 2;
        double c = density.apply(cx, cz);
        if (Double.isNaN(c)) return Verdict.unknown("D1 continent-dry", "no tectonic continents density here");
        if (c < D1_CENTRE) return Verdict.fail("D1 continent-dry", "centre continents density " + String.format("%.3f", c) + " < " + D1_CENTRE + " (shelf or sea)");
        for (int[] p : new int[][]{{fp.minX(), fp.minZ()}, {fp.maxX(), fp.minZ()}, {fp.minX(), fp.maxZ()}, {fp.maxX(), fp.maxZ()}}) {
            double d = density.apply(p[0], p[1]);
            if (!Double.isNaN(d) && d < D1_CORNER) return Verdict.fail("D1 continent-dry", "corner " + p[0] + "," + p[1] + " continents density " + String.format("%.3f", d) + " < " + D1_CORNER);
        }
        return Verdict.PASS;
    }

    /** S1: a dry generator stays {@code spec.streamKeepOff()} blocks off any planned channel at or above the floor (SR's own pad is 8; built water was 2 off plan). Unknown without a plan. */
    public static Verdict s1StreamKeepOff(StreamsPlan plan, Footprint fp, SiteSpec spec) {
        if (!plan.ready(fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ())) return Verdict.unknown("S1 stream-keepoff", "no streams plan for this footprint (" + plan.name() + ")");
        int minY = spec.floorY() == SiteSpec.NO_FLOOR ? Integer.MIN_VALUE / 2 : spec.floorY() - 6;
        return plan.waterWithin(fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ(), spec.streamKeepOff(), minY)
                ? Verdict.fail("S1 stream-keepoff", "has a planned stream within " + spec.streamKeepOff() + " blocks (plan " + plan.name() + ")") : Verdict.PASS;
    }

    /**
     * S2: Streams Reflowing deletes a NON-jigsaw start whose footprint +8 meets planned water at or above (top - 6). Mirror it so the pipeline rejects and
     * re-sites, with a cause in the log, instead of being silently deleted. Not run for ids in SR's {@code always_generates} tag.
     */
    public static Verdict s2StreamVetoMirror(StreamsPlan plan, Footprint fp, int topY, boolean jigsaw, boolean alwaysGenerates) {
        if (jigsaw || alwaysGenerates) return Verdict.PASS;
        if (!plan.ready(fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ())) return Verdict.unknown("S2 stream-veto", "no streams plan for this footprint");
        return plan.waterWithin(fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ(), 8, topY - 6)
                ? Verdict.fail("S2 stream-veto", "sr-would-delete: planned water within 8 blocks at or above y " + (topY - 6)) : Verdict.PASS;
    }

    /** K1: no other start's piece box (given as minX,minZ,maxX,maxZ) inside the footprint grown by 2. */
    public static Verdict k1Overlap(Footprint fp, List<int[]> others) {
        Footprint f = fp.grow(2);
        for (int[] o : others) if (f.intersects(o[0], o[1], o[2], o[3])) return Verdict.fail("K1 overlap", "overlaps another structure's pieces at " + o[0] + "," + o[1] + ".." + o[2] + "," + o[3]);
        return Verdict.PASS;
    }

    /** unused-arg helper for lazy numeric rules in tests */
    static double eval(DoubleSupplier s) { return s.getAsDouble(); }
}
