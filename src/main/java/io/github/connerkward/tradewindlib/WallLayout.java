package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of a walkable town wall (no Minecraft classes, so it is unit-testable). The wall is a ring path of cells (u, v) from the
 * quay-row tower on the u-min side, up that side, along the back and down the u-max side. Every ring cell is a wall 3 blocks thick
 * outward (depth 0 = the cell, 1, 2): depth 0 and 1 are the wall-walk (2 wide), depth 2 is the crenellated outer parapet. Corner towers
 * are 3x3, flush with the wall's outer face (centre shifted outward by the cell's normal), so no tower or flight stands on town ground.
 * Access flights (stairs up the wall's inner side) are planned here: one beside every gate run, one each side of every tower, and more
 * wherever two accesses would be more than {@link #SPACING} cells apart along the walk.
 *
 * <p>A stretch between two towers may run aslant (MM-662). Its cells still touch by their sides, so it is a fine staircase, and all of it has one outward axis: the one the
 * stretch runs across the more. Every row across the stretch is then one solid bar of wall; where two cells share a row, the inner one only widens the walk ({@link #deep}).
 */
public final class WallLayout {
    public static final int WINDOW = 10, SPACING = 22;
    public static final int GATE_FLIGHT = 0, MID_FLIGHT = 1, TOWER_FLIGHT = 2;

    public final int n;
    public final int[] u, v, du, dv, type;
    /** On a stretch that runs aslant: no gate, stairs or castle there. */
    public final boolean[] slant;
    /** How many blocks of wall stand at this cell, outward from it: 3, or 1 for the inner of two cells in one row of a slanting stretch. */
    public final int[] deep;
    public final boolean[] covered;                 // inside a tower's footprint (the tower builds it)
    public final List<Integer> towers = new ArrayList<>();
    /** {start path index, direction (+1 / -1), length in cells, kind}. */
    public final List<int[]> flights = new ArrayList<>();

    /** True for a village wall (MM-D628): a closed ring with a front wall, so the path wraps and every side has an outward normal. */
    public final boolean closed;

    public WallLayout(int[] cells) { this(cells, false); }

    public WallLayout(int[] cells, boolean closed) {
        this.closed = closed;
        Map<Long, int[]> map = new HashMap<>();
        int uMin = Integer.MAX_VALUE, uMax = Integer.MIN_VALUE, vMax = Integer.MIN_VALUE, vMin = Integer.MAX_VALUE;
        for (int i = 0; i + 2 < cells.length; i += 3) {
            if (cells[i + 2] == TownWallPiece.QUAY) continue;
            map.put(key(cells[i], cells[i + 1]), new int[]{cells[i], cells[i + 1], cells[i + 2]});   // later entries (towers) win
            uMin = Math.min(uMin, cells[i]); uMax = Math.max(uMax, cells[i]); vMax = Math.max(vMax, cells[i + 1]); vMin = Math.min(vMin, cells[i + 1]);
        }
        List<int[]> path = new ArrayList<>();
        int[] start = null;
        for (int[] c : map.values()) if (c[2] == TownWallPiece.TOWER && (start == null || c[0] < start[0] || c[0] == start[0] && c[1] < start[1])) start = c;
        java.util.Set<Long> seen = new java.util.HashSet<>();
        int[][] nb = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};
        for (int[] cur = start; cur != null; ) {
            path.add(cur); seen.add(key(cur[0], cur[1]));
            int[] next = null;
            for (int[] d : nb) {
                long k = key(cur[0] + d[0], cur[1] + d[1]);
                if (map.containsKey(k) && !seen.contains(k)) { next = map.get(k); break; }
            }
            cur = next;
        }
        n = path.size();
        if (closed) {                                            // always walked the same way round, or outward would be inward
            long area = 0;
            for (int i = 0; i < n; i++) { int[] a = path.get(i), b = path.get((i + 1) % n); area += (long) a[0] * b[1] - (long) b[0] * a[1]; }
            if (area > 0) java.util.Collections.reverse(path.subList(1, n));
        }
        u = new int[n]; v = new int[n]; du = new int[n]; dv = new int[n]; type = new int[n]; covered = new boolean[n];
        for (int i = 0; i < n; i++) {
            int[] c = path.get(i);
            u[i] = c[0]; v[i] = c[1]; type[i] = c[2];
            if (closed) {
                // outward is (-dv, du) of each step along the path. A corner that sticks out looks sideways (u), one that bends in looks both ways,
                // so its tower covers the square where the two thick walls would run into each other
                int[] a = path.get(Math.floorMod(i - 1, n)), b = path.get((i + 1) % n);
                int au = -(c[1] - a[1]), av = c[0] - a[0], bu = -(b[1] - c[1]), bv = b[0] - c[0];
                boolean straight = au == bu && av == bv, in = !straight && (c[0] - a[0]) * (b[1] - c[1]) - (c[1] - a[1]) * (b[0] - c[0]) > 0;
                du[i] = straight || au != 0 ? au : bu;
                dv[i] = straight ? av : in ? av != 0 ? av : bv : 0;
            } else {
                du[i] = c[0] == uMin ? -1 : c[0] == uMax ? 1 : 0;
                dv[i] = du[i] == 0 && c[1] == vMax ? 1 : 0;
            }
            if (c[2] == TownWallPiece.TOWER) towers.add(i);
        }
        slant = new boolean[n]; deep = new int[n];
        java.util.Arrays.fill(deep, 3);
        if (closed) aslant();
        for (int t : towers) for (int i = 0; i < n; i++) if (inFootprint(t, u[i], v[i])) covered[i] = true;
    }

    /** Gives every stretch from tower to tower that is not along one axis its outward axis, and the towers between stretches theirs. */
    private void aslant() {
        int k = towers.size();
        if (k < 3) return;
        int[][] normal = new int[k][];                         // of the stretch after each tower
        boolean any = false;
        for (int q = 0; q < k; q++) {
            int a = towers.get(q), b = towers.get((q + 1) % k), x = u[b] - u[a], y = v[b] - v[a];
            boolean alongU = Math.abs(x) >= Math.abs(y);
            normal[q] = alongU ? new int[]{0, Integer.signum(x)} : new int[]{-Integer.signum(y), 0};
            if (x == 0 || y == 0) continue;
            any = true;
            for (int i = (a + 1) % n; i != b; i = (i + 1) % n) { slant[i] = true; du[i] = normal[q][0]; dv[i] = normal[q][1]; }
            for (int i = (a + 1) % n; i != b; i = (i + 1) % n) for (int j : new int[]{Math.floorMod(i - 1, n), (i + 1) % n})
                if ((alongU ? u[j] == u[i] : v[j] == v[i]) && (u[j] - u[i]) * du[i] + (v[j] - v[i]) * dv[i] > 0) deep[i] = 1;
        }
        if (!any) return;
        for (int q = 0; q < k; q++) {
            int p = Math.floorMod(q - 1, k), t = towers.get(q), a = towers.get(p), b = towers.get((q + 1) % k);
            if (u[a] != u[t] && v[a] != v[t] || u[b] != u[t] && v[b] != v[t]) {
                boolean in = (long) (u[t] - u[a]) * (v[b] - v[t]) - (long) (v[t] - v[a]) * (u[b] - u[t]) > 0;
                int[] x = normal[p], y = normal[q];
                if (x[0] == y[0] && x[1] == y[1]) { du[t] = x[0]; dv[t] = x[1]; }
                else { du[t] = x[0] != 0 ? x[0] : y[0]; dv[t] = in ? x[1] != 0 ? x[1] : y[1] : 0; }
                for (int j : new int[]{Math.floorMod(t - 1, n), (t + 1) % n}) if (u[j] == u[t] + du[t] && v[j] == v[t] + dv[t]) { du[t] = 0; dv[t] = x[1] != 0 ? x[1] : y[1]; break; }     // not on to the wall itself
            }
        }
    }

    /** The other cell of i's row across a slanting stretch, or -1. */
    int partner(int i) {
        if (!slant[i]) return -1;
        for (int j : new int[]{Math.floorMod(i - 1, n), (i + 1) % n}) if (slant[j] && du[j] == du[i] && dv[j] == dv[i] && (du[i] == 0 ? u[j] == u[i] : v[j] == v[i])) return j;
        return -1;
    }

    /** The next cell one row on along the wall. */
    int next(int i, int dir) {
        int j = closed ? Math.floorMod(i + dir, n) : i + dir;
        return j >= 0 && j < n && j == partner(i) ? closed ? Math.floorMod(j + dir, n) : j + dir : j;
    }

    private static long key(int u, int v) { return ((long) u << 32) ^ (v & 0xffffffffL); }

    /** Tower t's 3x3 footprint: centred on its cell shifted by the outward normal (flush with the wall's outer face). */
    public boolean inFootprint(int t, int cu, int cv) {
        return Math.abs(cu - (u[t] + du[t])) <= 1 && Math.abs(cv - (v[t] + dv[t])) <= 1;
    }

    /** True when cell i's footprint (depth 0..2) is inside any tower's. */
    public boolean towerCell(int cu, int cv) { for (int t : towers) if (inFootprint(t, cu, cv)) return true; return false; }

    private boolean free(boolean[] occ, int i, boolean ground) { return i >= 0 && i < n && (type[i] == TownWallPiece.WALL || !ground && type[i] == TownWallPiece.GATE) && !covered[i] && !slant[i] && !occ[i]; }

    private java.util.function.BiPredicate<Integer, Integer> innerOk = (a, b) -> true;

    /** A flight window: free wall cells, and for a ground flight (gate / mid) the inner cells its stairs stand on must be plain town ground. */
    private boolean window(boolean[] occ, int start, int dir, int len, boolean ground) {
        for (int k = 0; k < len; k++) {
            int i = start + dir * k;
            if (!free(occ, i, ground)) return false;
            if (ground && !innerOk.test(u[i] - du[i], v[i] - dv[i])) return false;
        }
        return true;
    }

    private void take(boolean[] occ, int start, int dir, int len, int kind) {
        for (int k = 0; k < len; k++) occ[start + dir * k] = true;
        flights.add(new int[]{start, dir, len, kind});
    }

    /** Plans the flights; towerUp = steps of a tower flight; innerOk(u, v) = plan cell is plain town ground (a ground flight's stairs stand there, against the wall's inner face). */
    public void plan(int towerUp, java.util.function.BiPredicate<Integer, Integer> innerOk) {
        this.innerOk = innerOk;
        boolean[] occ = new boolean[n];
        for (int t : towers) {
            for (int dir : new int[]{1, -1}) {                 // first uncovered cell beyond the tower's footprint, each way
                int s = t + dir;
                while (s >= 0 && s < n && covered[s]) s += dir;
                if (towerUp > 0 && window(occ, s, dir, towerUp, false)) take(occ, s, dir, towerUp, TOWER_FLIGHT);
            }
        }
        for (int a = 0; a < n; a++) {                          // runs of gate cells
            if (type[a] != TownWallPiece.GATE || a > 0 && type[a - 1] == TownWallPiece.GATE) continue;
            int b = a; while (b + 1 < n && type[b + 1] == TownWallPiece.GATE) b++;
            for (int[] o : new int[][]{{b + 1, 1}, {a - 1, -1}}) if (window(occ, o[0], o[1], WINDOW, true)) take(occ, o[0], o[1], WINDOW, GATE_FLIGHT);
        }
        for (boolean again = true; again; ) {                  // ground flights: the walk must reach a way down every SPACING cells
            again = false;
            List<Integer> tops = new ArrayList<>();
            for (int[] f : flights) if (f[3] != TOWER_FLIGHT) tops.add(f[0] + f[1] * (f[2] - 1));
            tops.add(-1); tops.add(n);
            java.util.Collections.sort(tops);
            for (int k = 0; k + 1 < tops.size() && !again; k++) {
                int lo = tops.get(k), hi = tops.get(k + 1);
                if (hi - lo <= SPACING) continue;
                int mid = (lo + hi) / 2;
                for (int off = 0; off < (hi - lo) / 2 && !again; off++) for (int sgn : new int[]{1, -1}) for (int dir : new int[]{1, -1}) {
                    int top = mid + sgn * off, s0 = top - dir * (WINDOW - 1);
                    if (top <= lo || top >= hi || !window(occ, s0, dir, WINDOW, true)) continue;
                    take(occ, s0, dir, WINDOW, MID_FLIGHT); again = true; break;
                }
            }
        }
    }

    /**
     * Wall-top heights per ring cell: {@code target[i]} (the terrain-following ideal), {@code lowest[i]} (a floor, e.g. a gate's lintel).
     * Cells of one flight window share one height (flat, so the stairs reach it); a tower, its footprint cells and the tower flights beside it
     * share one. Neighbours then differ by at most 1: wherever they do not, the lower side is raised (never lowered), so it converges.
     */
    public int[] heights(int[] target, int[] lowest) {
        int[] t = new int[n], grp = new int[n];
        java.util.Arrays.fill(grp, -1);
        List<List<Integer>> groups = new ArrayList<>();
        for (int[] f : flights) {
            if (f[3] == TOWER_FLIGHT) continue;
            List<Integer> g = new ArrayList<>();
            for (int k = -1; k <= f[2]; k++) { int i = f[0] + f[1] * k; if (i >= 0 && i < n) g.add(i); }   // one flat margin cell at each end
            groups.add(g);
        }
        for (int tw : towers) {
            int lo = tw, hi = tw;
            while (lo > 0 && (covered[lo - 1] || towerWindow(lo - 1))) lo--;
            while (hi + 1 < n && (covered[hi + 1] || towerWindow(hi + 1))) hi++;
            lo = Math.max(0, lo - 1); hi = Math.min(n - 1, hi + 1);
            List<Integer> g = new ArrayList<>();
            for (int i = lo; i <= hi; i++) g.add(i);
            groups.add(g);
        }
        for (int i = 0; i < n; i++) { int j = partner(i); if (j > i) groups.add(new ArrayList<>(List.of(i, j))); }     // one row of a slanting stretch is level
        for (boolean merged = true; merged; ) {            // groups that share a cell are one group (a flight beside a tower, two windows side by side)
            merged = false;
            outer:
            for (int a = 0; a < groups.size(); a++) for (int b = a + 1; b < groups.size(); b++) {
                if (java.util.Collections.disjoint(groups.get(a), groups.get(b))) continue;
                java.util.Set<Integer> u = new java.util.TreeSet<>(groups.get(a)); u.addAll(groups.get(b));
                groups.set(a, new ArrayList<>(u)); groups.remove(b); merged = true; break outer;
            }
        }
        for (int i = 0; i < n; i++) t[i] = Math.max(target[i], lowest[i]);
        for (int gi = 0; gi < groups.size(); gi++) {
            int m = Integer.MIN_VALUE;                    // not 0: ground may lie below y 0 (superflat), and the gates pulled the whole wall up there
            for (int i : groups.get(gi)) { m = Math.max(m, t[i]); grp[i] = gi; }
            for (int i : groups.get(gi)) t[i] = m;
        }
        for (int pass = 0; pass < 5000; pass++) {
            boolean ch = false;
            for (int i = 0; i + 1 < n + (closed ? 1 : 0); i++) {
                int j = (i + 1) % n;
                int a = t[i], b = t[j];
                if (a < b - 1) { raise(t, grp, groups, i, b - 1); ch = true; }
                else if (b < a - 1) { raise(t, grp, groups, j, a - 1); ch = true; }
            }
            if (!ch) break;
        }
        for (int round = 0; round < 3; round++)           // a one-cell peak has a step down on both sides and no room for a stair: shave it
            for (int i = 1; i + 1 < n; i++)
                if (grp[i] < 0 && t[i] > Math.max(t[i - 1], t[i + 1]) && Math.max(t[i - 1], t[i + 1]) >= lowest[i]) t[i] = Math.max(t[i - 1], t[i + 1]);
        return t;
    }

    private boolean towerWindow(int i) {
        for (int[] f : flights) if (f[3] == TOWER_FLIGHT && (i - f[0]) * f[1] >= 0 && (i - f[0]) * f[1] < f[2]) return true;
        return false;
    }

    private void raise(int[] t, int[] grp, List<List<Integer>> groups, int i, int val) {
        if (grp[i] < 0) { t[i] = Math.max(t[i], val); return; }
        for (int j : groups.get(grp[i])) t[j] = Math.max(t[j], val);
    }

    /** The straight sides of a closed ring: {@code {u, v of the first corner, step u, step v, steps to the next corner, outward u, outward v}}. */
    public List<int[]> sides() {
        List<int[]> res = new ArrayList<>();
        if (!closed || n < 8) return res;
        for (int i = 0; i < n; i++) {
            int h = Math.floorMod(i - 1, n), j = (i + 1) % n, su = u[j] - u[i], sv = v[j] - v[i];
            if (slant[i] || slant[j] || !slant[h] && u[i] - u[h] == su && v[i] - v[h] == sv) continue;
            int len = 1;
            while (len < n && !slant[(i + len + 1) % n] && u[(i + len + 1) % n] - u[(i + len) % n] == su && v[(i + len + 1) % n] - v[(i + len) % n] == sv) len++;
            res.add(new int[]{u[i], v[i], su, sv, len, -sv, su});
        }
        return res;
    }

    /** The slanting stretches of a closed ring: {@code {first cell after the tower, how many cells}}. */
    public List<int[]> slants() {
        List<int[]> res = new ArrayList<>();
        for (int i = 0; i < n; i++) if (slant[i] && !slant[Math.floorMod(i - 1, n)]) { int len = 1; while (len < n && slant[(i + len) % n]) len++; res.add(new int[]{i, len}); }
        return res;
    }

    /** Shorter pieces of wall than this between two stretches of water are left out. */
    public static final int STUB = 8;

    /**
     * The cells to leave out so the wall never stands in water (MM-619, Conner: "walls should not go on top of water bodies"): the wet ones, the whole of a gate
     * or tower that is partly in the water, and scraps of wall shorter than {@link #STUB} between two waters.
     */
    public boolean[] leftOut(boolean[] wet) {
        boolean[] out = wet.clone();
        for (int t : towers) {
            boolean any = false;
            for (int i = 0; i < n; i++) any |= wet[i] && inFootprint(t, u[i], v[i]);
            if (any) for (int i = 0; i < n; i++) if (inFootprint(t, u[i], v[i])) out[i] = true;
        }
        for (int a = 0; a < n; a++) {
            if (type[a] != TownWallPiece.GATE || a > 0 && type[a - 1] == TownWallPiece.GATE) continue;
            int b = a; boolean any = false;
            for (; b < n && type[b] == TownWallPiece.GATE; b++) any |= wet[b];
            if (any) for (int i = a; i < b; i++) out[i] = true;
        }
        int from = -1;
        for (int i = 0; i < n && from < 0; i++) if (out[i]) from = i;
        if (from < 0) return out;                              // dry all round
        for (int k = 1, run = 0; k <= n; k++) {                // once round from a gap, so a piece across the start counts whole
            int i = (from + k) % n;
            boolean gap = out[i] || !closed && i == 0;
            if (gap) { if (run > 0 && run < STUB && out[i]) for (int q = 1; q <= run; q++) out[Math.floorMod(i - q, n)] = true; run = 0; }
            if (!out[i]) run++;
        }
        return out;
    }

    /** Where a tower finishes the wall at the water: the middle of the last three cells before a gap, if they are plain wall and carry no stairs. */
    public List<Integer> shoreTowers(boolean[] out) {
        List<Integer> res = new ArrayList<>();
        for (int i = 0; i < n; i++) for (int dir : new int[]{1, -1}) {
            if (out[i] || !closed && (i + dir < 0 || i + dir >= n) || !out[Math.floorMod(i + dir, n)]) continue;
            boolean plain = true;
            for (int k = 0; k < 3 && plain; k++) {
                int c = Math.floorMod(i - dir * k, n);
                plain = !out[c] && type[c] == TownWallPiece.WALL && !covered[c] && du[c] == du[i] && dv[c] == dv[i];
                for (int[] f : flights) { int q = (c - f[0]) * f[1]; if (q >= 0 && q < f[2]) plain = false; }
            }
            if (plain) res.add(Math.floorMod(i - dir, n));
        }
        return res;
    }

    /** Inner neighbour of path cell i (depth -1), in plan coordinates. */
    public int[] inner(int i) { return new int[]{u[i] - du[i], v[i] - dv[i]}; }
}
