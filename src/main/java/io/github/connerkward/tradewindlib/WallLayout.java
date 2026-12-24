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
 */
public final class WallLayout {
    public static final int WINDOW = 10, SPACING = 22;
    public static final int GATE_FLIGHT = 0, MID_FLIGHT = 1, TOWER_FLIGHT = 2;

    public final int n;
    public final int[] u, v, du, dv, type;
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
        u = new int[n]; v = new int[n]; du = new int[n]; dv = new int[n]; type = new int[n]; covered = new boolean[n];
        for (int i = 0; i < n; i++) {
            int[] c = path.get(i);
            u[i] = c[0]; v[i] = c[1]; type[i] = c[2];
            du[i] = c[0] == uMin ? -1 : c[0] == uMax ? 1 : 0;
            dv[i] = du[i] == 0 && c[1] == vMax ? 1 : du[i] == 0 && closed && c[1] == vMin ? -1 : 0;
            if (c[2] == TownWallPiece.TOWER) towers.add(i);
        }
        for (int t : towers) for (int i = 0; i < n; i++) if (inFootprint(t, u[i], v[i])) covered[i] = true;
    }

    private static long key(int u, int v) { return ((long) u << 32) ^ (v & 0xffffffffL); }

    /** Tower t's 3x3 footprint: centred on its cell shifted by the outward normal (flush with the wall's outer face). */
    public boolean inFootprint(int t, int cu, int cv) {
        return Math.abs(cu - (u[t] + du[t])) <= 1 && Math.abs(cv - (v[t] + dv[t])) <= 1;
    }

    /** True when cell i's footprint (depth 0..2) is inside any tower's. */
    public boolean towerCell(int cu, int cv) { for (int t : towers) if (inFootprint(t, cu, cv)) return true; return false; }

    private boolean free(boolean[] occ, int i, boolean ground) { return i >= 0 && i < n && (type[i] == TownWallPiece.WALL || !ground && type[i] == TownWallPiece.GATE) && !covered[i] && !occ[i]; }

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

    /** Inner neighbour of path cell i (depth -1), in plan coordinates. */
    public int[] inner(int i) { return new int[]{u[i] - du[i], v[i] - dv[i]}; }
}
