package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.BridgeGen.Cell;
import io.github.connerkward.tradewindlib.BridgeGen.Grid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.connerkward.tradewindlib.BridgeGen.AIR;
import static io.github.connerkward.tradewindlib.BridgeGen.c;

/**
 * The shared bridge kit (docs/design/2026-12-22-bridge-kit.md; MM-D758): ask {@link #build} for a bridge over a measured crossing and get the blocks
 * or a plain refusal. Pure Java, no Minecraft classes, on the {@link BridgeGen} {@link Grid} and {@link Cell}.
 *
 * <p>Frame: u across the deck (0 and clear+1 are the rail columns, 1..clear is the walkway), s along the crossing (row 0 is the first bank row of the
 * request), y up with y 0 = the water block (the same y as {@link BridgeGen}). {@code top[s]} = y of the top solid block of row s: below 0 = water over a
 * bed at that y, 0 or more = bank. The grid never writes at or below {@code top[s]} (nothing dug, no water filled) except slim piers standing on the bed.</p>
 */
public final class BridgeKit {
    private BridgeKit() {}

    public enum Use { FOOT, HORSE }
    public enum Role { LANDMARK, ORDINARY }

    /** form ids: SLAB = the creekside slab (landmark, water 1..3); ARCH = the creekside arch (landmark, 4+); PLANK = flat plank footbridge;
     *  TIMBER = log beams and plank deck on slim bents; LOWARCH = low stone bridge of several small arches on slim piers. */
    public static final String SLAB = "slab", ARCH = "arch", PLANK = "plank", TIMBER = "timber", LOWARCH = "lowarch";
    public static final double ORDINARY_CAP = .4;
    public static final int MAX_WATER = 40, MIN_BANK = 2;
    public static final int FOOT_CLEAR = 3, FOOT_CLEAR_PLAIN = 2, HORSE_CLEAR = 5, HORSE_CLEAR_PLAIN = 4;   // a wagon needs 4 clear (MM-D389)

    /** The village's blocks by role: stone (body), aged (moss share), alt, ring (arch ring), and the wood. Names without namespace. */
    public record Palette(String stone, String aged, String alt, String ring, String planks, String log, String woodSlab, String woodStairs,
                          String fence, String wall, String light) {
        /** From a tradewind palette's roles (Palettes.roles): stone, stone_aged, stone_alt, planks, log, slab, stairs, fence, wall, light. */
        public static Palette of(Map<String, String> r) {
            String stone = shaped(r.get("stone")) ? r.get("stone") : "stone_bricks";
            String aged = shaped(r.get("stone_aged")) ? r.get("stone_aged") : stone;
            String alt = shaped(r.get("stone_alt")) ? r.get("stone_alt") : stone;
            return new Palette(stone, aged, alt, alt, r.getOrDefault("planks", "oak_planks"), r.getOrDefault("log", "oak_log"), r.getOrDefault("slab", "oak_slab"),
                    r.getOrDefault("stairs", "oak_stairs"), r.getOrDefault("fence", "oak_fence"), r.getOrDefault("wall", "cobblestone_wall"), r.getOrDefault("light", "torch"));
        }
    }

    /** What a landmark leaves for the ordinary bridges of its village to continue; plain strings and numbers, so a caller can keep it in its saved data. */
    public record LandmarkStyle(String form, Palette palette, int clear, double rise, int arches, double crown) {}

    /**
     * @param top   per row, dy of the top solid block (see class doc); one run of water rows, at least {@link #MIN_BANK} bank rows each side
     * @param grand 0..1: 0 = humble (hamlet/village in bridge_look.json), 1 = monumental; see {@link #grandness}
     * @param landmark the village's landmark style, or null (none yet, or this is the landmark)
     * @param hx,hy,hz world position of grid (u 0, y 0, s 0), used only to hash the stone mix (the landmark matches the creekside builder block for block); 0 if unknown
     */
    public record Request(int[] top, Palette palette, double grand, Use use, Role role, LandmarkStyle landmark, long seed, int hx, int hy, int hz) {}

    /** @param grid null when refused; refusal says why in words */
    public record Result(Grid grid, String refusal, String form, LandmarkStyle style, int clear, int rows, double[] deck, int rampRows) {
        public boolean ok() { return grid != null; }
        /** u of the centre line of the walkway: put this u on the measured crossing line */
        public int anchorU() { return (clear + 1) / 2; }
        public int width() { return clear + 2; }
    }

    /** 0..1 from the village's building count on bridge_look.json's tiers: hamlet 12, village 40, town 110 (city and more = 1). */
    public static double grandness(int buildings) { return Math.max(0, Math.min(1, buildings / 110.0)); }

    // ------------------------------------------------------------------ the table of sizes
    public static String formFor(Role role, int water, double grand, LandmarkStyle landmark) {
        if (role == Role.LANDMARK) return water <= 3 ? SLAB : ARCH;
        if (water <= 5) return PLANK;
        if (water <= 8) return TIMBER;
        if (water <= 16 && landmark == null && grand < .35) return TIMBER;
        return LOWARCH;
    }

    public static int clearFor(Use use, Role role, double grand) {
        if (use == Use.HORSE) return role == Role.LANDMARK ? HORSE_CLEAR : HORSE_CLEAR_PLAIN;
        return role == Role.LANDMARK ? FOOT_CLEAR : FOOT_CLEAR_PLAIN;
    }

    /** Bank rows a bridge of this kind needs on each side of the water (measure at least this many before asking). */
    public static int bankRowsNeeded(int water, Use use, Role role, double grand, LandmarkStyle landmark) {
        int[] top = new int[water + 28];
        for (int s = 0; s < top.length; s++) top[s] = s >= 14 && s < 14 + water ? -1 : 0;
        Result r = build(new Request(top, Palette.of(Map.of("stone", "cobblestone", "stone_aged", "mossy_cobblestone", "stone_alt", "andesite")), grand, use, role, landmark, 1, 0, 0, 0));
        return r.ok() ? Math.max(MIN_BANK, r.rampRows()) : -1;
    }

    // ------------------------------------------------------------------ the stone shapes
    private static final Map<String, String[]> SHAPES = new HashMap<>();
    static {
        String[][] t = {{"cobblestone", "cobblestone_stairs", "cobblestone_slab"}, {"mossy_cobblestone", "mossy_cobblestone_stairs", "mossy_cobblestone_slab"},
                {"stone", "stone_stairs", "stone_slab"}, {"smooth_stone", "stone_stairs", "smooth_stone_slab"}, {"andesite", "andesite_stairs", "andesite_slab"},
                {"diorite", "diorite_stairs", "diorite_slab"}, {"granite", "granite_stairs", "granite_slab"}, {"tuff", "tuff_stairs", "tuff_slab"},
                {"stone_bricks", "stone_brick_stairs", "stone_brick_slab"}, {"mossy_stone_bricks", "mossy_stone_brick_stairs", "mossy_stone_brick_slab"},
                {"deepslate_bricks", "deepslate_brick_stairs", "deepslate_brick_slab"}, {"deepslate_tiles", "deepslate_tile_stairs", "deepslate_tile_slab"},
                {"cobbled_deepslate", "cobbled_deepslate_stairs", "cobbled_deepslate_slab"}, {"mud_bricks", "mud_brick_stairs", "mud_brick_slab"},
                {"sandstone", "sandstone_stairs", "sandstone_slab"}, {"smooth_sandstone", "smooth_sandstone_stairs", "smooth_sandstone_slab"},
                {"cut_sandstone", "sandstone_stairs", "cut_sandstone_slab"}, {"red_sandstone", "red_sandstone_stairs", "red_sandstone_slab"},
                {"cut_red_sandstone", "red_sandstone_stairs", "cut_red_sandstone_slab"}, {"smooth_red_sandstone", "smooth_red_sandstone_stairs", "smooth_red_sandstone_slab"}};
        for (String[] r : t) SHAPES.put(r[0], r);
    }
    static boolean shaped(String id) { return id != null && SHAPES.containsKey(id.substring(id.indexOf(':') + 1)); }
    /** {block, stairs, slab} of a stone block, or null for one that has no stairs (then the caller falls back to the palette's stone). */
    static String[] shape(String id) { return SHAPES.get(id.substring(id.indexOf(':') + 1)); }

    // ------------------------------------------------------------------ the builder
    public static Result build(Request q) {
        String why = check(q);
        if (why != null) return refuse(why);
        int[] top = q.top();
        int wa = -1, wb = -1;
        for (int s = 0; s < top.length; s++) if (top[s] < 0) { if (wa < 0) wa = s; wb = s; }
        int water = wb - wa + 1;
        Role role = q.role();
        double grand = Math.max(0, Math.min(1, q.grand()));
        double g = role == Role.ORDINARY ? Math.min(grand, ORDINARY_CAP) : grand;       // an ordinary bridge never reaches the landmark's pitch
        String form = formFor(role, water, g, q.landmark());
        Palette pal = role == Role.ORDINARY && q.landmark() != null ? q.landmark().palette() : q.palette();
        Build b = new Build(q, pal, top, wa, wb, form, g);
        String err = b.run();
        if (err != null) return refuse(err);
        LandmarkStyle st = new LandmarkStyle(form, pal, b.W, b.maxRise, b.arcs.size(), b.crown);
        return new Result(b.g, null, form, st, b.W, top.length, b.d, b.rampRows());
    }

    private static Result refuse(String why) { return new Result(null, why, null, null, 0, 0, null, 0); }

    private static String check(Request q) {
        int[] top = q.top();
        if (top == null || q.palette() == null) return "no crossing measured";
        int wa = -1, wb = -1, n = 0;
        for (int s = 0; s < top.length; s++) if (top[s] < 0) { if (wa < 0) wa = s; wb = s; n++; }
        if (wa < 0) return "no water row: nothing to bridge";
        if (n != wb - wa + 1) return "the water is not one run of rows (an island or a second stream)";
        if (n > MAX_WATER) return "the water is " + n + " rows wide, more than a village bridge spans (" + MAX_WATER + ")";
        if (wa < MIN_BANK || top.length - 1 - wb < MIN_BANK) return "needs at least " + MIN_BANK + " bank rows on each side";
        for (int s = wa; s <= wb; s++) if (top[s] < -8) return "the water is deeper than 8 blocks, no slim pier would stand";
        return null;
    }

    // ------------------------------------------------------------------ hashes ported from tools/creekside/build_creek.py
    static double noise(long x, long y, long z, long s) {
        long h = (x * 374761393L + y * 668265263L + z * 2147483647L + s * 974634777L) & 0xffffffffL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xffffffffL;
        return ((h ^ (h >> 16)) & 0xffff) / 65535.0;
    }

    static double smooth(long x, long y, long z, long s, double size) {
        double out = 0, fx = x / size, fy = y / size, fz = z / size;
        long ix = (long) Math.floor(fx), iy = (long) Math.floor(fy), iz = (long) Math.floor(fz);
        for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) for (int c = 0; c < 2; c++) {
            double w = (1 - Math.abs(fx - ix - a)) * (1 - Math.abs(fy - iy - b)) * (1 - Math.abs(fz - iz - c));
            out += w * noise(ix + a, iy + b, iz + c, s);
        }
        return out;
    }

    private static final class Arc {
        final double q, a, r; final int s0, s1;
        Arc(int s0, int s1, double r) { this.s0 = s0; this.s1 = s1; this.q = (s0 + s1) / 2.0; this.a = (s1 - s0 + 1) / 2.0; this.r = r; }
    }

    private static final class Build {
        final Request q; final Palette P; final int[] top; final int L, wa, wb, water, W, uLo, uHi;
        final String form; final double grand; final boolean rails, lamps, landmark;
        final Grid g = new Grid();
        double[] d; double crown, maxRise; List<Arc> arcs = new ArrayList<>();

        Build(Request q, Palette P, int[] top, int wa, int wb, String form, double grand) {
            this.q = q; this.P = P; this.top = top; this.L = top.length; this.wa = wa; this.wb = wb; this.water = wb - wa + 1; this.form = form; this.grand = grand;
            this.landmark = q.role() == Role.LANDMARK;
            this.W = clearFor(q.use(), q.role(), grand);
            this.rails = q.use() == Use.HORSE || grand >= (landmark ? .34 : .3);
            this.lamps = landmark && grand >= .67;
            this.uLo = rails ? 0 : 1; this.uHi = rails ? W + 1 : W;
        }

        String run() {
            d = new double[L];
            String err = switch (form) {
                case SLAB, ARCH -> archForm(true);
                case LOWARCH -> archForm(false);
                case PLANK -> flatForm(false);
                default -> flatForm(true);
            };
            if (err != null) return err;
            String bad = legalize();
            if (bad != null) return bad;
            columns();
            decorate();
            return null;
        }

        // ---- the deck profile: surface heights in half blocks per row
        double foot(int s) { return top[s] + 1; }

        String legalize() {
            double slope = form.equals(ARCH) || form.equals(LOWARCH) || form.equals(SLAB) ? 1 : .5;
            for (int s = 0; s < L; s++) if (s < wa || s > wb) d[s] = Math.max(d[s], foot(s));
            for (int pass = 0; pass < L * 4; pass++) {
                boolean moved = false;
                for (int s = 0; s < L; s++) {
                    if (s >= wa && s <= wb) continue;
                    double v = d[s];
                    if (s > 0) v = Math.max(v, d[s - 1] - slope);
                    if (s < L - 1) v = Math.max(v, d[s + 1] - slope);
                    v = Math.ceil(v * 2) / 2;
                    if (v > d[s]) { d[s] = v; moved = true; }
                }
                if (!moved) break;
            }
            for (int s = 1; s < L; s++) if (Math.abs(d[s] - d[s - 1]) > 1) return "the banks are too steep for a " + form + " bridge here (step of " + Math.abs(d[s] - d[s - 1]) + " at row " + s + ")";
            if (d[0] > foot(0) + .5 || d[L - 1] > foot(L - 1) + .5)
                return "too few bank rows for the ramp: a " + form + " bridge here needs more than " + Math.min(wa, L - 1 - wb) + " bank rows each side";
            return null;
        }

        int rampRows() {
            int a = 0, b = 0;
            for (int s = 0; s < wa; s++) if (d[s] > foot(s)) a = Math.max(a, wa - s);
            for (int s = wb + 1; s < L; s++) if (d[s] > foot(s)) b = Math.max(b, s - wb);
            return Math.max(a, b);
        }

        /** PLANK and TIMBER: the deck runs level (or a straight slope when the banks differ) between the two feet. */
        String flatForm(boolean timber) {
            double fl = foot(wa - 1), fr = foot(wb + 1), min = timber ? 2.5 : 1.5;
            for (int s = wa; s <= wb; s++) {
                double v = fl + (fr - fl) * (s - (wa - 1)) / (double) (water + 1);
                d[s] = Math.max(min, Math.ceil((timber ? v : v - 1) * 2) / 2);   // a plank deck dips under high feet (a stair at each end)
            }
            for (int s = 0; s < wa; s++) d[s] = foot(s);
            for (int s = wb + 1; s < L; s++) d[s] = foot(s);
            maxRise = 0; crown = 0;
            return null;
        }

        /** SLAB / ARCH (the creekside bridge, ported) and LOWARCH (several small arches, flat deck). */
        String archForm(boolean landmarkForm) {
            int z0 = wa - 1, z1 = wb + 1;
            double drop = 0;
            if (landmarkForm) {
                double rf = 1 + .3 * grand;                         // grand 0 is the creekside bridge exactly
                if (water > 3) {
                    int k = water <= 16 ? 1 : (int) Math.ceil(water / 16.0);
                    int[] len = new int[k];
                    if (k == 2) { int p = 2 - water % 2; len[0] = len[1] = (water - p) / 2; }
                    else { int sum = water - (k - 1); for (int i = 0; i < k; i++) len[i] = sum / k; for (int i = 0; i < sum - (sum / k) * k; i++) len[k / 2 - (sum % k) / 2 + i]++; }
                    int pos = wa;
                    for (int i = 0; i < k; i++) {
                        int n = len[i], gap = k == 2 ? water - 2 * len[0] : 1;
                        arcs.add(new Arc(pos, pos + n - 1, Math.min(5.5 * rf, Math.max(1.5, .42 * rf * n))));
                        pos += n + (i == 0 ? gap : 1);
                    }
                }
                drop = arcs.isEmpty() ? 0 : Math.min(2, .18 * water);
            } else {
                int nTarget = grand >= .3 ? 5 : 4;
                int k = Math.max(2, (int) Math.round((water + 1.0) / (nTarget + 1)));
                int sum = water - (k - 1);
                while (k > 2 && sum / k < 3) { k--; sum = water - (k - 1); }
                int base = sum / k, extra = sum - base * k, pos = wa;
                for (int i = 0; i < k; i++) {
                    int n = base + (i >= (k - extra) / 2 && i < (k - extra) / 2 + extra ? 1 : 0);
                    arcs.add(new Arc(pos, pos + n - 1, Math.min(1.5, Math.max(1.0, .3 * n))));
                    pos += n + 1;
                }
            }
            maxRise = 0; for (Arc a : arcs) maxRise = Math.max(maxRise, a.r);
            crown = arcs.isEmpty() ? 2 : Math.ceil((1 + .3 + maxRise + 1) * 2) / 2;
            double c = (z0 + z1) / 2.0, half = water / 2.0, e = crown - drop;
            for (int s = 0; s < L; s++) {
                double v;
                if (z0 < s && s < z1) v = crown - drop * Math.pow((s - c) / half, 2);
                else {
                    double out, end, T;
                    if (s <= z0) { out = z0 - s; end = z0; T = foot(0); } else { out = s - z1; end = L - 1 - z1; T = foot(L - 1); }
                    v = e + (T - e) * Math.min(1, (out + 1) / (end + 1));
                }
                d[s] = Math.rint(v * 2) / 2;
                if (z0 < s && s < z1 && !arcs.isEmpty()) while (allOpen(s, (int) Math.ceil(d[s]) - 1)) d[s] += .5;   // the deck never dips into its own arch (the Python builder does at 24 wide)
            }
            return null;
        }

        // ---- cells
        boolean open(double z, double y) {
            int z0 = wa - 1, z1 = wb + 1;
            boolean in = z0 + .5 < z && z < z1 - .5;
            if (!in || y < 1) return in && (arcs.isEmpty() || arcs.stream().anyMatch(a -> Math.abs(z - a.q) < a.a));
            if (arcs.isEmpty()) return y < 1.5;
            return arcs.stream().anyMatch(a -> Math.abs(z - a.q) < a.a && (y < 1.3 || Math.pow((z - a.q) / a.a, 2) + Math.pow((y - 1 - .3) / a.r, 2) < 1));
        }

        double nearestQ(int s) {
            double qc = (wa + wb) / 2.0, best = 1e9;
            for (Arc a : arcs) if (Math.abs(s - a.q) < best || Math.abs(s - a.q) == best && a.q < qc) { best = Math.abs(s - a.q); qc = a.q; }
            return qc;
        }

        boolean allOpen(int s, int y) {
            double o = s > nearestQ(s) ? .25 : -.25;
            return open(s + o, y + .25) && open(s + o, y + .75) && open(s - o, y + .25) && open(s - o, y + .75);
        }

        Cell stoneBlock(String id, String kind, String props) {
            String[] sh = shape(id);
            if (sh == null) { sh = shape(P.stone()); id = P.stone(); }
            return switch (kind) { case "full" -> c(id); case "stairs" -> c(sh[1], props); default -> c(sh[2], props); };
        }

        /** the creekside stone(): rough fieldstone, mossy by patches */
        String patch(int u, int y, int s, double damp) {
            long x = q.hx() + u, yy = q.hy() + y, z = q.hz() + s;
            double n = noise(x, yy, z, 1), p = smooth(x, yy, z, 2, 3);
            if (n < damp) return P.aged();
            if (p < .33 && n > .3) return P.alt();
            return p > .68 && n > .5 ? P.aged() : P.stone();
        }

        void columns() {
            if (form.equals(ARCH) || form.equals(SLAB) || form.equals(LOWARCH)) archColumns();
            else flatColumns();
            // air above every deck row so the way is clear
        }

        void archColumns() {
            int z0 = wa - 1, z1 = wb + 1;
            double agedShare = landmark ? .4 : .12;
            boolean ringed = landmark || grand >= .3;
            for (int u = uLo; u <= uHi; u++) {
                for (int s = 0; s < L; s++) {
                    double tp = d[s]; boolean inside = z0 < s && s < z1;
                    double qc = (z0 + z1) / 2.0;
                    if (!arcs.isEmpty()) { double best = 1e9; for (Arc a : arcs) if (Math.abs(s - a.q) < best || Math.abs(s - a.q) == best && a.q < qc) { best = Math.abs(s - a.q); qc = a.q; } }
                    double o = s > qc ? .25 : -.25, i = -o;
                    for (int y = inside ? 1 : top[s] + 1; y < Math.ceil(tp); y++) {
                        boolean ol = !open(s + o, y + .25), ou = !open(s + o, y + .75), il = !open(s + i, y + .25), iu = !open(s + i, y + .75);
                        if (!(ol || ou || il || iu)) { g.set(u, s, y, AIR); continue; }
                        boolean ring = ringed && inside && (open(s - 1, y + .25) || open(s + 1, y + .25) || open(s, y - .4) || open(s, y + .25) || open(s - 1, y - .6) || open(s + 1, y - .6));
                        String k = ring ? P.ring() : noise(q.hx() + u, q.hy() + y, q.hz() + s, 41) < agedShare ? P.aged() : P.stone();
                        if (y + 1 > tp) g.set(u, s, y, stoneBlock(k, "slab", "type=bottom"));
                        else if (ol && ou && il && iu) g.set(u, s, y, stoneBlock(k, "full", ""));
                        else if (ol && ou) g.set(u, s, y, stoneBlock(k, "stairs", "facing=" + (o > 0 ? "s+" : "s-") + ";half=top"));
                        else if (ou || iu) g.set(u, s, y, stoneBlock(k, "slab", "type=top"));
                        else g.set(u, s, y, AIR);
                    }
                    final int row = s;
                    if (inside && !arcs.isEmpty() && arcs.stream().noneMatch(a -> a.s0 <= row && row <= a.s1))                    // a slim pier standing on the bed
                        for (int y = top[s] + 1; y <= 0; y++) g.set(u, s, y, c(patch(u, y, s, landmark ? .4 : .2)));
                    airAbove(u, s, tp);
                    int upS = -1;
                    for (int n : new int[]{s - 1, s + 1}) if (n >= 0 && n < L && d[n] == tp - 1) { upS = n; break; }
                    if (upS >= 0 && tp == Math.floor(tp) && (int) tp - 1 > top[s]) g.set(u, s, (int) tp - 1, stoneBlock(P.stone(), "stairs", "facing=" + (upS < s ? "s+" : "s-") + ";half=bottom"));
                }
            }
        }

        void airAbove(int u, int s, double tp) {
            for (int y = (int) Math.ceil(tp); y < (int) Math.ceil(tp) + 4; y++) g.set(u, s, y, AIR);
        }

        // ---- PLANK and TIMBER
        Cell plank() { return c(P.planks()); }

        void flatColumns() {
            boolean timber = form.equals(TIMBER);
            for (int u = uLo; u <= uHi; u++) for (int s = 0; s < L; s++) {
                double tp = d[s]; boolean wet = s >= wa && s <= wb;
                int from = wet ? deckY(tp) : top[s] + 1;
                topCell(u, s, tp, from);
                airAbove(u, s, tp);
            }
            if (!timber) return;
            int[] bents = bents();
            for (int s = wa; s <= wb; s++) {
                int sy = deckY(d[s]) - 1;
                for (int u = uLo; u <= uHi; u++) {
                    boolean edge = u == uLo || u == uHi || (W >= 4 && (u == uLo + 1 + (uHi - uLo - 1) / 2));
                    if (edge) g.set(u, s, sy, c(P.log(), "axis=s"));
                }
                for (int bs : bents) if (bs == s) {
                    for (int u = uLo; u <= uHi; u++) g.set(u, s, sy, c(P.log(), "axis=u"));
                    for (int u : new int[]{uLo, uHi}) for (int y = top[s] + 1; y < sy; y++) g.set(u, s, y, c(P.log(), "axis=y"));
                }
            }
        }

        int[] bents() {
            int n = Math.max(0, (int) Math.ceil(water / 6.0) - 1);
            int[] r = new int[n];
            for (int i = 0; i < n; i++) r[i] = wa + (int) Math.round(water * (i + 1.0) / (n + 1)) - 0;
            return r;
        }

        int deckY(double tp) { return tp == Math.floor(tp) ? (int) tp - 1 : (int) Math.floor(tp); }

        /** the top cell of a row at surface tp (bottom slab at a half, else a block, a stair where the next row is one lower) and the body under it from y {@code from} */
        void topCell(int u, int s, double tp, int from) {
            int ty = deckY(tp); boolean half = tp != Math.floor(tp);
            boolean wood = !form.equals(ARCH) && !form.equals(SLAB) && !form.equals(LOWARCH);
            for (int y = from; y < ty; y++) g.set(u, s, y, wood ? plank() : c(P.stone()));
            if (ty < from) return;
            if (half) { g.set(u, s, ty, wood ? c(P.woodSlab(), "type=bottom") : stoneBlock(P.stone(), "slab", "type=bottom")); return; }
            if ((form.equals(PLANK) || form.equals(TIMBER)) && s >= wa && s <= wb) { g.set(u, s, ty, c(P.woodSlab(), "type=top")); return; }     // a plank footbridge is a slab
            int lower = -1;
            if (s > 0 && d[s - 1] == tp - 1) lower = s - 1; else if (s < L - 1 && d[s + 1] == tp - 1) lower = s + 1;
            String face = lower < 0 ? null : lower < s ? "s+" : "s-";
            if (lower >= 0 && (s < wa || s > wb)) g.set(u, s, ty, wood ? c(P.woodStairs(), "facing=" + face + ";half=bottom") : stoneBlock(P.stone(), "stairs", "facing=" + face + ";half=bottom"));
            else g.set(u, s, ty, wood ? plank() : c(P.stone()));
        }

        // ---- rails and lamps on the rail columns
        void decorate() {
            if (!rails) return;
            boolean wood = form.equals(PLANK) || form.equals(TIMBER);
            for (int s = 0; s < L; s++) {
                boolean span = s >= wa - 1 && s <= wb + 1, ramp = d[s] > foot(s) + .5;
                if (!span && !ramp) continue;
                for (int u : new int[]{0, W + 1}) {
                    int y = (int) Math.ceil(d[s]);
                    boolean post = lamps && (s == wa - 1 || s == wb + 1);
                    g.set(u, s, y, c(post || wood ? P.fence() : P.wall()));
                    if (post) { g.set(u, s, y + 1, c(P.fence())); g.set(u, s, y + 2, c(P.light())); }
                }
            }
        }
    }
}
