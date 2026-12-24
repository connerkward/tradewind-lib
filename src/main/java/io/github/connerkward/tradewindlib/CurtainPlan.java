// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * Plan of a town's curtain wall as hill towns built them (docs/research/2026-12-21-hillside-walls.md), pure part (tested in {@code CurtainPlanTest}):
 * <ul><li>the line hugs the houses: their rectangle with its empty corners cut away, long straight runs only;</li>
 * <li>the top keeps one height above the ground and steps up and down with it; it never evens out a slope;</li>
 * <li>a cliff needs no wall: the line stops there with a tower;</li>
 * <li>towers stand at the corners, where the wall stops, and along the runs, a taller one at the highest point;</li>
 * <li>gates only where a street leaves (each road that crosses the line; for streets that end short of it one a side), and a gatehouse only on level ground.</li></ul>
 */
public final class CurtainPlan {
    /** Free blocks between the houses and the wall's outer line (the wall is 3 thick, inward). */
    static final int MARGIN = 6;
    /** Wall walk above the ground outside; most it may stand above it where the walk must climb to meet a gate or a step. */
    static final int HEIGHT = 6, MOST = 9;
    /** A street that ends this near the wall, with no house between, leads out of the town. */
    static final int REACH = 18;
    static final int ROOM = 14, NOTCH = 16, RUN = 20, TOWERS = 32;

    /** One column of the line: place, outward side, direction of walking (clockwise). */
    public record Cell(int x, int z, int nx, int nz, int ax, int az, boolean corner) {}
    /** A gate at a cell: with a gatehouse, or a plain arch where the ground is too steep for one. */
    public record Gate(int at, boolean house) {}

    public final List<Cell> cells;
    public final int[] box, ground, top;
    public final boolean[] open;                      // no wall here: a cliff, water, a house
    public final List<Gate> gates = new ArrayList<>();
    public final List<Integer> towers = new ArrayList<>();
    public int watch = -1;                            // the tower at the highest point

    private CurtainPlan(List<Cell> cells, int[] box) { this.cells = cells; this.box = box; ground = new int[cells.size()]; top = new int[cells.size()]; open = new boolean[cells.size()]; }

    // ---- the line ----

    /** The outline's corners, clockwise from the north-west: the rectangle round the houses less the empty corners. */
    static List<int[]> outline(List<int[]> houses, List<int[]> streets, int[] box) {
        int x0 = box[0], z0 = box[1], x1 = box[2], z1 = box[3];
        int[][] cut = new int[4][2];                 // NW, NE, SE, SW: {w, d}
        for (int round = 0; round < 4; round++) {
            int best = 0, bc = -1, bw = 0, bd = 0;
            for (int c = 0; c < 4; c++) {
                if (cut[c][0] > 0) continue;
                boolean west = c == 0 || c == 3, north = c < 2;
                int maxW = x1 - x0 - RUN - cut[north ? 1 - c : 5 - c][0], maxD = z1 - z0 - RUN - cut[3 - c][1];
                for (int w = NOTCH; w <= maxW; w += 2) for (int d = NOTCH; d <= maxD; d += 2) {
                    if (w * d <= best) continue;
                    int[] r = {west ? x0 : x1 - w, north ? z0 : z1 - d, west ? x0 + w : x1, north ? z0 + d : z1};
                    boolean free = true;
                    for (int[] h : houses) if (h[0] - MARGIN <= r[2] && r[0] <= h[2] + MARGIN && h[1] - MARGIN <= r[3] && r[1] <= h[3] + MARGIN && !(touches(h, r, west, north))) { free = false; break; }
                    if (free && cornersClearOfStreets(r, west, north, streets)) { best = w * d; bc = c; bw = w; bd = d; }
                }
            }
            if (bc < 0) break;
            cut[bc] = new int[] {bw, bd};
        }
        List<int[]> v = new ArrayList<>();
        int w, d;
        w = cut[0][0]; d = cut[0][1]; if (w > 0) { v.add(new int[] {x0, z0 + d}); v.add(new int[] {x0 + w, z0 + d}); v.add(new int[] {x0 + w, z0}); } else v.add(new int[] {x0, z0});
        w = cut[1][0]; d = cut[1][1]; if (w > 0) { v.add(new int[] {x1 - w, z0}); v.add(new int[] {x1 - w, z0 + d}); v.add(new int[] {x1, z0 + d}); } else v.add(new int[] {x1, z0});
        w = cut[2][0]; d = cut[2][1]; if (w > 0) { v.add(new int[] {x1, z1 - d}); v.add(new int[] {x1 - w, z1 - d}); v.add(new int[] {x1 - w, z1}); } else v.add(new int[] {x1, z1});
        w = cut[3][0]; d = cut[3][1]; if (w > 0) { v.add(new int[] {x0 + w, z1}); v.add(new int[] {x0 + w, z1 - d}); v.add(new int[] {x0, z1 - d}); } else v.add(new int[] {x0, z1});
        return v;
    }

    /** A road that leaves the town must meet a wall, not a corner tower: the cut's three corners stay {@link #ROOM} from every street's line, and its sides do not lie on one. */
    private static boolean cornersClearOfStreets(int[] r, boolean west, boolean north, List<int[]> streets) {
        int ix = west ? r[2] : r[0], iz = north ? r[3] : r[1], ox = west ? r[0] : r[2], oz = north ? r[1] : r[3];
        for (int[] s : streets) {
            boolean ax = s[2] - s[0] > s[3] - s[1];
            int line = ax ? (s[1] + s[3]) / 2 : (s[0] + s[2]) / 2;
            for (int[] v : new int[][] {{ix, iz}, {ox, iz}, {ix, oz}}) {
                int across = ax ? v[1] : v[0], along = ax ? v[0] : v[1];
                if (Math.abs(across - line) < ROOM && along >= (ax ? s[0] : s[1]) - REACH && along <= (ax ? s[2] : s[3]) + REACH) return false;
            }
            int side = ax ? iz : ix, lo = ax ? r[0] : r[1], hi = ax ? r[2] : r[3];
            if (Math.abs(side - line) < 6 && (ax ? s[0] : s[1]) <= hi && (ax ? s[2] : s[3]) >= lo) return false;
        }
        return true;
    }

    /** A house exactly a margin from the cut is fine. */
    private static boolean touches(int[] h, int[] r, boolean west, boolean north) {
        return (west ? h[0] - MARGIN >= r[2] : h[2] + MARGIN <= r[0]) || (north ? h[1] - MARGIN >= r[3] : h[3] + MARGIN <= r[1]);
    }

    static List<Cell> line(List<int[]> v) {
        List<Cell> out = new ArrayList<>();
        for (int i = 0; i < v.size(); i++) {
            int[] a = v.get(i), b = v.get((i + 1) % v.size());
            int dx = Integer.signum(b[0] - a[0]), dz = Integer.signum(b[1] - a[1]), n = Math.abs(b[0] - a[0]) + Math.abs(b[1] - a[1]);
            for (int k = 0; k < n; k++) out.add(new Cell(a[0] + dx * k, a[1] + dz * k, dz, -dx, dx, dz, k == 0));
        }
        return out;
    }

    // ---- the plan ----

    /** The wall's outer rectangle round these houses, or null when there is too little to wall in. Needs no terrain, so it is cheap to ask every tick. */
    static int[] bounds(List<int[]> core, List<int[]> streets) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int[] h : core) { b[0] = Math.min(b[0], h[0]); b[1] = Math.min(b[1], h[1]); b[2] = Math.max(b[2], h[2]); b[3] = Math.max(b[3], h[3]); }
        b = new int[] {b[0] - MARGIN, b[1] - MARGIN, b[2] + MARGIN, b[3] + MARGIN};
        if (b[2] - b[0] < 24 || b[3] - b[1] < 24) return null;
        for (int[] s : streets) {                              // a road out near a corner: the corner moves on
            boolean ax = s[2] - s[0] > s[3] - s[1];
            int line = ax ? (s[1] + s[3]) / 2 : (s[0] + s[2]) / 2, from = (ax ? s[0] : s[1]) - REACH, to = (ax ? s[2] : s[3]) + REACH, i = ax ? 0 : 1, j = 1 - i;
            if (line < b[j] || line > b[j + 2] || !(from <= b[i] && to >= b[i]) && !(from <= b[i + 2] && to >= b[i + 2])) continue;
            b[j] = Math.min(b[j], line - ROOM); b[j + 2] = Math.max(b[j + 2], line + ROOM);
        }
        return b;
    }

    /**
     * @param houses  boxes the wall goes round
     * @param streets street boxes {x0, z0, x1, z1}, longer than wide
     * @param surface y of the ground block of a column; {@code Integer.MIN_VALUE} where no wall can stand (water)
     */
    public static CurtainPlan of(List<int[]> houses, List<int[]> streets, IntBinaryOperator surface) {
        List<int[]> core = VillageWalls.core(houses, MARGIN, Integer.MAX_VALUE);
        int[] b = bounds(core, streets);
        if (b == null) return null;
        CurtainPlan p = new CurtainPlan(line(outline(core, streets, b)), b);
        int n = p.cells.size();
        for (int i = 0; i < n; i++) {
            Cell c = p.cells.get(i);
            int near = surface.applyAsInt(c.x + c.nx, c.z + c.nz), here = surface.applyAsInt(c.x, c.z), far = surface.applyAsInt(c.x + c.nx * 5, c.z + c.nz * 5);
            p.ground[i] = here;
            if (here == Integer.MIN_VALUE) { p.open[i] = true; continue; }
            if (near != Integer.MIN_VALUE && far != Integer.MIN_VALUE && Math.abs(near - far) >= 7) p.open[i] = true;    // a drop, or a rock face, does the wall's work
            for (int[] h : houses) if (c.x >= h[0] - 1 && c.x <= h[2] + 1 && c.z >= h[1] - 1 && c.z <= h[3] + 1) p.open[i] = true;
        }
        p.runs(false, 6);                                      // a gap shorter than 6 is walled over
        p.runs(true, 8);                                       // a stub of wall shorter than 8 guards nothing
        p.placeGates(houses, streets, surface);
        p.heights();
        p.placeTowers();
        return p;
    }

    /** Closes gaps ({@code wall} false) or drops stubs of wall ({@code wall} true) shorter than {@code min}; a gap over water or a house always stays. */
    private void runs(boolean wall, int min) {
        int n = cells.size(), start = -1;
        for (int i = 0; i < n; i++) if (open[i] != open[Math.floorMod(i - 1, n)]) { start = i; break; }
        if (start < 0) return;
        for (int k = 0; k < n; ) {
            int i = (start + k) % n, len = 1;
            while (k + len < n && open[(i + len) % n] == open[i]) len++;
            boolean blocked = false;
            for (int j = 0; j < len; j++) blocked |= ground[(i + j) % n] == Integer.MIN_VALUE;
            if (open[i] != wall && len < min && !blocked) for (int j = 0; j < len; j++) open[(i + j) % n] = wall;
            k += len;
        }
    }

    private void placeGates(List<int[]> houses, List<int[]> streets, IntBinaryOperator surface) {
        List<int[]> ways = new ArrayList<>();                      // {cell, blocks between the street's end and the wall}
        for (int[] s : streets) {
            boolean ax = s[2] - s[0] > s[3] - s[1];
            int line = ax ? (s[1] + s[3]) / 2 : (s[0] + s[2]) / 2, from = ax ? s[0] : s[1], to = ax ? s[2] : s[3];
            for (int i = 0; i < cells.size(); i++) {
                Cell c = cells.get(i);
                if (ax == (c.ax != 0)) continue;                 // the street runs along this side
                int across = ax ? c.z : c.x, along = ax ? c.x : c.z, end = Math.max(from, Math.min(to, along)), gap = Math.abs(along - end);
                if (across != line || gap > REACH) continue;
                int a = Math.min(along, end), b = Math.max(along, end);
                int[] way = ax ? new int[] {a, line - 1, b, line + 1} : new int[] {line - 1, a, line + 1, b};
                boolean free = true;
                for (int[] h : houses) free &= h[0] > way[2] || h[2] < way[0] || h[1] > way[3] || h[3] < way[1];
                if (free) ways.add(new int[] {i, gap});
            }
        }
        ways.sort(java.util.Comparator.comparingInt(w -> w[1]));   // the roads that cross the line first, then the streets that come nearest to it
        for (int[] w : ways) if (w[1] == 0 || !gateOnSide(cells.get(w[0]))) gate(w[0], surface);
        if (!gates.isEmpty()) return;
        int best = -1; double score = Double.MAX_VALUE;            // no street reaches the wall: one gate, low and level
        for (int i = 0; i < cells.size(); i++) if (fromCorner(i) >= 10 && !openNear(i, 8)) {
            double s = ground[i] + 5.0 * rise(i, surface);
            if (s < score) { score = s; best = i; }
        }
        if (best >= 0) gate(best, surface);
    }

    /** A side of the town with a gate needs no second one for a street that only ends near the wall. */
    private boolean gateOnSide(Cell c) { return gates.stream().map(g -> cells.get(g.at)).anyMatch(o -> o.nx == c.nx && o.nz == c.nz); }

    private void gate(int i, IntBinaryOperator surface) {
        if (openNear(i, 3) || fromCorner(i) < 5) return;
        for (Gate g : gates) if (apart(g.at, i) < 16) return;
        gates.add(new Gate(i, fromCorner(i) >= 12 && !openNear(i, 10) && standsHere(i, surface)));
    }

    /** Rise of the ground under a gatehouse standing here. */
    private int rise(int i, IntBinaryOperator surface) { int[] r = under(i, surface); return r == null ? 99 : r[1] - r[0]; }

    private boolean standsHere(int i, IntBinaryOperator surface) { int[] r = under(i, surface); return r != null && gateFits(ground[i], r[0], r[1]); }

    /** Lowest and highest ground under a gatehouse at this cell; null over water. */
    private int[] under(int i, IntBinaryOperator surface) {
        Cell c = cells.get(i);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int k = -9; k <= 9; k += 3) for (int d = -4; d <= 2; d += 3) {
            int y = surface.applyAsInt(c.x + c.ax * k + c.nx * d, c.z + c.az * k + c.nz * d);
            if (y == Integer.MIN_VALUE) return null;
            lo = Math.min(lo, y); hi = Math.max(hi, y);
        }
        return new int[] {lo, hi};
    }

    private boolean openNear(int i, int r) { for (int k = -r; k <= r; k++) if (open[Math.floorMod(i + k, cells.size())]) return true; return false; }
    int fromCorner(int i) { for (int k = 0; ; k++) if (cells.get(Math.floorMod(i + k, cells.size())).corner || cells.get(Math.floorMod(i - k, cells.size())).corner || k > cells.size()) return k; }
    int apart(int a, int b) { int d = Math.floorMod(a - b, cells.size()); return Math.min(d, cells.size() - d); }

    // ---- heights ----

    /** The gate floor is the street's own ground; the walk crosses a gatehouse 7 above it. */
    static final int GATE_WALK = 7;
    /** The ground under a gatehouse may lie this much above its road (it must stay under the wall walk) or below it (the towers stand on their own footings). */
    static final int GATE_UP = 7, GATE_DOWN = 12;
    static boolean gateFits(int road, int lowest, int highest) { return highest - road <= GATE_UP && road - lowest <= GATE_DOWN; }

    private void heights() {
        int n = cells.size();
        int[] fixed = new int[n];
        Arrays.fill(fixed, Integer.MIN_VALUE);
        for (Gate g : gates) for (int k = -(g.house ? 10 : 3); k <= (g.house ? 10 : 3); k++) fixed[Math.floorMod(g.at + k, n)] = ground[g.at] + (g.house ? GATE_WALK : HEIGHT);
        for (int i = 0; i < n; i++) {
            if (open[i]) continue;
            int sum = 0, m = 0;
            for (int k = -3; k <= 3; k++) { int j = Math.floorMod(i + k, n); if (!open[j]) { sum += ground[j]; m++; } }
            top[i] = fixed[i] != Integer.MIN_VALUE ? fixed[i] : Math.max(ground[i] + HEIGHT - 1, Math.min(ground[i] + MOST, Math.round((float) sum / m) + HEIGHT));
        }
        for (int pass = 0; pass < 64; pass++) {                // the walk climbs a block at a time where that keeps the wall a wall; on steeper ground the step stays a step
            boolean ch = false;
            for (int i = 0; i < n; i++) for (int s = -1; s <= 1; s += 2) {
                int j = Math.floorMod(i + s, n);
                if (open[i] || open[j] || fixed[i] != Integer.MIN_VALUE) continue;
                int want = Math.min(top[j] - 1, ground[i] + MOST);
                if (top[i] < want) { top[i] = want; ch = true; }
            }
            if (!ch) break;
        }
    }

    // ---- towers ----

    private void placeTowers() {
        int n = cells.size();
        for (int i = 0; i < n; i++) if (!open[i] && (cells.get(i).corner || open[Math.floorMod(i - 1, n)] || open[(i + 1) % n])) tower(i, 7);
        for (int i = 0; i < n; i++) if (!open[i] && fromCorner(i) >= 10) {
            boolean clear = true;
            for (int t : towers) clear &= apart(t, i) >= TOWERS / 2 + 4;
            if (clear) tower(i, 12);
        }
        for (int t : towers) if (watch < 0 || top[t] > top[watch]) watch = t;
        int lo = Integer.MAX_VALUE; for (int i = 0; i < n; i++) if (!open[i]) lo = Math.min(lo, ground[i]);
        if (watch >= 0 && ground[watch] - lo < 8) watch = -1;        // on level ground no tower stands out
    }

    private void tower(int i, int gap) {
        for (int t : towers) if (apart(t, i) < gap) return;
        for (Gate g : gates) if (apart(g.at, i) < (g.house ? 16 : 6)) return;
        towers.add(i);
    }
}
