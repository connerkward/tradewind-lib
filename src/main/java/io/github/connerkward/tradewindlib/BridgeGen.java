package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Block generator for the two ancient-bridge variants (DECISIONS 2026-12-09, Conner: "ancient stone bridge, wood retrofit" and "illager
 * bridge outpost"). Pure Java, no Minecraft classes, so the geometry is unit-tested ({@code BridgeGenTest}) and dumped as ASCII.
 *
 * <p>Frame of a part: x across (site u), z along (site v / bridge row s), y up, in blocks, y 0 = the water surface block for the bridge
 * ({@code dy} of {@link Bridge}) and the anchor floor for camp parts. A {@link Cell} is a block id plus properties in frame tokens
 * ({@code facing=s+|s-|u+|u-}, {@code axis=u|s|y}); {@link BridgePiece} turns them into world states. Ids starting with {@code $} are
 * resolved by the piece ({@code $burnt_log}, {@code $burnt_planks}, {@code $ash}) or are spawn markers ({@code $spawn:pillager}...).</p>
 *
 * <p>The bridge: an old, heavy stone arch bridge (piers 3 rows, solid spandrels, deck at dy {@code D}, walkway u -2..2, parapet at
 * u +-3), worn (mossy, cracked, cobble), then broken (centre span down, rubble, parapet gone, potholes) and re-made by a later hand:
 * {@code RETROFIT} = a competent timber trestle (log stringers and bents, plank deck, fence rails) on the surviving piers and the rubble;
 * {@code ILLAGER} = the same ruin put back together in a hurry (scrap planks, scrap fence, ladders, craters; never scaffolding, MM-D746).</p>
 */
public final class BridgeGen {
    private BridgeGen() {}

    public static final int HALF = 2, BODY = 3, PIER = 3;
    public static final String RETROFIT = "retrofit", ILLAGER = "illager";
    public static final String B = "minecraft:";

    public record Cell(String id, String props, boolean fill) {
        public String prop(String k) {
            if (props.isEmpty()) return null;
            for (String s : props.split(";")) { int i = s.indexOf('='); if (i > 0 && s.substring(0, i).equals(k)) return s.substring(i + 1); }
            return null;
        }
        public boolean air() { return id.equals("minecraft:air"); }
    }

    public static Cell c(String id) { return new Cell(id.indexOf(':') < 0 && !id.startsWith("$") ? B + id : id, "", false); }
    public static Cell c(String id, String props) { return new Cell(id.indexOf(':') < 0 && !id.startsWith("$") ? B + id : id, props, false); }
    public static Cell fill(Cell x) { return new Cell(x.id, x.props, true); }
    public static final Cell AIR = c("air");

    /** Hash in [0,1). */
    public static double h(long seed, int a, int b, int d) {
        long x = seed * 0x9E3779B97F4A7C15L + a * 0xC2B2AE3D27D4EB4FL + b * 0x165667B19E3779F9L + d * 0x27D4EB2F165667C5L;
        x ^= x >>> 33; x *= 0xff51afd7ed558ccdL; x ^= x >>> 33; x *= 0xc4ceb9fe1a85ec53L; x ^= x >>> 33;
        return (x >>> 11) * (1.0 / (1L << 53));
    }

    public static final class Grid {
        public final Map<Long, Cell> m = new HashMap<>();
        public static long key(int x, int z, int y) { return ((x + 4096L) << 40) | ((z + 4096L) << 20) | (y + 512L); }
        public Cell get(int x, int z, int y) { return m.get(key(x, z, y)); }
        public void set(int x, int z, int y, Cell c) { m.put(key(x, z, y), c); }
        public void clear(int x, int z, int y) { m.put(key(x, z, y), AIR); }
        public void remove(int x, int z, int y) { m.remove(key(x, z, y)); }
        public boolean solid(int x, int z, int y) { Cell c = get(x, z, y); return c != null && !c.air(); }
        public interface Each { void at(int x, int z, int y, Cell c); }
        public void each(Each e) {
            for (Map.Entry<Long, Cell> en : m.entrySet()) {
                long k = en.getKey();
                e.at((int) ((k >> 40) & 0xFFFFF) - 4096, (int) ((k >> 20) & 0xFFFFF) - 4096, (int) (k & 0xFFFFF) - 512, en.getValue());
            }
        }
    }

    // ---------------------------------------------------------------- materials
    /**
     * The timber of a repair or camp (Conner 2026-12-21). {@code species} is the main wood: posts, logs, rails and most planks; {@link #scrap} lays
     * about one plank in four of a second wood that goes with it, so a hurried job looks patched but not random (jungle stays alone).
     * {@code rubble} is the local stone where trees are scarce, else null: less planking, barricades of piled stone.
     */
    public record Wood(String species, String rubble) {
        public Wood(String species) { this(species, null); }
        /** "oak" or, where trees are scarce, "oak/sandstone" ({@link LocalWood}) */
        public static Wood of(String spec) {
            int i = spec.indexOf('/');
            return i < 0 ? new Wood(spec) : new Wood(spec.substring(0, i), spec.substring(i + 1));
        }
        public boolean scarce() { return rubble != null; }
        public String second() { return switch (species) { case "oak", "dark_oak" -> "spruce"; case "spruce", "acacia" -> "oak"; default -> species; }; }
        public Cell planks(long s, int a, int b, int d) { return c(species + "_planks"); }
        public Cell scrap(long s, int a, int b, int d) { return c((h(s, a, b, 90 + d) < 0.25 ? second() : species) + "_planks"); }
        public Cell fence(long s, int a, int b, int d) { return c(species + "_fence"); }
        public Cell log(long s, int a, int b, int d, String axis) { return c(species + "_log", "axis=" + axis); }
        /** a barricade post: a log, or a piled stone where trees are scarce */
        Cell stake(long s) { return scarce() ? c(rubble) : log(s, 0, 0, 0, "y"); }
    }

    // ---------------------------------------------------------------- the bridge
    /** {@code top[s]}: dy of the top solid block (bed under water: negative; bank: 0 or more) at u = 0, row s; {@code D}: deck dy. */
    public record Bridge(int[] top, int D, long seed, String kind, Wood wood, double ruin) {
        int L() { return top.length; }
        boolean water(int s) { return top[s] < 0; }
    }

    public record Seg(int s0, int len, boolean span) {}

    public static int[] waterRange(int[] top) {
        int a = -1, b = -1;
        for (int s = 0; s < top.length; s++) if (top[s] < 0) { if (a < 0) a = s; b = s; }
        return a < 0 ? null : new int[]{a, b};
    }

    /** Pier / span layout over water rows a..b: an abutment pier at each end, piers of PIER rows, arches of about 7. */
    public static List<Seg> layout(int a, int b) {
        List<Seg> out = new ArrayList<>();
        int N = b - a + 1;
        if (N < 2 * PIER + 3) { out.add(new Seg(a, N, false)); return out; }
        int k = Math.max(1, Math.round((N - PIER) / (7f + PIER)));
        while (k > 1 && N - (k + 1) * PIER < 3 * k) k--;
        int spanTotal = N - (k + 1) * PIER, base = spanTotal / k, extra = spanTotal - base * k;
        int s = a;
        out.add(new Seg(s, PIER, false)); s += PIER;
        for (int i = 0; i < k; i++) {
            int len = base + (i >= (k - extra) / 2 && i < (k - extra) / 2 + extra ? 1 : 0);
            out.add(new Seg(s, len, true)); s += len;
            out.add(new Seg(s, PIER, false)); s += PIER;
        }
        return out;
    }

    /** Open height above the water (top air dy) at arch row j of an n-row span. */
    public static int openTop(int j, int n, int D) {
        int rise = Math.max(1, D - 4);
        return 1 + (int) Math.round(rise * Math.sin(Math.PI * (j + 0.5) / n));
    }

    public static Cell stairs(String stone, String facing) { return c(stone + "_stairs", "facing=" + facing + ";half=bottom"); }

    public static Grid bridge(Bridge p) {
        Grid g = new Grid();
        final int L = p.L(), D = p.D;
        int[] wr = waterRange(p.top);
        if (wr == null) throw new IllegalArgumentException("no water row");
        int wa = wr[0], wb = wr[1];
        final long seed = p.seed;
        final Cell M = c("stone_bricks");
        // ---- deck height per row: the arches at D, the approach rows climbing one per row from the ground
        int[] hh = new int[L];
        for (int s = wa; s <= wb; s++) hh[s] = D;
        for (int s = wa - 1; s >= 0; s--) hh[s] = Math.max(p.top[s], Math.min(hh[s + 1] + 1, Math.max(hh[s + 1] - 1, p.top[s])));
        for (int s = wb + 1; s < L; s++) hh[s] = Math.max(p.top[s], Math.min(hh[s - 1] + 1, Math.max(hh[s - 1] - 1, p.top[s])));
        for (int s = 0; s < L; s++) {
            if (s >= wa && s <= wb) continue;
            int hs = hh[s], t = p.top[s];
            String face = s < wa ? "s-" : "s+";                                   // stairs: low side outward
            for (int u = -BODY; u <= BODY; u++) {
                boolean edge = Math.abs(u) == BODY;
                int lo = t + 1;
                for (int y = lo; y <= hs - 1; y++) g.set(u, s, y, y == lo ? fill(M) : M);
                if (hs > t) g.set(u, s, hs, edge ? M : stairs("stone_brick", face));
                else if (!edge) g.set(u, s, hs, c("gravel"));
                for (int y = hs + 1; y <= Math.max(hs, t) + 3; y++) {
                    if (edge && y == hs + 1 && hs > t) g.set(u, s, y, M);        // parapet
                    else g.clear(u, s, y);
                }
            }
        }
        // ---- water rows: piers and arches
        List<Seg> segs = layout(wa, wb);
        for (Seg sg : segs) {
            for (int j = 0; j < sg.len; j++) {
                int s = sg.s0 + j;
                for (int u = -BODY; u <= BODY; u++) {
                    int bed = p.top[s];
                    if (sg.span) {
                        int ot = openTop(j, sg.len, D);
                        for (int y = ot + 1; y <= D - 1; y++) g.set(u, s, y, y == ot + 1 ? c("stone_bricks", "ring=1") : M);
                    } else {
                        for (int y = bed + 1; y <= D - 1; y++) g.set(u, s, y, y == bed + 1 ? fill(M) : M);
                    }
                    g.set(u, s, D, M);
                    if (Math.abs(u) == BODY) g.set(u, s, D + 1, M);               // parapet
                    else { g.clear(u, s, D + 1); g.clear(u, s, D + 2); }
                    g.clear(u, s, D + 2);
                }
                if (!sg.span && j == PIER / 2) {                                   // cutwaters, pointed on the pier's long faces
                    for (int sgn : new int[]{-1, 1}) {
                        for (int y = p.top[s] + 1; y <= 2; y++) g.set(sgn * 4, s, y, y == p.top[s] + 1 ? fill(M) : M);
                        for (int y = p.top[s] + 1; y <= 1; y++) g.set(sgn * 5, s, y, y == p.top[s] + 1 ? fill(M) : M);
                    }
                }
            }
        }
        // ---- the ancient era: ruin
        weatherDamage(g, p, segs, wa, wb, hh);
        return g;
    }

    // ---------------------------------------------------------------- damage + repair
    private static void weatherDamage(Grid g, Bridge p, List<Seg> segs, int wa, int wb, int[] hh) {
        final long seed = p.seed;
        final int D = p.D, L = p.L();
        final double R = p.ruin;
        final boolean ill = p.kind.equals(ILLAGER);
        // 1. collapse: the centre-most span (all rows when the bridge has several spans, the middle 60 % of a lone one)
        List<Seg> spans = new ArrayList<>();
        for (Seg s : segs) if (s.span) spans.add(s);
        List<int[]> gaps = new ArrayList<>();                          // fallen row ranges [c0, c1], inclusive
        if (!spans.isEmpty()) {
            Seg mid = spans.get(spans.size() / 2);
            int c0 = mid.s0, c1 = mid.s0 + mid.len - 1;
            if (spans.size() == 1) { int cut = Math.max(1, mid.len / 5); c0 += cut; c1 -= cut; }
            gaps.add(new int[]{c0, c1});
            if (ill && spans.size() >= 4) { Seg o = spans.get(spans.size() / 2 + 1 < spans.size() ? spans.size() / 2 + 1 : 0); if (o != mid && h(seed, 5, 5, 5) < 0.0) gaps.add(new int[]{o.s0 + 1, o.s0 + o.len - 2}); }
        }
        for (int[] gp : gaps) {
            for (int s = gp[0]; s <= gp[1]; s++) {
                int edge = Math.min(s - gp[0], gp[1] - s);
                double keep = edge == 0 ? 0.75 : edge == 1 ? 0.35 : edge == 2 ? 0.1 : 0;
                for (int u = -BODY - 1; u <= BODY + 1; u++) for (int y = 1; y <= D + 3; y++) {
                    if (g.get(u, s, y) == null) continue;
                    double hh2 = h(seed, s, y, u + 40);
                    if (!(y <= D - 1 && hh2 < keep * (1.0 - 0.15 * (y - 1)))) g.remove(u, s, y);
                }
                for (int y = -6; y <= 0; y++) for (int u = -BODY; u <= BODY; u++) g.remove(u, s, y);      // nothing under: water stays
            }
        }
        // 2. rubble on the bed (and a few blocks poking out beside the surviving piers)
        for (int[] gp : gaps) for (int s = gp[0] - 1; s <= gp[1] + 1; s++) for (int u = -BODY - 1; u <= BODY + 1; u++) {
            if (s < 0 || s >= L || p.top[s] >= 0 || h(seed, s, u, 91) > 0.42) continue;
            int bed = p.top[s], hgt = 1 + (int) (h(seed, s, u, 92) * 2);
            boolean beside = Math.abs(u) >= BODY && (s == gp[0] - 1 || s == gp[1] + 1 || h(seed, s, u, 93) < 0.3);
            for (int y = bed + 1; y <= bed + hgt; y++) {
                if (y > (beside ? 1 : -1)) break;
                Cell stone = c(h(seed, s, u, y) < 0.5 ? "mossy_cobblestone" : "cobblestone");
                g.set(u, s, y, y == bed + 1 ? fill(stone) : stone);   // the bed is measured mid-bridge and may lie lower out here (MM-361)
            }
        }
        // 3. parapet gaps and chipped deck edges (clumped runs, not single blocks)
        for (int s = 0; s < L; s++) for (int sgn : new int[]{-1, 1}) {
            int u = sgn * BODY;
            Cell par = g.get(u, s, hh[s] + 1);
            if (par != null && !par.air() && clump(seed, s, sgn, 3, 3) < R * 0.7) {
                g.remove(u, s, hh[s] + 1);
                if (g.get(u, s, hh[s]) != null && h(seed, s, sgn, 12) < R * 0.35 && s >= wa && s <= wb) g.remove(u, s, hh[s]);
            }
        }
        // 4. potholes in the standing deck (the retrofit patches them with planks; the illagers' craters stay)
        int holes = (int) Math.round(1 + 3 * R);
        List<int[]> patch = new ArrayList<>();
        for (int i = 0; i < holes; i++) {
            int s = 2 + (int) (h(seed, i, 7, 1) * (L - 4)), u0 = -1 + (int) (h(seed, i, 7, 2) * 3), len = 1 + (int) (h(seed, i, 7, 3) * 2), w = 2 + (int) (h(seed, i, 7, 4) * 2);
            boolean inGap = false;
            for (int[] gp : gaps) if (s >= gp[0] - 2 && s <= gp[1] + 2) inGap = true;
            if (inGap || s < wa - 1 && p.top[s] >= hh[s]) continue;
            for (int ds = 0; ds < len; ds++) for (int du = 0; du < w; du++) {
                int ss = s + ds, uu = u0 + du - 1;
                if (ss >= L || Math.abs(uu) > HALF) continue;
                if (ill) { if (uu * (h(seed, i, 7, 5) < 0.5 ? 1 : -1) < 1) continue; }   // a crater takes one half of the walkway; the other half stays whole
                if (g.get(uu, ss, hh[ss]) == null) continue;
                patch.add(new int[]{uu, ss, hh[ss]});
            }
        }
        for (int[] pt : patch) {
            g.remove(pt[0], pt[1], pt[2]);
            if (g.get(pt[0], pt[1], pt[2] - 1) != null && ill) g.remove(pt[0], pt[1], pt[2] - 1);
        }
        // 5. spandrel faces fall away in patches (the cobble core shows)
        for (int s = wa; s <= wb; s++) for (int sgn : new int[]{-1, 1}) for (int y = 1; y <= D - 1; y++) {
            int u = sgn * BODY;
            Cell x = g.get(u, s, y);
            if (x == null || x.air() || y == 0) continue;
            if (clump(seed, s, y * sgn, 7, 2) < R * 0.2 && g.get(u - sgn, s, y) != null) g.set(u, s, y, c("cobblestone"));
        }
        // 6. weather the stone
        double moss = 0.18 + 0.4 * R, crack = 0.1 + 0.25 * R, cob = 0.05 + 0.12 * R;
        List<long[]> upd = new ArrayList<>();
        Map<Long, Cell> next = new HashMap<>();
        for (Map.Entry<Long, Cell> en : g.m.entrySet()) {
            Cell x = en.getValue(), n = null;
            String id = x.id;
            boolean brick = id.equals("minecraft:stone_bricks"), st = id.equals("minecraft:stone_brick_stairs");
            if (brick || st) {
                long k = en.getKey();
                double r = h(seed, (int) (k >> 40), (int) (k >> 20 & 0xFFFFF), (int) (k & 0xFFFFF) + 7);
                String base = r < moss ? "mossy_stone_brick" : r < moss + crack ? "cracked" : r < moss + crack + cob ? "cobble" : "plain";
                String nid = brick ? switch (base) { case "mossy_stone_brick" -> "mossy_stone_bricks"; case "cracked" -> "cracked_stone_bricks"; case "cobble" -> r < moss + crack + cob / 2 ? "cobblestone" : "mossy_cobblestone"; default -> "stone_bricks"; }
                        : switch (base) { case "mossy_stone_brick" -> "mossy_stone_brick_stairs"; case "cobble" -> "cobblestone_stairs"; default -> "stone_brick_stairs"; };
                n = new Cell(B + nid, x.props.replace("ring=1", ""), x.fill);
            } else if (x.props.contains("ring=1")) n = new Cell(x.id, "", x.fill);
            if (n != null) next.put(en.getKey(), n);
        }
        g.m.putAll(next);
        dropHanging(g, p.top);
        // 7. moss carpet on the old deck
        for (int s = 0; s < L; s++) for (int u = -BODY; u <= BODY; u++) {
            Cell d = g.get(u, s, hh[s]);
            if (d == null || d.air() || g.get(u, s, hh[s] + 1) != null || h(seed, s, u, 44) > 0.07 * (0.5 + R)) continue;
            g.set(u, s, hh[s] + 1, c("moss_carpet"));
        }
        // ---- the later era
        if (ill) illagerRepair(g, p, gaps, patch, wa, wb, hh); else retrofit(g, p, gaps, patch, wa, wb, hh);
    }

    /** Stones the collapse left with nothing holding them (no face-to-face path to the bed or bank) fall away. */
    private static void dropHanging(Grid g, int[] top) {
        java.util.Set<Long> held = new java.util.HashSet<>();
        java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
        List<int[]> all = new ArrayList<>();
        g.each((x, z, y, c) -> {
            if (c.air()) return;
            int[] q = {x, z, y};
            all.add(q);
            if (z >= 0 && z < top.length && y <= top[z] + 1 && held.add(Grid.key(x, z, y))) todo.add(q);
        });
        while (!todo.isEmpty()) {
            int[] q = todo.poll();
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                int x = q[0] + d[0], z = q[1] + d[1], y = q[2] + d[2];
                if (g.solid(x, z, y) && held.add(Grid.key(x, z, y))) todo.add(new int[]{x, z, y});
            }
        }
        for (int[] q : all) if (!held.contains(Grid.key(q[0], q[1], q[2]))) g.remove(q[0], q[1], q[2]);
    }

    /** Smooth 0..1 noise over runs of about {@code run} rows, so breaks come in stretches. */
    public static double clump(long seed, int s, int b, int salt, int run) {
        double a = h(seed, s / run, b, salt), c = h(seed, s / run + 1, b, salt), t = (s % run) / (double) run;
        return a * (1 - t) + c * t;
    }

    /** The competent later hand: log stringers and bents, a plank deck, fence rails, patches over every pothole, rails where the stone went. */
    private static void retrofit(Grid g, Bridge p, List<int[]> gaps, List<int[]> patch, int wa, int wb, int[] hh) {
        final long seed = p.seed;
        final int D = p.D, L = p.L();
        final Wood w = p.wood;
        for (int[] pt : patch) g.set(pt[0], pt[1], pt[2], w.planks(seed, pt[0], pt[1], 0));
        for (int[] gp : gaps) {
            int c0 = gp[0], c1 = gp[1];
            for (int s = c0; s <= c1; s++) {
                for (int u : new int[]{-2, 0, 2}) g.set(u, s, D - 1, w.log(seed, 0, 0, 0, "s"));
                for (int u = -2; u <= 2; u++) g.set(u, s, D, w.planks(seed, 0, 0, 0));
                for (int sgn : new int[]{-1, 1}) {
                    g.set(sgn * 3, s, D, w.log(seed, 0, 0, 0, "s"));
                    g.set(sgn * 3, s, D + 1, w.fence(seed, 0, 0, 0));
                    for (int y = D + 2; y <= D + 3; y++) g.clear(sgn * 3, s, y);
                }
                for (int u = -2; u <= 2; u++) { g.clear(u, s, D + 1); g.clear(u, s, D + 2); }
            }
            // mid bents when the opening is long: two posts on a stone footing, cap log, brace
            int len = c1 - c0 + 1;
            List<Integer> bents = new ArrayList<>();
            if (len >= 8) bents.add(c0 + len / 2);
            if (len >= 13) { bents.clear(); bents.add(c0 + len / 3); bents.add(c0 + 2 * len / 3); }
            for (int s : bents) {
                int bed = p.top[s];
                int base = Math.max(bed + 1, D - 2 - 6);
                for (int u : new int[]{-2, 2}) {
                    for (int y = bed + 1; y < base; y++) g.set(u, s, y, y == bed + 1 ? fill(c("mossy_cobblestone")) : c("cobblestone"));
                    for (int y = base; y <= D - 3; y++) g.set(u, s, y, w.log(seed, 0, 0, 0, "y"));
                }
                for (int u = -2; u <= 2; u++) g.set(u, s, D - 2, w.log(seed, 0, 0, 0, "u"));
                g.set(-1, s, D - 3, w.fence(seed, 0, 0, 0)); g.set(1, s, D - 3, w.fence(seed, 0, 0, 0)); g.set(0, s, D - 4, w.fence(seed, 0, 0, 0));
            }
            // log corbels bracing the stringers into each pier face
            for (int s : new int[]{c0 - 1, c1 + 1}) for (int u : new int[]{-2, 2}) {
                if (s < 0 || s >= L) continue;
                int dir = s < c0 ? -1 : 1;
                g.set(u, s, D - 2, w.log(seed, 0, 0, 0, "s"));
                g.set(u, s + dir * -1, D - 2, w.log(seed, 0, 0, 0, "s"));
            }
        }
        // rails where the stone parapet is gone, on the bridge proper and on the approaches
        for (int s = 0; s < L; s++) for (int sgn : new int[]{-1, 1}) {
            int u = sgn * BODY;
            if (g.get(u, s, hh[s] + 1) == null && g.get(u, s, hh[s]) != null && !g.get(u, s, hh[s]).air() && h(seed, s, sgn, 61) < 0.9) {
                g.set(u, s, hh[s] + 1, w.fence(seed, 0, 0, 0));
                // a timber coping log on the chipped edge keeps the fence posts seated
            }
        }
    }

    /** The hurried hand: narrow scrap planks across the gap, scrap fence, ladders, scorched craters. */
    private static void illagerRepair(Grid g, Bridge p, List<int[]> gaps, List<int[]> patch, int wa, int wb, int[] hh) {
        final long seed = p.seed;
        final int D = p.D, L = p.L();
        final Wood w = p.wood;
        for (int[] pt : patch) {                                     // craters: scorch ring around, rubble in the bottom, no patch
            int u = pt[0], s = pt[1];
            for (int du = -1; du <= 1; du++) for (int ds = -1; ds <= 1; ds++) {
                Cell n = g.get(u + du, s + ds, pt[2]);
                if (n != null && !n.air() && h(seed, u + du, s + ds, 71) < 0.5) g.set(u + du, s + ds, pt[2], c(h(seed, u + du, s + ds, 72) < 0.5 ? "gravel" : "coarse_dirt"));
            }
        }
        for (int[] gp : gaps) {
            int c0 = gp[0], c1 = gp[1];
            for (int s = c0; s <= c1; s++) {
                for (int u = -1; u <= 1; u++) g.set(u, s, D, w.scrap(seed, u, s, 1));
                for (int u : new int[]{-2, 2}) if (!w.scarce() && h(seed, u, s, 2) < 0.65) g.set(u, s, D, w.scrap(seed, u, s, 3));
                for (int u : new int[]{-1, 1}) if (s == c0 || s == c1 || (s - c0) % 3 == 0) g.set(u, s, D - 1, w.log(seed, u, s, 4, "s"));
                if ((s - c0) % 2 == 0) for (int u : new int[]{-1, 1}) g.set(u, s, D - 1, w.log(seed, u, s, 5, "u"));
                if (h(seed, s, 0, 6) < 0.5 && g.solid(-2, s, D)) g.set(-2, s, D + 1, w.fence(seed, s, 0, 7));   // handrail on one side more than the other, with holes; only where a plank carries it
                if (h(seed, s, 1, 6) < 0.75 && g.solid(2, s, D)) g.set(2, s, D + 1, w.fence(seed, s, 1, 7));
                for (int y = D + 1; y <= D + 2; y++) for (int u = -1; u <= 1; u++) g.clear(u, s, y);
                for (int sg : new int[]{-1, 1}) { g.clear(sg * 3, s, D + 1); }
            }
        }
        // scrap fence on the surviving parapet gaps, one in three, and a stray log across a pothole edge
        for (int s = 0; s < L; s++) for (int sgn : new int[]{-1, 1}) {
            int u = sgn * BODY;
            if (g.get(u, s, hh[s] + 1) == null && g.get(u, s, hh[s]) != null && !g.get(u, s, hh[s]).air() && h(seed, s, sgn, 62) < 0.35)
                g.set(u, s, hh[s] + 1, w.fence(seed, s, sgn, 9));
        }
        // ladders last, so nothing refills their exit: down from the deck edge to the water, only where the stone behind is whole all the way
        for (int[] gp : gaps) {
            int c0 = gp[0], c1 = gp[1];
            int first = h(seed, 9, 9, 9) < 0.5 ? 1 : -1, ls = -1, face = 0;
            for (int s : new int[]{c0 - 2, c1 + 2, c0 - 1, c1 + 1}) for (int f : new int[]{first, -first}) {
                if (face != 0 || s < wa || s > wb) continue;
                boolean whole = true;
                for (int y = 0; y <= D; y++) if (!g.solid(f * 3, s, y)) whole = false;
                if (whole) { ls = s; face = f; }
            }
            if (face == 0) continue;
            int lu = face * 4;
            for (int y = 0; y <= D; y++) g.set(lu, ls, y, c("ladder", "facing=" + (face > 0 ? "u+" : "u-")));
            g.remove(face * 3, ls, D + 1);
            g.clear(lu, ls, D + 1);
            for (int y = D + 2; y <= D + 3; y++) { g.clear(face * 3, ls, y); g.clear(lu, ls, y); }
            g.clear(face * 3, ls + 1, D + 1); g.clear(face * 3, ls - 1, D + 1);
        }
    }

    // ---------------------------------------------------------------- camp parts (local frame, y 0 = the first block above the floor)
    private static final String[] WOOL = {"red", "brown", "gray", "black", "green", "orange", "light_gray", "blue", "purple", "cyan"};   // never white
    public static String wool(long seed, int i) { return WOOL[(int) (h(seed, i, 3, 3) * WOOL.length) % WOOL.length]; }

    /** A-frame tent, w 5 across (x -2..2) and d rows deep (z 0..d-1); the open end faces -z. */
    public static Grid tent(long seed, int d, int variant, Wood w) {
        Grid g = new Grid();
        String col = wool(seed, 1), col2 = wool(seed, 2);
        for (int z = 0; z < d; z++) {
            boolean back = z == d - 1, front = z == 0, post = front || back || z == d / 2;
            for (int x = -2; x <= 2; x++) for (int y = 0; y <= 4; y++) g.clear(x, z, y);
            g.set(-2, z, 0, fill(c("coarse_dirt"))); g.set(2, z, 0, fill(c("coarse_dirt")));
            for (int x = -1; x <= 1; x++) g.set(x, z, 0, fill(h(seed, x, z, 4) < 0.5 ? c("podzol", "snowy=false") : c("coarse_dirt")));
            // roof panels (x +-1 at y 2, x +-2 at y 1), ridge at (0, 3)
            for (int sg : new int[]{-1, 1}) {
                g.set(sg * 2, z, 1, c(col + "_wool"));
                g.set(sg * 2, z, 2, c((z % 3 == 1 ? col2 : col) + "_wool"));
                g.set(sg, z, 3, c(col + "_wool"));
                if (post) { g.set(sg * 2, z, 1, w.log(seed, 0, 0, 0, "y")); g.set(sg * 2, z, 2, w.log(seed, 0, 0, 0, "y")); }
            }
            g.set(0, z, 4, post ? w.log(seed, 0, 0, 0, "z".equals("z") ? "s" : "y") : c(col + "_wool"));
            if (back) for (int x = -1; x <= 1; x++) for (int y = 1; y <= 2; y++) g.set(x, z, y, c(col + "_wool"));
            if (back) g.set(0, z, 3, c(col + "_wool"));
            // the lived-in inside
            if (!back && !front) { if (z == 2) g.set(-1, z, 1, c(col2 + "_carpet")); if (z == 2) g.set(-1, z, 0, fill(c(col2 + "_wool"))); }
        }
        // guy posts
        for (int sg : new int[]{-1, 1}) { g.set(sg * 3, 0, 1, fill(w.fence(seed, 0, 0, 0))); g.set(sg * 3, 0, 2, w.fence(seed, 0, 0, 0)); g.set(sg * 3, 0, 3, c("lantern", "hanging=false")); }
        if (d >= 5) { g.set(1, d - 2, 1, c("barrel", "facing=up")); g.set(1, d - 3, 1, c("chest", "facing=u-;loot=tradewind_canal_villages:chests/illager_bridge")); }
        return g;
    }

    /** Watchtower: corner logs, a central ladder pole, fenced platform at y 8 with a roof; ladder on the -z face. Legs at (+-1,+-1). */
    public static Grid tower(long seed, int height, Wood w) {
        Grid g = new Grid();
        int H = Math.min(5, Math.max(5, height));   // stilt limit 8 (docs/research/2026-12-09-realistic-spans.md): pole = H + platform + post, +1 for a slope under the fill
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y <= H + 7; y++) g.clear(x, z, y);
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) for (int y = 0; y <= H - 1; y++) g.set(x, z, y, y == 0 ? fill(w.log(seed, 0, 0, 0, "y")) : w.log(seed, 0, 0, 0, "y"));
        for (int y = 0; y <= H - 1; y++) g.set(0, 0, y, y == 0 ? fill(w.planks(seed, 0, 0, 0)) : w.planks(seed, 0, 0, 0));
        for (int y = 0; y <= H + 1; y++) g.set(0, -1, y, c("ladder", "facing=s-"));
        g.set(0, 0, H + 1, w.planks(seed, 0, 0, 0));
        int[] braceY = {2, H - 2};
        for (int by : braceY) {
            for (int sg : new int[]{-1, 1}) { g.set(0, sg, by, sg > 0 || by != 2 ? w.fence(seed, 0, 0, 0) : w.fence(seed, 0, 0, 0)); g.set(sg, 0, by, w.fence(seed, 0, 0, 0)); }
            g.set(0, -1, by, c("ladder", "facing=s-"));
        }
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (!(x == 0 && z == -1)) g.set(x, z, H, w.scrap(seed, x, z, 1));
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            boolean rim = Math.abs(x) == 2 || Math.abs(z) == 2;
            if (rim && !(x == 0 && z == -2) ) g.set(x, z, H + 1, w.fence(seed, 0, 0, 0));
        }
        for (int x : new int[]{-2, 2}) for (int z : new int[]{-2, 2}) for (int y = H + 2; y <= H + 3; y++) g.set(x, z, y, w.fence(seed, 0, 0, 0));
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (Math.abs(x) + Math.abs(z) < 6) g.set(x, z, H + 4, c(w.species() + "_slab", "type=bottom"));
        g.set(0, 2, H + 1, c("lantern", "hanging=false"));
        g.set(2, 2, H + 4, w.planks(seed, 0, 0, 0));   // the mast's foot: a full block in the slab roof, so the post stands in no hole
        g.set(2, 2, H + 5, w.fence(seed, 0, 0, 0));
        g.set(2, 2, H + 6, c("$windflag", "rotation=4"));   // the raiders' face on every tower (Conner 2026-12-21), no static banner (MM-D593)
        return g;
    }

    /** Barricade across the road end with a 3-wide chicane gap at x 1..3: stakes (logs topped with fence), a cheval-de-frise behind. */
    public static Grid barricade(long seed, Wood w) {
        Grid g = new Grid();
        for (int x = -4; x <= 4; x++) for (int z = -1; z <= 3; z++) for (int y = 0; y <= 4; y++) g.clear(x, z, y);
        for (int x = -4; x <= 0; x++) {
            int top = 2 + (int) (h(seed, x, 0, 1) * 2);
            for (int y = 0; y < top; y++) g.set(x, 0, y, y == 0 ? fill(w.stake(seed)) : w.stake(seed));
            g.set(x, 0, top, w.fence(seed, 0, 0, 0));
            if (x % 2 == 0) g.set(x, 0, top + 1, w.fence(seed, 0, 0, 0));
        }
        for (int x = -4; x <= -1; x++) g.set(x, 1, 1, w.scarce() ? c(w.rubble()) : w.log(seed, x, 1, 2, "u"));
        for (int x = -4; x <= -1; x += 2) { g.set(x, 1, 2, w.fence(seed, 0, 0, 0)); g.set(x, 2, 2, w.fence(seed, 0, 0, 0)); g.set(x, 2, 1, w.scrap(seed, x, 2, 3)); }
        g.set(-4, 2, 0, fill(c("hay_block", "axis=y")));
        g.set(0, 2, 0, fill(c("barrel", "facing=up")));
        for (int x = 1; x <= 3; x++) for (int z = 0; z <= 0; z++) { g.set(x, z, -1, fill(c("gravel"))); }
        return g;
    }

    /** Camp fire with log seats, barrels and a hay bale; 5 x 5, centre (0,0). */
    public static Grid fire(long seed, Wood w) {
        Grid g = new Grid();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 0; y <= 4; y++) g.clear(x, z, y);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) g.set(x, z, -1, fill(h(seed, x, z, 1) < 0.5 ? c("coarse_dirt") : c("gravel")));
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (Math.abs(x) + Math.abs(z) == 2 || Math.abs(x) + Math.abs(z) == 1) g.set(x, z, -1, c(h(seed, x, z, 2) < 0.5 ? "cobblestone" : "mossy_cobblestone"));
        g.set(0, 0, -1, fill(c("cobblestone")));
        g.set(0, 0, 0, c("campfire", "lit=true;facing=s+"));
        g.set(-2, 0, 0, c(w.species() + "_stairs", "facing=u+;half=bottom")); g.set(2, 0, 0, c(w.species() + "_stairs", "facing=u-;half=bottom"));
        g.set(0, -2, 0, c(w.species() + "_stairs", "facing=s+;half=bottom")); g.set(0, 2, 0, c(w.species() + "_log", "axis=u"));
        g.set(2, 2, 0, fill(c("barrel", "facing=up"))); g.set(-2, 2, 0, fill(c("barrel", "facing=up"))); g.set(-2, 1, 0, c("hay_block", "axis=y"));
        g.set(1, -1, 1, c("$spawn:pillager")); g.set(-1, -1, 1, c("$spawn:pillager")); g.set(0, 1, 1, c("$spawn:vindicator"));
        g.set(-1, 1, 1, c("$spawn:pillager")); g.set(1, 1, 1, c("$spawn:vindicator")); g.set(0, -2, 1, c("$spawn:captain"));
        return g;
    }

    /** Iron-bar cage 3x3x3 on planks, a captive villager inside and a second door-less cell; with the loot cart next to it. */
    public static Grid cage(long seed, Wood w) {
        Grid g = new Grid();
        for (int x = -2; x <= 5; x++) for (int z = -2; z <= 3; z++) for (int y = 0; y <= 5; y++) g.clear(x, z, y);
        for (int x = 0; x <= 2; x++) for (int z = 0; z <= 2; z++) {
            g.set(x, z, 0, fill(w.planks(seed, 0, 0, 0)));
            for (int y = 1; y <= 3; y++) {
                boolean wall = x == 0 || x == 2 || z == 0 || z == 2;
                if (wall && !(x == 1 && z == 0 && y <= 2)) g.set(x, z, y, c("iron_bars"));
            }
            g.set(x, z, 4, c(w.species() + "_slab", "type=bottom"));
        }
        for (int[] e : new int[][]{{0, 0}, {2, 0}, {0, 2}, {2, 2}}) for (int y = 1; y <= 3; y++) g.set(e[0], e[1], y, w.log(seed, 0, 0, 0, "y"));
        g.set(1, 0, 1, c(w.species() + "_door", "facing=s-;half=lower;hinge=left;open=false")); g.set(1, 0, 2, c(w.species() + "_door", "facing=s-;half=upper;hinge=left;open=false"));
        g.set(1, -1, 0, fill(c(w.species() + "_slab", "type=bottom")));
        g.clear(1, -1, 1); g.clear(1, -1, 2);
        // loot cart: bed on two wheels, chest and barrel, tongue
        for (int x = 3; x <= 5; x++) for (int z = 0; z <= 1; z++) { g.set(x, z, 1, c(w.species() + "_planks")); g.clear(x, z, 2); }
        g.set(4, -1, 0, c(w.species() + "_trapdoor", "facing=s+;half=bottom;open=true")); g.set(4, 2, 0, c(w.species() + "_trapdoor", "facing=s-;half=bottom;open=true"));
        g.set(4, 0, 2, c("chest", "facing=s-;loot=tradewind_canal_villages:chests/illager_bridge")); g.set(5, 1, 2, c("barrel", "facing=up")); g.set(3, 1, 2, c("hay_block", "axis=y"));
        g.set(3, -1, 1, c(w.species() + "_fence")); g.set(3, -2, 1, c(w.species() + "_fence"));
        g.set(4, 0, 0, c(w.species() + "_log", "axis=s")); g.set(4, 1, 0, c(w.species() + "_log", "axis=s"));
        return g;
    }

    /** The remains of a razed village house: foundation outline, burnt corner stubs, ash and a floor patch, a chimney stack. */
    public static Grid razedHouse(long seed, int w, int d) {
        Grid g = new Grid();
        for (int x = -1; x <= w; x++) for (int z = -1; z <= d; z++) for (int y = 0; y <= 5; y++) g.clear(x, z, y);
        for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
            boolean rim = x == 0 || z == 0 || x == w - 1 || z == d - 1;
            double r = h(seed, x, z, 1);
            if (rim) {
                boolean door = z == 0 && x == w / 2;
                if (door) { g.set(x, z, -1, fill(c("cobblestone"))); continue; }
                g.set(x, z, -1, fill(c(r < 0.4 ? "mossy_cobblestone" : r < 0.65 ? "cobblestone" : "stone_bricks")));
                if (r > 0.55 && h(seed, x, z, 2) < 0.6) g.set(x, z, 0, c(r < 0.8 ? "mossy_cobblestone" : "cracked_stone_bricks"));
                boolean corner = (x == 0 || x == w - 1) && (z == 0 || z == d - 1);
                if (corner) { int hgt = 1 + (int) (h(seed, x, z, 3) * 4); for (int y = 0; y < hgt; y++) g.set(x, z, y, c("$burnt_log", "axis=y")); }
                else if (h(seed, x, z, 4) < 0.25) g.set(x, z, 0, c("$burnt_planks"));
            } else {
                if (r < 0.3) g.set(x, z, -1, fill(c("$burnt_planks"))); else if (r < 0.6) { g.set(x, z, -1, fill(c("coarse_dirt"))); if (r < 0.45) g.set(x, z, 0, c("$ash")); }
                else g.set(x, z, -1, fill(c(r < 0.8 ? "gravel" : "dirt")));
            }
        }
        // chimney / hearth stack on one gable
        int hx = w - 2, hz = d - 2;
        for (int y = 0; y < 3 + (int) (h(seed, 8, 8, 8) * 3); y++) g.set(hx, hz, y, c(y < 2 ? "cobblestone" : "mossy_cobblestone"));
        return g;
    }

    /** Razed village well / square with a charred post and an ominous banner planted by the occupying illagers. */
    public static Grid razedWell(long seed, Wood w) {
        Grid g = new Grid();
        for (int x = -1; x <= 5; x++) for (int z = -1; z <= 5; z++) for (int y = 0; y <= 5; y++) g.clear(x, z, y);
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) {
            boolean wellRim = x >= 1 && x <= 3 && z >= 1 && z <= 3 && !(x == 2 && z == 2);
            double r = h(seed, x, z, 11);
            if (x == 2 && z == 2) {
                g.set(x, z, -1, fill(c("mossy_cobblestone")));
            } else if (wellRim) {
                g.set(x, z, -1, fill(c(r < 0.5 ? "mossy_cobblestone" : "cobblestone")));
                if (r < 0.7) g.set(x, z, 0, c(r < 0.35 ? "cobblestone" : "cracked_stone_bricks"));
            } else {
                g.set(x, z, -1, fill(c(r < 0.55 ? "gravel" : r < 0.8 ? "coarse_dirt" : "$burnt_planks")));
                if (r > 0.85) g.set(x, z, 0, c("$ash"));
            }
        }
        g.set(1, 1, 1, c("$burnt_log", "axis=y"));
        g.set(1, 1, 2, c("$burnt_log", "axis=y"));
        g.set(1, 1, 3, c(w.species() + "_fence"));
        g.set(3, 3, 1, c("mossy_cobblestone"));
        return g;
    }

    public static Grid shifted(Grid g, int dy) {
        Grid o = new Grid();
        g.each((x, z, y, c) -> o.set(x, z, y + dy, c));
        return o;
    }

    /**
     * Restores an illager-held bridge crossing to the plain timber retrofit once the outpost is cleared (Q114 A):
     * rebuilds the blown span and craters as a uniform biome-wood retrofit bridge, and marks every illager-added
     * block (ladders, stray scrap fences) absent from the retrofit as {@link #AIR} so callers remove it.
     */
    public static Grid restoredBridge(int[] top, int D, long seed, String wood, double ruin) {
        Grid ill = bridge(new Bridge(top, D, seed, ILLAGER, Wood.of(wood), ruin));
        Wood plain = Wood.of(wood);
        Grid ret = bridge(new Bridge(top, D, seed, RETROFIT, plain, ruin));
        int L = top.length;
        int[] wr = waterRange(top);
        int wa = wr == null ? 0 : wr[0], wb = wr == null ? -1 : wr[1];
        int[] hh = new int[L];
        for (int s = wa; s <= wb; s++) hh[s] = D;
        for (int s = wa - 1; s >= 0; s--) hh[s] = Math.max(top[s], Math.min(hh[s + 1] + 1, Math.max(hh[s + 1] - 1, top[s])));
        for (int s = wb + 1; s < L; s++) hh[s] = Math.max(top[s], Math.min(hh[s - 1] + 1, Math.max(hh[s - 1] - 1, top[s])));
        for (int s = 0; s < L; s++) {
            for (int u = -HALF; u <= HALF; u++) {
                Cell deck = ret.get(u, s, hh[s]);
                if (deck == null || deck.air()) ret.set(u, s, hh[s], plain.planks(seed, u, s, 0));
                ret.clear(u, s, hh[s] + 1);
                ret.clear(u, s, hh[s] + 2);
            }
        }
        ill.each((x, z, y, c) -> {
            if (!c.air() && !c.id().startsWith("$") && ret.get(x, z, y) == null) ret.clear(x, z, y);
        });
        return ret;
    }

    // ---------------------------------------------------------------- debug
    public static String dump(Grid g, int axisZ) {
        int minx = 999, maxx = -999, minz = 999, maxz = -999, miny = 999, maxy = -999;
        List<int[]> pts = new ArrayList<>();
        final int[][] b = new int[1][];
        g.each((x, z, y, ce) -> pts.add(new int[]{x, z, y}));
        for (int[] q : pts) { minx = Math.min(minx, q[0]); maxx = Math.max(maxx, q[0]); minz = Math.min(minz, q[1]); maxz = Math.max(maxz, q[1]); miny = Math.min(miny, q[2]); maxy = Math.max(maxy, q[2]); }
        StringBuilder sb = new StringBuilder();
        // side view: rows = y (top first), columns = z, taking the first solid cell at x = 0
        for (int y = maxy; y >= miny; y--) {
            sb.append(String.format("%3d ", y));
            for (int z = minz; z <= maxz; z++) {
                Cell ce = g.get(axisZ, z, y);
                sb.append(ce == null || ce.air() ? '.' : ce.id.contains("planks") ? 'p' : ce.id.contains("log") ? 'L' : ce.id.contains("fence") ? '#' : ce.id.contains("stairs") ? '>' : ce.id.contains("scaffolding") ? 'S' : ce.id.contains("ladder") ? 'H' : ce.id.contains("cobble") ? 'c' : '@');
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
