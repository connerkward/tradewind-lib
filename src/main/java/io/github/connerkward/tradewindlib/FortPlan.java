package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/**
 * The plan of a round palisade (MM-620; docs/design/2026-12-24-palisade-forts.md). Pure geometry in world x / z, no Minecraft types.
 *
 * <p>A wall is a closed line plus nodes. The line is the rounded outline of the houses, pulled in where water or a cliff is in the way. Its stage says what it has:
 * 1 a row of posts, 2 a lookout tower or two as well, 3 a second row, a walkway behind the posts and towers all along it, 4 blockhouses and a roofed gatehouse.
 * A small fort may sit astride the line: a ring of its own, at stage 3 or 4 whatever the rest is.
 */
final class FortPlan {
    /** Blocks between the houses and the line where there is room, and where there is not. */
    static final int ROOMY = 9, TIGHT = 5;
    /** Half width of the straight piece of line a gate stands in; half width of its opening. */
    static final int GATES = 6, PAD = 5, OPEN = WagonGate.MAIN_W / 2;
    /** Radius of a fort's ring. */
    static final int FORT = 11;
    /** Rise of a walkway, in half blocks for every block of line. */
    static final double SLOPE = 0.4;
    static final int GATE = 1, TOWER = 2, BLOCKHOUSE = 3, WATCHTOWER = 4, KEEP = 5;

    /** The land: height of the top solid block, water over it. */
    interface Land { int ground(int x, int z); boolean wet(int x, int z); }

    /** Something that stands on the line ({@code loop}, {@code at} = its place there) or on its own (loop -1). (nx, nz) looks out, {@code floor} = y one stands at. */
    record Node(int kind, int x, int z, int nx, int nz, int floor, int loop, int at) {
        /** Half the width of its foot. */
        int half() { return kind == BLOCKHOUSE ? 3 : kind == GATE ? PAD : 2; }
    }

    /** One closed line of posts, in order. */
    static final class Loop {
        int stage;
        int[] x, z, g;
        /** Twice the y one stands at on the walkway here. */
        int[] h2;
        /** No post here: water, or the inside of the fort. */
        boolean[] gap;
        boolean[] deck;
        /** Index of the node this cell belongs to, or -1. */
        int[] node;
        int length() { return x.length; }
    }

    final List<Loop> loops = new ArrayList<>();
    final List<Node> nodes = new ArrayList<>();
    /** Ways up to the walkway: {loop, index at the top, direction along the line, length}. */
    final List<int[]> ramps = new ArrayList<>();
    int stage;
    int[] fort;                              // {x, z} or null
    long seed;

    // ---- where a column lies: rebuilt from the loops, never saved ----
    private int ox, oz, w, d;
    private short[][] near;                  // per loop: index of the nearest line cell + 1, 0 = none within BAND
    private byte[][] dist;                   // per loop: squared distance to it
    private boolean[][] in;                  // per loop: inside it (the line itself counts)
    static final int BAND = 6;

    private FortPlan() {}

    // =================================================== planning ===================================================

    /**
     * @param bounds {minX, minZ, maxX, maxZ} everything must stay within
     * @return the plan, or null when the houses do not fit the bounds or the line would mostly stand in water
     */
    static FortPlan of(List<int[]> houses, List<int[]> streets, List<int[]> others, Land land, int stage, boolean fortWanted, int[] bounds, long seed) {
        if (houses.isEmpty()) return null;
        FortPlan p = new FortPlan();
        p.stage = Math.max(1, Math.min(4, stage));
        p.seed = seed;
        List<int[]> solid = new ArrayList<>(houses);
        solid.addAll(others);
        Land l = new Grid(land);
        double cx = 0, cz = 0;
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int[] h : houses) { b[0] = Math.min(b[0], h[0]); b[1] = Math.min(b[1], h[1]); b[2] = Math.max(b[2], h[2]); b[3] = Math.max(b[3], h[3]); }
        cx = (b[0] + b[2]) / 2.0; cz = (b[1] + b[3]) / 2.0;
        int[] inner = {bounds[0] + 6, bounds[1] + 6, bounds[2] - 6, bounds[3] - 6};
        double[] r = outline(houses, cx, cz, l, inner);
        if (r == null) return null;

        int x0 = inner[0], z0 = inner[1], W = inner[2] - inner[0] + 1, D = inner[3] - inner[1] + 1;
        boolean[] mask = new boolean[W * D];
        for (int z = 0; z < D; z++) for (int x = 0; x < W; x++) {
            double dx = x + x0 - cx, dz = z + z0 - cz;
            mask[z * W + x] = Math.hypot(dx, dz) <= radius(r, Math.atan2(dz, dx));
        }
        tidy(mask, W, D);
        List<int[]> gates = gates(mask, x0, z0, W, D, StreetWays.lines(streets), houses, cx, cz, l);
        for (int[] g : gates) pad(mask, x0, z0, W, D, g, PAD + 2);          // straight a little beyond the gatehouse, so the walkway goes on through it
        Loop main = trace(mask, x0, z0, W, D);
        if (main == null) return null;
        main.stage = p.stage;
        List<int[]> hit = new ArrayList<>();                             // a house set aside as too far out, and yet on the line
        for (int[] o : others) for (int i = 0; i < main.length(); i++) if (inside(o, main.x[i], main.z[i])) { hit.add(o); break; }
        if (!hit.isEmpty()) {                                             // it is walled in after all; where that cannot be, the line stops at it
            List<int[]> more = new ArrayList<>(houses), fewer = new ArrayList<>(others);
            more.addAll(hit); fewer.removeAll(hit);
            FortPlan wider = of(more, streets, fewer, land, stage, fortWanted, bounds, seed);
            if (wider != null) return wider;
            for (int i = 0; i < main.length(); i++) for (int[] o : hit) main.gap[i] |= inside(o, main.x[i], main.z[i]);
        }
        int wet = 0;
        for (int i = 0; i < main.length(); i++) { main.g[i] = l.ground(main.x[i], main.z[i]); if (l.wet(main.x[i], main.z[i])) { main.gap[i] = true; wet++; } }
        if (wet > main.length() * 0.4) return null;
        p.loops.add(main);
        for (int[] g : gates) p.gate(0, g, land);

        if (fortWanted) p.fort = p.fortSite(main, solid, streets, l, bounds, mask, x0, z0, W, D);
        if (p.fort != null) {
            int fx = p.fort[0], fz = p.fort[1], half = FORT + 2, S = 2 * half + 1;
            boolean[] disc = new boolean[S * S];
            for (int z = 0; z < S; z++) for (int x = 0; x < S; x++) disc[z * S + x] = Math.hypot(x - half, z - half) <= FORT + 0.4;
            for (int i = 0; i < main.length(); i++) if (Math.hypot(main.x[i] - fx, main.z[i] - fz) <= FORT + 0.4) main.gap[i] = true;
            boolean ax = Math.abs(cx - fx) >= Math.abs(cz - fz);           // its gate looks into the village
            int nx = ax ? (cx > fx ? 1 : -1) : 0, nz = ax ? 0 : cz > fz ? 1 : -1;
            int[] g = {fx + nx * FORT, fz + nz * FORT, nx, nz};
            pad(disc, fx - half, fz - half, S, S, g, PAD);
            Loop ring = trace(disc, fx - half, fz - half, S, S);
            ring.stage = Math.max(3, p.stage);
            for (int i = 0; i < ring.length(); i++) ring.g[i] = l.ground(ring.x[i], ring.z[i]);
            p.loops.add(ring);
            p.gate(1, g, land);
        }
        p.index();
        for (int k = 0; k < p.loops.size(); k++) p.towers(k, solid, streets, l);
        for (int k = p.loops.size() - 1; k >= 0; k--) p.walkway(k, l);
        for (int k = 0; k < p.loops.size(); k++) p.waysUp(k, solid, streets, l);
        if (p.fort != null) {
            int f = land.ground(p.fort[0], p.fort[1]) + 1;
            p.nodes.add(new Node(KEEP, p.fort[0], p.fort[1], 0, 0, f, -1, -1));
        }
        solid.addAll(p.flights());
        if (p.stage >= 3 || p.stage == 2 && p.roll(77) < 0.5) p.watchtower(solid, streets, l, cx, cz);
        return p;
    }

    /**
     * The land read every {@link #WIDE} blocks, every {@link #STEP} at a shore or on a slope, and filled in between. Asking the generator for one height is slow, a plan looks at tens of thousands of columns, and
     * the terrain noise itself is no finer than this. The builder goes by the real ground, so a block more or less here does not show.
     */
    static final class Grid implements Land {
        static final int STEP = 4, WIDE = 3 * STEP;
        private final Land land;
        private final Map<Long, Integer> heights = new HashMap<>();
        private final Map<Long, Boolean> water = new HashMap<>(), level = new HashMap<>();
        Grid(Land l) { land = l; }
        /** Height at a grid point: the land's own on every third one, and wherever the four of those around it differ or are not all dry; else what lies between them. */
        private int h(int a, int b) {
            Integer known = heights.get(key(a, b));
            if (known != null) return known;
            int m = Math.floorMod(a, 3), n = Math.floorMod(b, 3), h;
            if (m == 0 && n == 0 || !even(a - m, b - n)) h = land.ground(a * STEP, b * STEP);
            else {
                double p = h(a - m, b - n) * (3 - m) + h(a - m + 3, b - n) * m, q = h(a - m, b - n + 3) * (3 - m) + h(a - m + 3, b - n + 3) * m;
                h = (int) Math.round((p * (3 - n) + q * n) / 9);
            }
            heights.put(key(a, b), h);
            return h;
        }
        private boolean even(int a, int b) {
            return level.computeIfAbsent(key(a, b), k -> {
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int i = 0; i < 4; i++) {
                    int c = a + 3 * (i & 1), d = b + 3 * (i >> 1), h = h(c, d);
                    if (w(c, d)) return false;
                    lo = Math.min(lo, h); hi = Math.max(hi, h);
                }
                return hi - lo <= 4;
            });
        }
        private boolean w(int a, int b) {
            Boolean known = water.get(key(a, b));
            if (known != null) return known;
            int m = Math.floorMod(a, 3), n = Math.floorMod(b, 3);
            boolean wet = (m == 0 && n == 0 || !even(a - m, b - n)) && land.wet(a * STEP, b * STEP);
            water.put(key(a, b), wet);
            return wet;
        }
        public int ground(int x, int z) {
            int a = Math.floorDiv(x, STEP), b = Math.floorDiv(z, STEP);
            double u = (x - a * STEP) / (double) STEP, v = (z - b * STEP) / (double) STEP;
            double top = u == 0 ? h(a, b) : h(a, b) * (1 - u) + h(a + 1, b) * u;
            return (int) Math.round(v == 0 ? top : top * (1 - v) + (u == 0 ? h(a, b + 1) : h(a, b + 1) * (1 - u) + h(a + 1, b + 1) * u) * v);
        }
        public boolean wet(int x, int z) {
            int a = Math.floorDiv(x + STEP / 2, STEP), b = Math.floorDiv(z + STEP / 2, STEP);
            return w(a, b);
        }
    }

    static long key(int x, int z) { return (long) x << 32 ^ z & 0xFFFFFFFFL; }

    /** A fixed number in [0, 1) for this wall. */
    double roll(int salt) { return (noise(salt, 31 * salt) & 0xFFFF) / 65536.0; }

    int noise(int x, int z) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31; h *= 0x94D049BB133111EBL; h ^= h >>> 29;
        return (int) (h >>> 8) & 0x7FFFFFFF;
    }

    static final int RAYS = 240;

    /** Distance of the line from (cx, cz) for every ray: the houses' hull, made rounder, brought in from water and cliffs. Null when a house does not fit the bounds. */
    static double[] outline(List<int[]> houses, double cx, double cz, Land land, int[] in) {
        List<double[]> pts = new ArrayList<>();
        for (int[] h : houses) {
            for (int x = h[0]; x < h[2] + 2; x += 2) { int a = Math.min(x, h[2]); pts.add(new double[]{a - cx, h[1] - cz}); pts.add(new double[]{a - cx, h[3] - cz}); }
            for (int z = h[1]; z < h[3] + 2; z += 2) { int a = Math.min(z, h[3]); pts.add(new double[]{h[0] - cx, a - cz}); pts.add(new double[]{h[2] - cx, a - cz}); }
        }
        double[] hull = new double[RAYS], low = new double[RAYS], room = new double[RAYS], reach = new double[RAYS];
        for (int k = 0; k < RAYS; k++) {
            double c = Math.cos(angle(k)), s = Math.sin(angle(k));
            for (double[] p : pts) {
                reach[k] = Math.max(reach[k], p[0] * c + p[1] * s);
                double along = p[0] * c + p[1] * s, off = Math.abs(p[0] * s - p[1] * c);
                if (off <= TIGHT) low[k] = Math.max(low[k], along + Math.sqrt(TIGHT * TIGHT - off * off));
            }
            double tx = c > 1e-9 ? (in[2] - cx) / c : c < -1e-9 ? (in[0] - cx) / c : 1e9, tz = s > 1e-9 ? (in[3] - cz) / s : s < -1e-9 ? (in[1] - cz) / s : 1e9;
            room[k] = Math.min(tx, tz) - 1;
        }
        for (int k = 0; k < RAYS; k++) {
            hull[k] = 1e9;
            for (int j = 0; j < RAYS; j++) { double c = Math.cos(angle(k) - angle(j)); if (c > 0.05) hull[k] = Math.min(hull[k], (reach[j] + ROOMY) / c); }
            low[k] = Math.max(low[k], 10);
            if (low[k] > room[k]) return null;
        }
        double[] r = blur(hull, 12);
        for (int k = 0; k < RAYS; k++) r[k] = Math.min(room[k], Math.max(r[k], Math.min(hull[k], low[k] + ROOMY - TIGHT)));
        r = blur(r, 3);
        for (int k = 0; k < RAYS; k++) r[k] = Math.min(room[k], Math.max(r[k], low[k]));

        int[] ys = new int[RAYS / 4];
        for (int k = 0; k < ys.length; k++) ys[k] = land.ground(at(cx, r[4 * k] * Math.cos(angle(4 * k))), at(cz, r[4 * k] * Math.sin(angle(4 * k))));
        Arrays.sort(ys);
        int mid = ys[ys.length / 2];
        double[] want = r.clone();
        for (int k = 0; k < RAYS; k++) {
            double c = Math.cos(angle(k)), s = Math.sin(angle(k));
            for (double q = r[k]; q >= low[k] - 0.01; q -= 1) {
                boolean good = true;
                for (int e = -1; e <= 3 && good; e += 2) good = !bad(land, at(cx, (q + e) * c), at(cz, (q + e) * s), mid);
                if (good) { want[k] = q; break; }
                if (q - 1 < low[k]) want[k] = low[k];          // no land to stand on: close to the houses, and open where it is wet
            }
        }
        double[] out = new double[RAYS];
        for (int k = 0; k < RAYS; k++) {                       // no jumps between two rays: the line comes in and goes out at an angle one can follow
            out[k] = want[k];
            for (int j = -40; j <= 40; j++) { double v = want[Math.floorMod(k + j, RAYS)]; out[k] = Math.min(out[k], v + v * Math.abs(j) * (2 * Math.PI / RAYS) * 1.4); }
        }
        out = blur(out, 1.5);
        for (int k = 0; k < RAYS; k++) out[k] = Math.min(room[k], Math.max(out[k], low[k]));
        return out;
    }

    private static int at(double c, double v) { return (int) Math.round(c + v); }
    private static double angle(int k) { return k * 2 * Math.PI / RAYS; }

    private static boolean bad(Land land, int x, int z, int mid) { int y = land.ground(x, z); return y < mid - 10 || y > mid + 14 || land.wet(x, z); }

    static double radius(double[] r, double a) {
        double k = (a / (2 * Math.PI) + 1) % 1 * RAYS;
        int i = (int) k;
        return r[i % RAYS] * (1 - k + i) + r[(i + 1) % RAYS] * (k - i);
    }

    private static double[] blur(double[] v, double sigma) {
        int n = v.length, R = (int) Math.ceil(3 * sigma);
        double[] out = new double[n];
        for (int k = 0; k < n; k++) {
            double sum = 0, wt = 0;
            for (int j = -R; j <= R; j++) { double q = Math.exp(-j * j / (2 * sigma * sigma)); sum += q * v[Math.floorMod(k + j, n)]; wt += q; }
            out[k] = sum / wt;
        }
        return out;
    }

    /** Takes off lone spikes and fills lone notches, so posts, walkway and towers have a clean line to follow. */
    private static void tidy(boolean[] m, int W, int D) {
        for (int pass = 0; pass < 2; pass++) {
            boolean[] was = m.clone();
            for (int z = 1; z < D - 1; z++) for (int x = 1; x < W - 1; x++) {
                int n = 0;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if (was[(z + dz) * W + x + dx]) n++;
                m[z * W + x] = n >= 5;
            }
        }
    }

    // ---------------------------------------------------- gates ----------------------------------------------------

    /** Where the streets leave: {x, z, nx, nz} on the line, looking out. One at least. */
    private static List<int[]> gates(boolean[] m, int x0, int z0, int W, int D, List<int[]> streets, List<int[]> houses, double cx, double cz, Land land) {
        List<int[]> out = new ArrayList<>();
        List<double[]> near = new ArrayList<>();                 // streets by how far they end from the line, those that cross it first: {gap, x, z, nx, nz}
        for (int[] s : streets) {
            int mx = (s[0] + s[2]) / 2, mz = (s[1] + s[3]) / 2;
            int runs = StreetWays.runs(s);                        // out along its own line where that is known, else away from the middle
            boolean ax = runs != 0 ? runs > 0 : Math.abs(mx - cx) >= Math.abs(mz - cz);
            int nx = ax ? (mx >= cx ? 1 : -1) : 0, nz = ax ? 0 : mz >= cz ? 1 : -1;
            int[] e = edge(m, x0, z0, W, D, mx, mz, nx, nz);
            if (e == null) continue;
            int tip = ax ? nx > 0 ? s[2] : -s[0] : nz > 0 ? s[3] : -s[1], line = ax ? nx * e[0] : nz * e[1];
            if (tip >= line - 3) { near.add(new double[]{line - tip - 1000, e[0], e[1], nx, nz}); }
            else near.add(new double[]{line - tip, e[0], e[1], nx, nz});
        }
        near.sort(java.util.Comparator.comparingDouble(q -> q[0]));
        for (double[] q : near) {
            if (!out.isEmpty() && q[0] > 14 || out.size() >= GATES) break;
            int[] e = {(int) q[1], (int) q[2]};
            if (fits(out, e, (int) q[3], (int) q[4], land)) out.add(new int[]{e[0], e[1], (int) q[3], (int) q[4]});
        }
        if (out.isEmpty()) for (int[] n : new int[][]{{0, 1}, {1, 0}, {0, -1}, {-1, 0}}) {
            int[] e = edge(m, x0, z0, W, D, (int) cx, (int) cz, n[0], n[1]);
            if (e != null && fits(out, e, n[0], n[1], land)) { out.add(new int[]{e[0], e[1], n[0], n[1]}); break; }
        }
        for (int[] g : out) for (int[] h : houses) {                                                // the straight piece never cuts into a house, nor leaves one outside
            if (g[2] != 0 && h[1] <= g[1] + PAD + 4 && h[3] >= g[1] - PAD - 4) g[0] = g[2] > 0 ? Math.max(g[0], h[2] + 4) : Math.min(g[0], h[0] - 4);
            if (g[3] != 0 && h[0] <= g[0] + PAD + 4 && h[2] >= g[0] - PAD - 4) g[1] = g[3] > 0 ? Math.max(g[1], h[3] + 4) : Math.min(g[1], h[1] - 4);
        }
        return out;
    }

    private static boolean fits(List<int[]> have, int[] e, int nx, int nz, Land land) {
        for (int[] g : have) if (Math.hypot(g[0] - e[0], g[1] - e[1]) < 26) return false;
        for (int k = -4; k <= 4; k += 4) for (int q = -3; q <= 3; q += 3) if (land.wet(e[0] - nz * k + nx * q, e[1] + nx * k + nz * q)) return false;
        return true;
    }

    /** The last cell inside the mask on the way out from (x, z) along (nx, nz), or, from outside, the first one on the way in. */
    private static int[] edge(boolean[] m, int x0, int z0, int W, int D, int x, int z, int nx, int nz) {
        boolean start = has(m, x0, z0, W, D, x, z);
        for (int i = 0; i < 200; i++) {
            int a = x + (start ? nx : -nx), b = z + (start ? nz : -nz);
            if (has(m, x0, z0, W, D, a, b) != start) return start ? new int[]{x, z} : new int[]{a, b};
            x = a; z = b;
        }
        return null;
    }

    private static boolean has(boolean[] m, int x0, int z0, int W, int D, int x, int z) { return x >= x0 && z >= z0 && x < x0 + W && z < z0 + D && m[(z - z0) * W + x - x0]; }

    /** Makes the line straight, square to the way through, where this gate stands. */
    private static void pad(boolean[] m, int x0, int z0, int W, int D, int[] g, int wide) {
        for (int k = -wide; k <= wide; k++) for (int q = -9; q <= 9; q++) {
            int x = g[0] - g[3] * k + g[2] * q - x0, z = g[1] + g[2] * k + g[3] * q - z0;
            if (x > 0 && z > 0 && x < W - 1 && z < D - 1) m[z * W + x] = q <= 0;
        }
    }

    private void gate(int loop, int[] g, Land land) {
        Loop o = loops.get(loop);
        int at = -1;
        for (int i = 0; i < o.length(); i++) if (o.x[i] == g[0] && o.z[i] == g[1]) at = i;
        if (at < 0) return;
        Node n = new Node(GATE, g[0], g[1], g[2], g[3], land.ground(g[0], g[1]) + 1, loop, at);
        for (int i = 0; i < o.length(); i++) {
            int k = Math.abs((o.x[i] - g[0]) * g[3] + (o.z[i] - g[1]) * g[2]), q = (o.x[i] - g[0]) * g[2] + (o.z[i] - g[1]) * g[3];
            if (k <= PAD && q == 0) o.node[i] = nodes.size();
        }
        nodes.add(n);
    }

    // ---------------------------------------------------- line ----------------------------------------------------

    private static boolean inside(int[] box, int x, int z) { return x >= box[0] && x <= box[2] && z >= box[1] && z <= box[3]; }

    /** Follows the longest edge of the mask: its cells in order, each sharing a side with the next. Null when there is none. */
    static Loop trace(boolean[] m, int x0, int z0, int W, int D) {
        int[][] dir = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};                          // walking with the outside on the left
        boolean[] seen = new boolean[W * D];
        List<int[]> best = null;
        for (int z = 1; z < D - 1; z++) for (int x = 1; x < W - 1; x++) {
            if (!m[z * W + x] || m[(z - 1) * W + x] || seen[z * W + x]) continue;
            List<int[]> c = new ArrayList<>();
            int a = x, b = z, h = 0;
            do {
                if (h == 0) seen[b * W + a] = true;
                add(c, a, b);
                int l = (h + 3) % 4, fa = a + dir[h][0], fb = b + dir[h][1];
                if (!at(m, W, D, fa, fb)) { h = (h + 1) % 4; continue; }               // turn right on the spot
                if (at(m, W, D, fa + dir[l][0], fb + dir[l][1])) { add(c, fa, fb); a = fa + dir[l][0]; b = fb + dir[l][1]; h = l; }   // the edge turns left round (fa, fb)
                else { a = fa; b = fb; }
            } while ((a != x || b != z || h != 0) && c.size() < 6000);
            if (c.size() > 1 && c.get(0)[0] == c.get(c.size() - 1)[0] && c.get(0)[1] == c.get(c.size() - 1)[1]) c.remove(c.size() - 1);
            if (best == null || c.size() > best.size()) best = c;
        }
        if (best == null || best.size() < 24) return null;
        Loop o = new Loop();
        int n = best.size();
        o.x = new int[n]; o.z = new int[n]; o.g = new int[n]; o.h2 = new int[n]; o.gap = new boolean[n]; o.deck = new boolean[n]; o.node = new int[n];
        for (int i = 0; i < n; i++) { o.x[i] = best.get(i)[0] + x0; o.z[i] = best.get(i)[1] + z0; }
        Arrays.fill(o.node, -1);
        return o;
    }

    private static void add(List<int[]> c, int x, int z) { if (c.isEmpty() || c.get(c.size() - 1)[0] != x || c.get(c.size() - 1)[1] != z) c.add(new int[]{x, z}); }
    private static boolean at(boolean[] m, int W, int D, int x, int z) { return x >= 0 && z >= 0 && x < W && z < D && m[z * W + x]; }

    // ---------------------------------------------------- fort ----------------------------------------------------

    /** A place on the line with room for a fort: dry, level, free of houses and streets, as high as can be had. */
    private int[] fortSite(Loop o, List<int[]> solid, List<int[]> streets, Land land, int[] bounds, boolean[] mask, int x0, int z0, int W, int D) {
        int[] best = null;
        double top = -1e9;
        for (int i = 0; i < o.length(); i += 3) {
            int x = o.x[i], z = o.z[i], R = FORT + 3;
            if (x - R < bounds[0] + 3 || z - R < bounds[1] + 3 || x + R > bounds[2] - 3 || z + R > bounds[3] - 3) continue;
            boolean ok = true;
            for (Node n : nodes) if (Math.hypot(n.x() - x, n.z() - z) < FORT + 10) ok = false;
            if (!ok || !free(solid, x, z, R) || !free(streets, x, z, FORT + 1)) continue;
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int dz = -FORT; dz <= FORT && ok; dz += 3) for (int dx = -FORT; dx <= FORT && ok; dx += 3) {
                if (dx * dx + dz * dz > FORT * FORT + 9) continue;
                int y = land.ground(x + dx, z + dz);
                lo = Math.min(lo, y); hi = Math.max(hi, y);
                ok = hi - lo <= 5 && !land.wet(x + dx, z + dz);
            }
            if (!ok) continue;
            double score = (hi + lo) / 2.0 - 1.5 * (hi - lo) + (noise(x, z) & 1023) / 1024.0 * 3;
            if (score > top) { top = score; best = new int[]{x, z}; }
        }
        return best;
    }

    /** No box within r of (x, z), measured square. */
    static boolean free(List<int[]> boxes, int x, int z, int r) {
        for (int[] b : boxes) if (x + r >= b[0] && x - r <= b[2] && z + r >= b[1] && z - r <= b[3]) return false;
        return true;
    }

    // --------------------------------------------------- towers ---------------------------------------------------

    private void towers(int k, List<int[]> solid, List<int[]> streets, Land land) {
        Loop o = loops.get(k);
        int n = o.length(), many = k == 1 ? 2 : o.stage == 1 ? 0 : o.stage == 2 ? 1 + (int) (roll(5) * 2) : Math.max(2, n / 48);
        List<double[]> can = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!stands(o, i, 3, solid, streets, land)) continue;
            double score = o.g[i] + (noise(o.x[i], o.z[i]) & 255) / 256.0;
            for (Node g : nodes) if (g.kind() == GATE && g.loop() == k) { double q = Math.hypot(g.x() - o.x[i], g.z() - o.z[i]); score += k == 1 ? q : q < 14 ? 6 : 0; }   // one beside the gate first; in a fort, on the far side
            can.add(new double[]{score, i});
        }
        can.sort((a, b) -> Double.compare(b[0], a[0]));
        double apart = k == 1 ? 14 : o.stage == 2 ? 45 : 32;
        int made = 0, first = nodes.size();
        for (double[] c : can) {
            if (made >= many) break;
            int i = (int) c[1];
            boolean ok = true;
            for (int j = first; j < nodes.size(); j++) if (Math.hypot(nodes.get(j).x() - o.x[i], nodes.get(j).z() - o.z[i]) < apart) ok = false;
            for (Node g : nodes) if (Math.hypot(g.x() - o.x[i], g.z() - o.z[i]) < (g.kind() == GATE ? 9.5 : 8)) ok = false;
            if (k == 0 && fort != null && Math.hypot(fort[0] - o.x[i], fort[1] - o.z[i]) < FORT + 8) ok = false;
            if (!ok) continue;
            boolean big = o.stage >= 4 && made % 2 == 0 && stands(o, i, 4, solid, streets, land);
            node(k, i, big ? BLOCKHOUSE : TOWER);
            made++;
        }
    }

    /** Dry, fairly level and clear of houses and streets, {@code half} blocks each way; not at the edge of a gap. */
    private boolean stands(Loop o, int i, int half, List<int[]> solid, List<int[]> streets, Land land) {
        int n = o.length(), lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int j = -half - 1; j <= half + 1; j++) { int q = Math.floorMod(i + j, n); if (o.gap[q] || o.node[q] >= 0) return false; }
        if (!free(solid, o.x[i], o.z[i], half + 1) || !free(streets, o.x[i], o.z[i], half)) return false;
        for (int dz = -half; dz <= half; dz += half) for (int dx = -half; dx <= half; dx += half) {
            int y = land.ground(o.x[i] + dx, o.z[i] + dz);
            lo = Math.min(lo, y); hi = Math.max(hi, y);
            if (land.wet(o.x[i] + dx, o.z[i] + dz)) return false;
        }
        return hi - lo <= 5;
    }

    private void node(int loop, int i, int kind) {
        Loop o = loops.get(loop);
        int sx = 0, sz = 0;                                              // out = away from the inside round about
        for (int dz = -4; dz <= 4; dz++) for (int dx = -4; dx <= 4; dx++) if (inside(loop, o.x[i] + dx, o.z[i] + dz)) { sx -= dx; sz -= dz; }
        boolean ax = Math.abs(sx) >= Math.abs(sz);
        Node t = new Node(kind, o.x[i], o.z[i], ax ? sx >= 0 ? 1 : -1 : 0, ax ? 0 : sz >= 0 ? 1 : -1, o.g[i] + 1, loop, i);
        for (int dir = -1; dir <= 1; dir += 2) for (int e = 0; e < o.length(); e++) {                  // on from the middle, both ways: a line that comes back into the foot later on is none of it
            int j = Math.floorMod(i + dir * e, o.length());
            if (Math.max(Math.abs(o.x[j] - t.x()), Math.abs(o.z[j] - t.z())) > t.half() || o.node[j] >= 0 && o.node[j] != nodes.size()) break;
            o.node[j] = nodes.size();
        }
        nodes.add(t);
    }

    private void floor(int k, int y) { Node t = nodes.get(k); nodes.set(k, new Node(t.kind(), t.x(), t.z(), t.nx(), t.nz(), y, t.loop(), t.at())); }

    private void watchtower(List<int[]> solid, List<int[]> streets, Land land, double cx, double cz) {
        int[] best = null;
        double top = -1e9;
        for (int z = oz; z < oz + d; z += 3) for (int x = ox; x < ox + w; x += 3) {
            if (!inside(0, x, z) || fort != null && Math.hypot(x - fort[0], z - fort[1]) < FORT + 8 || !free(solid, x, z, 5) || !free(streets, x, z, 4) || land.wet(x, z)) continue;
            boolean ok = true;
            for (int e = -9; e <= 9 && ok; e += 9) for (int f = -9; f <= 9 && ok; f += 9) ok = inside(0, x + e, z + f);
            if (!ok || Math.abs(land.ground(x - 3, z - 3) - land.ground(x + 3, z + 3)) > 2 || Math.abs(land.ground(x + 3, z - 3) - land.ground(x - 3, z + 3)) > 2) continue;
            double score = land.ground(x, z) - Math.hypot(x - cx, z - cz) / 12;
            if (score > top) { top = score; best = new int[]{x, z}; }
        }
        if (best != null) nodes.add(new Node(WATCHTOWER, best[0], best[1], 0, 1, land.ground(best[0], best[1]) + 1, -1, -1));
    }

    // -------------------------------------------------- walkway --------------------------------------------------

    /** Height of the walkway along the line: 4 above the ground, over the gates, never steeper than {@link #SLOPE}; none where the ground will not allow that. */
    private void walkway(int k, Land land) {
        Loop o = loops.get(k);
        int n = o.length();
        double[] want = new double[n];
        for (int i = 0; i < n; i++) {
            want[i] = 2 * (o.g[i] + 5);
            Node t = o.node[i] < 0 ? null : nodes.get(o.node[i]);
            if (t != null) want[i] = 2 * (t.kind() == GATE ? t.floor() + 6 : t.floor() + 4);
        }
        if (k == 1) {                                                                             // a fort stands on level ground: one height all round
            int hi = Integer.MIN_VALUE; int[] s = o.g.clone(); Arrays.sort(s);
            for (int g : o.g) hi = Math.max(hi, g);
            double y = 2 * Math.max(nodes.stream().filter(q -> q.loop() == 1 && q.kind() == GATE).mapToInt(q -> q.floor() + 6).max().orElse(0), Math.max(s[n / 2] + 5, hi + 4));
            Arrays.fill(want, y);
        }
        double[] pos = new double[n + 1];                                                      // way along the line; a node counts for nothing, so it is level
        for (int i = 0; i < n; i++) { int j = (i + 1) % n; pos[i + 1] = pos[i] + (o.node[i] >= 0 && o.node[i] == o.node[j] ? 0 : 1); }
        double len = pos[n];
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            double up = -1e9, down = 1e9, must = -1e9;
            for (int j = 0; j < n; j++) {
                if (o.gap[j]) continue;
                double e = Math.abs(pos[i] - pos[j]); e = Math.min(e, len - e) * SLOPE;
                up = Math.max(up, want[j] - e); down = Math.min(down, want[j] + e);
                if (o.node[j] >= 0 && nodes.get(o.node[j]).kind() == GATE) must = Math.max(must, want[j] - e);
            }
            y[i] = Math.max((up + down) / 2, must);
        }
        for (int pass = 0; pass < 6; pass++) for (int t = 0; t < nodes.size(); t++) {              // a node's floor is a whole block; the way there bends to it
            if (nodes.get(t).loop() != k) continue;
            int a = nodes.get(t).at();
            double v = 2 * Math.ceil(y[a] / 2 - 0.01);
            for (int i = 0; i < n; i++) { double e = Math.abs(pos[i] - pos[a]); e = Math.min(e, len - e) * SLOPE; y[i] = Math.max(y[i], v - e); }
        }
        for (int i = 0; i < n; i++) {
            o.h2[i] = (int) Math.floor(y[i] + 0.01);
            double rise = o.h2[i] / 2.0 - o.g[i] - 1;
            o.deck[i] = o.stage >= 3 && !o.gap[i] && rise >= 3 && rise <= 9;
        }
        for (int t = 0; t < nodes.size(); t++) {
            Node q = nodes.get(t);
            if (q.loop() != k) continue;
            boolean on = true;
            int h = 2 * (int) Math.ceil(y[q.at()] / 2 - 0.01);
            for (int i = 0; i < n; i++) if (o.node[i] == t) { o.h2[i] = h; on &= !o.gap[i] && h / 2 - o.g[i] - 1 <= 12 && h / 2 - o.g[i] - 1 >= 3; }
            for (int i = 0; i < n; i++) if (o.node[i] == t) o.deck[i] = on && o.stage >= 3;
            if (q.kind() != GATE) floor(t, o.deck[q.at()] ? h / 2 : q.floor() + 4);
        }
        // no stubs
        int start = -1;
        for (int i = 0; i < n; i++) if (!o.deck[i]) { start = i; break; }
        if (start < 0) return;
        for (int i = 1; i <= n; ) {
            if (!o.deck[(start + i) % n]) { i++; continue; }
            int j = i;
            while (j <= n && o.deck[(start + j) % n]) j++;
            if (j - i < 14) for (int q = i; q < j; q++) if (o.node[(start + q) % n] < 0) o.deck[(start + q) % n] = false;
            i = j;
        }
    }

    /** Stairs up to the walkway: beside every gate, and one for every stretch that has none. */
    private void waysUp(int k, List<int[]> solid, List<int[]> streets, Land land) {
        Loop o = loops.get(k);
        int n = o.length();
        for (Node g : List.copyOf(nodes)) if (g.kind() == GATE && g.loop() == k) for (int dir : new int[]{1, -1}) {
            int i = g.at();
            while (o.node[Math.floorMod(i, n)] == o.node[g.at()]) i += dir;
            for (int off = 0; off <= 14; off++) if (flight(k, Math.floorMod(i + dir * off, n), solid, streets, land)) break;
        }
        for (int i = 0; i < n; i++) {
            if (!o.deck[i]) continue;
            boolean has = false;
            for (int[] r : ramps) if (r[0] == k) {
                int a = r[1], step = Math.floorMod(i - a, n) < n / 2 ? 1 : -1;
                boolean linked = true;
                for (int q = a; q != i && linked; q = Math.floorMod(q + step, n)) linked = o.deck[q];
                if (linked && Math.min(Math.floorMod(i - a, n), Math.floorMod(a - i, n)) < 70) has = true;
            }
            if (!has) flight(k, i, solid, streets, land);
        }
    }

    /**
     * A straight stair, two wide, from the walkway at line cell {@code i} down into the inside: {loop, i, x, z of the landing, dx, dz the way down, sx, sz to the second lane,
     * height twice, steps}. Of all that fit the one that keeps closest to the wall.
     */
    private boolean flight(int k, int i, List<int[]> solid, List<int[]> streets, Land land) {
        Loop o = loops.get(k);
        int n = o.length(), h2 = o.h2[i], top = (h2 + 1) / 2;
        if (!o.deck[i] || o.node[i] >= 0) return false;
        for (int[] r : ramps) if (r[0] == k && Math.min(Math.floorMod(i - r[1], n), Math.floorMod(r[1] - i, n)) < 12) return false;
        int[] best = null;
        double most = -1;
        for (int cz = -4; cz <= 4; cz++) for (int cx = -4; cx <= 4; cx++) {
            int x = o.x[i] + cx, z = o.z[i] + cz;
            if (nearest(k, x, z) != i || !inside(k, x, z) || away(k, x, z) < 6 || away(k, x, z) > 13) continue;
            for (int[] d : SIDES) for (int s = -1; s <= 1; s += 2) {
                int sx = -d[1] * s, sz = d[0] * s;
                if (!joins(o, k, x, z, h2) && !joins(o, k, x + sx, z + sz, h2)) continue;
                int steps = 0;
                double close = 0;
                boolean ok = clear(k, x, z, solid, streets, land) && clear(k, x + sx, z + sz, solid, streets, land);
                for (int e = 1; ok && e < 16; e++) {
                    int a = x + d[0] * e, c = z + d[1] * e;
                    ok = clear(k, a, c, solid, streets, land) && clear(k, a + sx, c + sz, solid, streets, land) && !onDeck(o, k, a, c) && !onDeck(o, k, a + sx, c + sz);
                    if (nearest(k, a, c) >= 0) close++;
                    if (top - e <= land.ground(a, c) + 1) { steps = e - 1; break; }
                }
                if (!ok || steps < 2) continue;
                double score = close / steps + (away(k, x, z) < 10 ? 0.2 : 0);
                if (score > most) { most = score; best = new int[]{k, i, x, z, d[0], d[1], sx, sz, h2, steps}; }
            }
        }
        if (best == null) return false;
        ramps.add(best);
        return true;
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    boolean onDeck(Loop o, int k, int x, int z) {
        int j = nearest(k, x, z);
        return j >= 0 && o.deck[j] && inside(k, x, z) && away(k, x, z) > 0 && away(k, x, z) <= 5;
    }

    /** Does the walkway run beside (or through) this cell at this height? */
    private boolean joins(Loop o, int k, int x, int z, int h2) {
        for (int[] d : SIDES) if (onDeck(o, k, x + d[0], z + d[1]) && Math.abs(o.h2[nearest(k, x + d[0], z + d[1])] - h2) <= 1) return true;
        return false;
    }

    private boolean clear(int k, int x, int z, List<int[]> solid, List<int[]> streets, Land land) {
        if (!inside(k, x, z) || !free(solid, x, z, 1) || k == 0 && !free(streets, x, z, 0) || land.wet(x, z) || nearest(k, x, z) >= 0 && away(k, x, z) == 0) return false;
        if (fort != null && (k == 0 ? Math.hypot(x - fort[0], z - fort[1]) < FORT + 3 : Math.max(Math.abs(x - fort[0]), Math.abs(z - fort[1])) < 5)) return false;
        for (Node t : nodes) {
            int across = Math.abs((x - t.x()) * t.nz() + (z - t.z()) * t.nx()), along = Math.abs((x - t.x()) * t.nx() + (z - t.z()) * t.nz());
            if (t.kind() == GATE ? across <= OPEN + 1 && along <= 9 : Math.max(across, along) <= t.half() + (t.kind() == BLOCKHOUSE ? 2 : 1)) return false;
        }
        return !onStairs(x, z, 2);
    }

    /** Is a stair within {@code r} of this column? */
    boolean onStairs(int x, int z, int r) { return !free(flights(), x, z, r); }

    private List<int[]> flights() {
        List<int[]> out = new ArrayList<>();
        for (int[] f : ramps) {
            int a = f[2] + f[4] * (f[9] + 1), c = f[3] + f[5] * (f[9] + 1);
            out.add(new int[]{Math.min(Math.min(f[2], a), Math.min(f[2], a) + f[6]), Math.min(Math.min(f[3], c), Math.min(f[3], c) + f[7]), Math.max(Math.max(f[2], a), Math.max(f[2], a) + f[6]), Math.max(Math.max(f[3], c), Math.max(f[3], c) + f[7])});
        }
        return out;
    }

    /** Line cells in one box of {@link #ground}. */
    static final int RUN = 6;

    /** The ground this wall takes, as boxes {x0, z0, x1, z1}: first those along its line, in order, {@link #RUN} cells each, then its towers, gates and flights of steps. Not where it has a gap. */
    List<int[]> ground() {
        List<int[]> out = new ArrayList<>();
        for (Loop o : loops) for (int i = 0, pad = o.stage >= 3 ? 3 : 1; i < o.length(); i += RUN) {
            int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int k = i; k < Math.min(o.length(), i + RUN); k++) if (!o.gap[k]) { b[0] = Math.min(b[0], o.x[k] - pad); b[1] = Math.min(b[1], o.z[k] - pad); b[2] = Math.max(b[2], o.x[k] + pad); b[3] = Math.max(b[3], o.z[k] + pad); }
            if (b[0] <= b[2]) out.add(b);
        }
        for (Node n : nodes) { int h = n.half() + 1; out.add(new int[]{n.x() - h, n.z() - h, n.x() + h, n.z() + h}); }
        out.addAll(flights());
        return out;
    }

    // ================================================ looking things up ================================================

    /** Works out for every column near a line how far it is from it. Called once after planning or loading. */
    void index() {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Loop o : loops) for (int i = 0; i < o.length(); i++) { b[0] = Math.min(b[0], o.x[i]); b[1] = Math.min(b[1], o.z[i]); b[2] = Math.max(b[2], o.x[i]); b[3] = Math.max(b[3], o.z[i]); }
        ox = b[0] - BAND - 1; oz = b[1] - BAND - 1; w = b[2] - ox + BAND + 2; d = b[3] - oz + BAND + 2;
        int L = loops.size();
        near = new short[L][w * d]; dist = new byte[L][w * d]; in = new boolean[L][w * d];
        for (int k = 0; k < L; k++) {
            Loop o = loops.get(k);
            for (int i = 0; i < o.length(); i++) for (int dz = -BAND; dz <= BAND; dz++) for (int dx = -BAND; dx <= BAND; dx++) {
                int c = (o.z[i] + dz - oz) * w + o.x[i] + dx - ox, q = dx * dx + dz * dz;
                if (near[k][c] == 0 || q < dist[k][c]) { near[k][c] = (short) (i + 1); dist[k][c] = (byte) q; }
            }
            boolean[] out = new boolean[w * d];                                  // everything the outside can reach without crossing the line
            java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
            out[0] = true; q.add(0);
            while (!q.isEmpty()) {
                int c = q.poll(), x = c % w, z = c / w;
                for (int[] e : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int a = x + e[0], f = z + e[1];
                    if (a < 0 || f < 0 || a >= w || f >= d) continue;
                    int j = f * w + a;
                    if (out[j] || near[k][j] != 0 && dist[k][j] == 0) continue;
                    out[j] = true; q.add(j);
                }
            }
            for (int c = 0; c < w * d; c++) in[k][c] = !out[c];
        }
    }

    private int cell(int x, int z) { return x < ox || z < oz || x >= ox + w || z >= oz + d ? -1 : (z - oz) * w + x - ox; }

    /** Inside this loop, the line itself included. */
    boolean inside(int k, int x, int z) { int c = cell(x, z); return c >= 0 && in[k][c]; }

    /** The line cell nearest to (x, z), or -1 when none is within {@link #BAND}. */
    int nearest(int k, int x, int z) { int c = cell(x, z); return c < 0 ? -1 : near[k][c] - 1; }

    /** Squared distance to it. */
    int away(int k, int x, int z) { return dist[k][cell(x, z)]; }

    int[] box() { return new int[]{ox, oz, ox + w - 1, oz + d - 1}; }

    // =================================================== saving ===================================================

    /** Everything needed to build it again, as plain numbers. */
    int[] save() {
        List<Integer> v = new ArrayList<>(List.of(1, stage, (int) seed, (int) (seed >>> 32), fort == null ? 0 : 1, fort == null ? 0 : fort[0], fort == null ? 0 : fort[1], loops.size(), nodes.size(), ramps.size()));
        for (Loop o : loops) {
            v.add(o.stage); v.add(o.length());
            for (int i = 0; i < o.length(); i++) v.addAll(List.of(o.x[i], o.z[i], o.g[i], o.h2[i], (o.gap[i] ? 1 : 0) + (o.deck[i] ? 2 : 0), o.node[i]));
        }
        for (Node n : nodes) v.addAll(List.of(n.kind(), n.x(), n.z(), n.nx(), n.nz(), n.floor(), n.loop(), n.at()));
        for (int[] r : ramps) for (int q : r) v.add(q);
        return v.stream().mapToInt(Integer::intValue).toArray();
    }

    static FortPlan load(int[] v) {
        FortPlan p = new FortPlan();
        int c = 1;
        p.stage = v[c++]; p.seed = v[c++] & 0xFFFFFFFFL | (long) v[c++] << 32;
        if (v[c++] == 1) p.fort = new int[]{v[c], v[c + 1]};
        c += 2;
        int L = v[c++], N = v[c++], R = v[c++];
        for (int k = 0; k < L; k++) {
            Loop o = new Loop();
            o.stage = v[c++];
            int n = v[c++];
            o.x = new int[n]; o.z = new int[n]; o.g = new int[n]; o.h2 = new int[n]; o.gap = new boolean[n]; o.deck = new boolean[n]; o.node = new int[n];
            for (int i = 0; i < n; i++) { o.x[i] = v[c++]; o.z[i] = v[c++]; o.g[i] = v[c++]; o.h2[i] = v[c++]; int f = v[c++]; o.gap[i] = (f & 1) != 0; o.deck[i] = (f & 2) != 0; o.node[i] = v[c++]; }
            p.loops.add(o);
        }
        for (int k = 0; k < N; k++, c += 8) p.nodes.add(new Node(v[c], v[c + 1], v[c + 2], v[c + 3], v[c + 4], v[c + 5], v[c + 6], v[c + 7]));
        for (int k = 0; k < R; k++, c += 10) p.ramps.add(Arrays.copyOfRange(v, c, c + 10));
        p.index();
        return p;
    }
}
