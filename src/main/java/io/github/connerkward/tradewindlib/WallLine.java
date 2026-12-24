// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a village's wall along its outline in few straight stretches at any slant (MM-662, Conner: "can you just make some diagonal walls instead of this snaking
 * manoeuvre"). The outline that {@link WallShape} finds goes round water in right-angled steps, and along a slanting shore those steps fold back and forth. Here
 * places along it are joined by the chain of straight stretches that costs least: length, corners, and bad ground crossed. A stretch keeps clear of the houses and
 * leaves none outside, and at a gate the wall stays as it was. Pure geometry, unit-tested.
 */
final class WallLine {
    private WallLine() {}

    /** Blocks along the outline between places a corner may stand; longest slanting stretch; what a corner and a block of bad ground cost, in blocks of wall. */
    private static final int STEP = 5, LONGEST = 84, CORNER = 14, BAD = 12;
    /** Straight wall on either side of a gate: room for its stairs. */
    private static final int GATE_ROOM = WallLayout.WINDOW + 3;
    /** Two stretches that do not meet keep this far apart. */
    private static final int APART = 7;
    /** The sharpest turn, as the cosine: about 115 degrees. */
    private static final double SHARPEST = -0.42;

    /** The ring in straight stretches, as the same triples; null when no better line is found. */
    static int[] straighten(int[] cells, int uR, int vB, List<int[]> houses, WallShape.Style s, WallShape.Bad bad) {
        WallLayout lay = new WallLayout(cells, true);
        int n = lay.n;
        if (n != cells.length / 3) return null;
        boolean[] held = new boolean[n];                         // the wall stays as it is here
        for (int i = 0; i < n; i++) if (lay.type[i] == WallRing.GATE) for (int k = -GATE_ROOM; k <= GATE_ROOM; k++) {
            int c = Math.floorMod(i + k, n);
            if (lay.u[c] == lay.u[i] || lay.v[c] == lay.v[i]) held[c] = true;
        }
        boolean[] bent = new boolean[n];                         // moved in from the rectangle: only there the line is drawn anew
        for (int i = 0; i < n; i++) bent[i] = lay.u[i] != 0 && lay.v[i] != 0 && lay.u[i] != uR && lay.v[i] != vB;
        // places: corners, the ends of what is held, and some between
        int start = -1;
        for (int i = 0; i < n && start < 0; i++) if (held[i] && !held[Math.floorMod(i - 1, n)]) start = i;
        if (start < 0) start = longest(lay);
        List<Integer> at = new ArrayList<>();
        for (int k = 0, last = -99; k < n; k++) {
            int i = (start + k) % n;
            boolean edge = held[i] != held[Math.floorMod(i - 1, n)] || held[i] != held[(i + 1) % n], corner = lay.type[i] == WallRing.TOWER;
            if (k == 0 || edge || corner || !held[i] && k - last >= STEP) { at.add(i); last = k; }
        }
        return draw(lay, held, bent, at, houses, s, bad, new HashMap<>(), cells);
    }

    /** The cheapest chain of stretches over these places. */
    private static int[] draw(WallLayout lay, boolean[] held, boolean[] bent, List<Integer> at, List<int[]> houses, WallShape.Style s, WallShape.Bad bad, Map<Long, Double> wet, int[] cells) {
        int n = lay.n;
        int p = at.size();
        double[] cost = new double[p + 1];
        int[] from = new int[p + 1];
        java.util.Arrays.fill(cost, Double.MAX_VALUE);
        cost[0] = 0;
        for (int b = 1; b <= p; b++) for (int a = b - 1; a >= 0; a--) {
            int i = at.get(a), j = at.get(b % p), len = Math.floorMod(j - i, n);
            boolean along = straight(lay, i, len);
            if (cost[a] == Double.MAX_VALUE || a == 0 && b == p) continue;
            if (!along) {
                boolean gate = false, moved = false;
                for (int k = 1; k < len && !gate; k++) { gate = held[(i + k) % n]; moved |= bent[(i + k) % n]; }
                if (gate) break;                                 // no stretch passes over a gate, nor a longer one
                if (!moved) continue;
            }
            double d = Math.hypot(lay.u[j] - lay.u[i], lay.v[j] - lay.v[i]);
            if (!along && d > LONGEST) continue;
            double c = cost[a] + d + CORNER;
            if (c >= cost[b] || !along && !clear(lay, i, len, houses)) continue;
            c += BAD * bad(lay.u[i], lay.v[i], lay.u[j], lay.v[j], s, bad, wet);
            if (c < cost[b]) { cost[b] = c; from[b] = a; }
        }
        if (cost[p] == Double.MAX_VALUE) return null;
        List<int[]> v = new ArrayList<>();
        List<Integer> which = new ArrayList<>();
        for (int b = p; b > 0; b = from[b]) which.add(0, at.get(from[b]));
        int m = which.size();
        for (int k = 0; k < m; k++) {                            // folds back on itself here: drawn again without this corner
            int a = which.get(Math.floorMod(k - 1, m)), b = which.get(k), c = which.get((k + 1) % m);
            double x = lay.u[b] - lay.u[a], y = lay.v[b] - lay.v[a], z = lay.u[c] - lay.u[b], w = lay.v[c] - lay.v[b];
            if (x * z + y * w >= SHARPEST * Math.hypot(x, y) * Math.hypot(z, w)) continue;
            if (b == at.get(0) || held[b]) return null;
            List<Integer> rest = new ArrayList<>(at);
            rest.remove((Integer) b);
            return draw(lay, held, bent, rest, houses, s, bad, wet, cells);
        }
        for (int i : which) v.add(new int[]{lay.u[i], lay.v[i]});
        for (boolean ch = true; ch; ) {                          // no corner where the line goes straight on
            ch = false;
            for (int k = 0; k < v.size() && v.size() > 3; k++) {
                int[] a = v.get(Math.floorMod(k - 1, v.size())), b = v.get(k), c = v.get((k + 1) % v.size());
                if ((long) (b[0] - a[0]) * (c[1] - b[1]) == (long) (b[1] - a[1]) * (c[0] - b[0])) { v.remove(k); ch = true; break; }
            }
        }
        return cells(v, cells);
    }

    private static int longest(WallLayout lay) {
        int best = 0, at = 0;
        for (int[] s : lay.sides()) if (s[4] > best) { best = s[4]; for (int i = 0; i < lay.n; i++) if (lay.u[i] == s[0] && lay.v[i] == s[1]) at = i; }
        return at;
    }

    private static boolean straight(WallLayout lay, int i, int len) {
        int j = (i + len) % lay.n;
        return Math.abs(lay.u[j] - lay.u[i]) + Math.abs(lay.v[j] - lay.v[i]) == len && (lay.u[j] == lay.u[i] || lay.v[j] == lay.v[i]);
    }

    /** The stretch from cell i to the one {@code len} further cuts no house, comes near none, and leaves none outside. */
    private static boolean clear(WallLayout lay, int i, int len, List<int[]> houses) {
        int j = (i + len) % lay.n, m = WallShape.HOUSE;
        int ax = lay.u[i], ay = lay.v[i], bx = lay.u[j], by = lay.v[j];
        for (int[] h : houses) {
            if (crosses(ax, ay, bx, by, h[0] - m, h[1] - m, h[2] + m, h[3] + m)) return false;
            double hx = (h[0] + h[2]) / 2.0, hy = (h[1] + h[3]) / 2.0;
            boolean in = false;                                  // between the stretch and the outline it takes the place of?
            for (int k = 0; k <= len; k++) {
                int c = (i + k) % lay.n, e = k == len ? i : (c + 1) % lay.n;
                if ((lay.v[c] > hy) != (lay.v[e] > hy) && hx < (lay.u[e] - lay.u[c]) * (hy - lay.v[c]) / (lay.v[e] - lay.v[c]) + lay.u[c]) in = !in;
            }
            if (in) return false;                                // it was inside, and would be outside
        }
        return true;
    }

    /** Does the line from a to b touch the box? */
    private static boolean crosses(double ax, double ay, double bx, double by, double x0, double y0, double x1, double y1) {
        double lo = 0, hi = 1, dx = bx - ax, dy = by - ay;
        double[][] q = {{-dx, ax - x0}, {dx, x1 - ax}, {-dy, ay - y0}, {dy, y1 - ay}};
        for (double[] e : q) {
            if (e[0] == 0) { if (e[1] < 0) return false; continue; }
            double t = e[1] / e[0];
            if (e[0] < 0) lo = Math.max(lo, t); else hi = Math.min(hi, t);
            if (lo > hi) return false;
        }
        return true;
    }

    /** Blocks of the stretch that would stand on bad ground, or right beside it. */
    private static double bad(int ax, int ay, int bx, int by, WallShape.Style s, WallShape.Bad bad, Map<Long, Double> known) {
        long id = key(ax * 1024 + ay, bx * 1024 + by);
        Double old = known.get(id);
        if (old != null) return old;
        double d = Math.hypot(bx - ax, by - ay), nx = -(by - ay) / Math.max(1, d), ny = (bx - ax) / Math.max(1, d), sum = 0;
        for (double t = 0; t <= d; t += 3) {
            double x = ax + (bx - ax) * t / Math.max(1, d), y = ay + (by - ay) * t / Math.max(1, d);
            if (bad.at((int) Math.round(x), (int) Math.round(y)) || bad.at((int) Math.round(x + nx * (s.thick() + 1)), (int) Math.round(y + ny * (s.thick() + 1)))) sum += 3;
        }
        known.put(id, sum);
        return sum;
    }

    /** The cells of the line through these corners: neighbours touch by their sides, and no other two cells touch. Null when that cannot be. */
    static int[] cells(List<int[]> corners, int[] before) {
        int k = corners.size();
        if (k < 3) return null;
        List<int[]> path = new ArrayList<>();                    // u, v, corner?
        for (int q = 0; q < k; q++) {
            int[] a = corners.get(q), b = corners.get((q + 1) % k);
            int x = b[0] - a[0], y = b[1] - a[1], ax = Math.abs(x), ay = Math.abs(y), sx = Integer.signum(x), sy = Integer.signum(y);
            path.add(new int[]{a[0], a[1], 1});
            int u = a[0], v = a[1], big = Math.max(ax, ay), small = Math.min(ax, ay);
            for (int t = 1; t <= big; t++) {
                int side = (2 * t * small + big) / (2 * big);     // how far across after t steps along
                int nu = ax >= ay ? a[0] + sx * t : a[0] + sx * side, nv = ax >= ay ? a[1] + sy * side : a[1] + sy * t;
                if (nu != u && nv != v) path.add(ax >= ay ? new int[]{nu, v, 0} : new int[]{u, nv, 0});      // along first, then across: at most two cells a row
                if (t < big) path.add(new int[]{nu, nv, 0});
                u = nu; v = nv;
            }
        }
        // where two stretches meet at a sharp corner their first cells may touch: the corner moves in to where they part
        for (boolean ch = true; ch; ) {
            ch = false;
            int n = path.size();
            for (int i = 0; i < n && !ch; i++) if (path.get(i)[2] == 1) for (int w = 6; w >= 2 && !ch; w--) for (int a = 0; a <= w && !ch; a++) {
                int[] x = path.get(Math.floorMod(i - a, n)), y = path.get(Math.floorMod(i + w - a, n));
                if (Math.abs(x[0] - y[0]) + Math.abs(x[1] - y[1]) > 1) continue;
                java.util.Set<int[]> gone = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                boolean same = x[0] == y[0] && x[1] == y[1];
                for (int z = 1; z < w + (same ? 1 : 0); z++) gone.add(path.get(Math.floorMod(i - a + z, n)));
                for (int[] g : gone) if (g != path.get(i) && g[2] == 1) return null;
                if (gone.isEmpty()) continue;
                if (gone.contains(path.get(i))) x[2] = 1;
                path.removeIf(gone::contains);
                ch = true;
            }
        }
        int n = path.size();
        Map<Long, Integer> where = new HashMap<>();
        for (int i = 0; i < n; i++) if (where.put(key(path.get(i)[0], path.get(i)[1]), i) != null) return null;
        for (int i = 0; i < n; i++) for (int a = -APART; a <= APART; a++) for (int b = -APART; b <= APART; b++) {
            Integer j = where.get(key(path.get(i)[0] + a, path.get(i)[1] + b));
            if (j == null || j == i) continue;
            int far = Math.min(Math.floorMod(j - i, n), Math.floorMod(i - j, n));
            if (far > 1 && Math.abs(a) + Math.abs(b) == 1 || far > 2 && Math.abs(a) <= 1 && Math.abs(b) <= 1 || far > 4 * APART) return null;
        }
        Map<Long, Integer> was = new HashMap<>();
        int gates = 0;
        for (int i = 0; i + 2 < before.length; i += 3) if (before[i + 2] == WallRing.GATE) { was.put(key(before[i], before[i + 1]), WallRing.GATE); gates++; }
        List<Integer> res = new ArrayList<>();
        for (int[] c : path) {
            boolean gate = was.containsKey(key(c[0], c[1]));
            if (gate) { gates--; if (c[2] == 1) return null; }
            WallRing.add(res, c[0], c[1], c[2] == 1 ? WallRing.TOWER : gate ? WallRing.GATE : WallRing.WALL);
        }
        return gates != 0 ? null : res.stream().mapToInt(Integer::intValue).toArray();
    }

    private static long key(int u, int v) { return ((long) u << 32) ^ (v & 0xffffffffL); }
}
