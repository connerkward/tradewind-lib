// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * Plan of a town's curtain wall as hill towns built them (docs/research/2026-12-21-hillside-walls.md), pure part (tested in {@code CurtainPlanTest}):
 * <ul><li>the line hugs the houses: their rectangle with its empty corners cut away, long straight runs only;</li>
 * <li>the wall walk runs level from tower to tower and changes its height at a tower; only where the ground is too steep for that does it climb in stairs (MM-D881,
 * after Conwy);</li>
 * <li>a cliff needs no wall: the line stops there with a tower;</li>
 * <li>towers stand at the corners, where the wall stops, and about every 50 blocks, the strongest at the highest point;</li>
 * <li>gates only where a street leaves (each road that crosses the line; for streets that end short of it one a side), and a gatehouse only on level ground and not beside another;</li>
 * <li>a country road is there before the wall and goes on through it: no corner, tower or gatehouse stands on it, and where it crosses, at whatever slant, stands the
 * town's main gate, as wide as the road needs ({@link Curtain#openRoads} builds it); a street that leaves close by gets a plain arch.</li></ul>
 */
public final class CurtainPlan {
    /** Free blocks between the houses and the wall's outer line (the wall is 3 thick, inward). */
    static final int MARGIN = 6;
    /** Wall walk above the ground outside; most it may stand above it where the walk must climb to meet a gate or a step. */
    static final int HEIGHT = 6, MOST = 9;
    /** A street that ends this near the wall, with no house between, leads out of the town. */
    static final int REACH = 18;
    static final int ROOM = 14, NOTCH = 16, RUN = 20;
    /** A level stretch of wall: its walk stands at least LOW above the ground, and the ground under it rises LEVEL at most. */
    static final int LOW = 4, LEVEL = 9;
    /** Blocks between towers along a run, and the shortest stretch a further tower may leave. Corners nearer to each other than CORNERS share one tower. */
    static final int TOWERS = 52, SHORTEST = 38, CORNERS = 24;
    /** Half the width of a tower, and of the strongest one. */
    static final int TOWER = 3, STRONG = 4;
    /** Farthest a side moves out to keep its corners off a country road; longest stretch of a side a road may take: longer, and it runs along the wall, which then stops there; longest one a gate spans. */
    static final int YIELD = 48, ROAD_RUN = 22, WIDE = 14;
    /** Half a country road with its worn edge, measured square to it. */
    static final double ROAD_HALF = 3.2;

    /** One column of the line: place, outward side, direction of walking (clockwise). */
    public record Cell(int x, int z, int nx, int nz, int ax, int az, boolean corner) {}
    /** A gate at a cell: with a gatehouse, or a plain arch where the ground is too steep for one. */
    public record Gate(int at, boolean house) {}

    public final List<Cell> cells;
    public final int[] box, ground, top;
    public final boolean[] open;                      // no wall here: a cliff, water, a house
    public final List<Gate> gates = new ArrayList<>();
    public final List<Integer> towers = new ArrayList<>();
    /** Cells a country road goes through, with its worn edge. */
    public final boolean[] road;
    private List<int[]> ways = List.of();
    public int watch = -1;                            // the tower at the highest point

    private CurtainPlan(List<Cell> cells, int[] box) { this.cells = cells; this.box = box; ground = new int[cells.size()]; top = new int[cells.size()]; open = new boolean[cells.size()]; road = new boolean[cells.size()]; }

    // ---- a village piece carries it ----

    int[] save() {
        List<Integer> v = new ArrayList<>();
        for (int b : box) v.add(b);
        List<Cell> corners = cells.stream().filter(Cell::corner).toList();
        v.add(corners.size()); for (Cell c : corners) { v.add(c.x); v.add(c.z); }
        for (int i = 0; i < cells.size(); i++) { v.add(ground[i]); v.add(top[i]); v.add((open[i] ? 1 : 0) + (road[i] ? 2 : 0)); }
        v.add(gates.size()); for (Gate g : gates) { v.add(g.at); v.add(g.house ? 1 : 0); }
        v.add(towers.size()); v.addAll(towers);
        v.add(watch);
        return v.stream().mapToInt(Integer::intValue).toArray();
    }

    static CurtainPlan load(int[] v) {
        int k = 4;
        List<int[]> corners = new ArrayList<>();
        for (int n = v[k++]; n > 0; n--) { corners.add(new int[] {v[k], v[k + 1]}); k += 2; }
        CurtainPlan p = new CurtainPlan(line(corners), new int[] {v[0], v[1], v[2], v[3]});
        for (int i = 0; i < p.cells.size(); i++) { p.ground[i] = v[k++]; p.top[i] = v[k++]; p.open[i] = (v[k] & 1) != 0; p.road[i] = (v[k++] & 2) != 0; }
        for (int n = v[k++]; n > 0; n--) { p.gates.add(new Gate(v[k], v[k + 1] == 1)); k += 2; }
        for (int n = v[k++]; n > 0; n--) p.towers.add(v[k++]);
        p.watch = v[k];
        return p;
    }

    /**
     * A straight wall between two that stand ({@link WallJoin}): no gate, no tower. The last cell is open: this line is no ring. {@code low}, {@code high}: the ground under each
     * of the others; {@code first}, {@code last}: the walks it leads on from and to, reached a step a block where the ground allows.
     */
    static CurtainPlan link(List<Cell> cells, int[] low, int[] high, int first, int last) {
        int n = low.length;
        CurtainPlan p = new CurtainPlan(cells, new int[] {cells.get(0).x, cells.get(0).z, cells.get(n - 1).x, cells.get(n - 1).z});
        p.open[n] = true;
        System.arraycopy(low, 0, p.ground, 0, n);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) { lo = Math.min(lo, low[i]); hi = Math.max(hi, high[i]); }
        for (int i = 0; i < n; i++) {
            int up = high[i], down = low[i];
            for (int d = -3; d <= 3; d++) if (i + d >= 0 && i + d < n) up = Math.max(up, high[i + d]);
            int top = hi - lo <= LEVEL ? Math.max(hi + LOW, lo + HEIGHT) : up + HEIGHT - 1;
            top = Math.max(up + LOW - 1, Math.min(top, Math.min(first + i + 1, last + n - i)));
            p.top[i] = Math.max(top, Math.min(down + LEVEL + LOW, Math.max(first - i - 1, last - n + i)));
        }
        return p;
    }

    /** The share of the line that is wall. */
    double walled() { int n = 0; for (boolean o : open) if (!o) n++; return n / (double) open.length; }

    /** Its straight stretches: {first cell, length}. */
    List<int[]> sides() {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) if (cells.get(i).corner) { int len = 1; while (i + len < cells.size() && !cells.get(i + len).corner) len++; out.add(new int[] {i, len}); }
        return out;
    }

    // ---- the line ----

    /** The outline's corners, clockwise from the north-west: the rectangle round the houses less the empty corners. */
    static List<int[]> outline(List<int[]> houses, List<int[]> streets, List<int[]> roads, int[] box) {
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
                    if (free && cornersClearOfStreets(r, west, north, streets) && clearOfRoads(r, west, north, roads)) { best = w * d; bc = c; bw = w; bd = d; }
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

    /** The same for country roads ({x, z} points): the cut's corners keep away from them, and no side of it runs along one. */
    private static boolean clearOfRoads(int[] r, boolean west, boolean north, List<int[]> roads) {
        int ix = west ? r[2] : r[0], iz = north ? r[3] : r[1], ox = west ? r[0] : r[2], oz = north ? r[1] : r[3], alongX = 0, alongZ = 0;
        for (int[] p : roads) {
            if (near(p, ix, iz) || near(p, ox, iz) || near(p, ix, oz)) return false;
            if (Math.abs(p[1] - iz) < 6 && p[0] >= r[0] && p[0] <= r[2]) alongX++;
            if (Math.abs(p[0] - ix) < 6 && p[1] >= r[1] && p[1] <= r[3]) alongZ++;
        }
        return alongX <= ROAD_RUN && alongZ <= ROAD_RUN;
    }

    private static boolean near(int[] p, int x, int z) { return Math.abs(p[0] - x) < ROOM && Math.abs(p[1] - z) < ROOM; }

    /** Moves the sides out, as little as it takes, until no country road passes a corner; as they were when that takes more than {@link #YIELD} blocks. */
    private static int[] yieldToRoads(int[] b, List<int[]> all) {
        List<int[]> roads = all.stream().filter(p -> p[0] > b[0] - YIELD - ROOM && p[0] < b[2] + YIELD + ROOM && p[1] > b[1] - YIELD - ROOM && p[1] < b[3] + YIELD + ROOM).toList();
        int n = YIELD / 4 + 1;
        boolean[][][] ok = new boolean[4][n][n];                // corner NW, NE, SE, SW; how far its x side and its z side have moved
        boolean all4 = true;
        for (int c = 0; c < 4; c++) {
            boolean west = c == 0 || c == 3, north = c < 2;
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
                int x = west ? b[0] - 4 * i : b[2] + 4 * i, z = north ? b[1] - 4 * j : b[3] + 4 * j;
                ok[c][i][j] = roads.stream().noneMatch(p -> near(p, x, z));
                if (i == 0 && j == 0 && !ok[c][0][0]) all4 = false;
                if (c == 3 && i == 0 && j == 0 && all4) return b;
            }
        }
        long best = Long.MAX_VALUE;
        int[] out = b;
        for (int w = 0; w < n; w++) for (int nn = 0; nn < n; nn++) if (ok[0][w][nn]) for (int e = 0; e < n; e++) if (ok[1][e][nn]) for (int so = 0; so < n; so++) if (ok[2][e][so] && ok[3][w][so]) {
            long area = (long) (b[2] - b[0] + 4 * (w + e)) * (b[3] - b[1] + 4 * (nn + so));
            if (area < best) { best = area; out = new int[] {b[0] - 4 * w, b[1] - 4 * nn, b[2] + 4 * e, b[3] + 4 * so}; }
        }
        return out;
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
    static int[] bounds(List<int[]> core, List<int[]> streets) { return bounds(core, streets, List.of()); }

    static int[] bounds(List<int[]> core, List<int[]> streets, List<int[]> roads) {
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
        return roads.isEmpty() ? b : yieldToRoads(b, roads);
    }

    public static CurtainPlan of(List<int[]> houses, List<int[]> streets, IntBinaryOperator surface) { return of(houses, streets, List.of(), surface); }

    /**
     * @param houses  boxes the wall goes round
     * @param streets street boxes {x0, z0, x1, z1}, longer than wide
     * @param roads   the middle lines of country roads, a point {x, z} for every block
     * @param surface y of the ground block of a column; {@code Integer.MIN_VALUE} where no wall can stand (water)
     */
    public static CurtainPlan of(List<int[]> houses, List<int[]> streets, List<int[]> roads, IntBinaryOperator surface) {
        List<int[]> core = VillageWalls.core(houses, MARGIN, Integer.MAX_VALUE);
        int[] b = bounds(core, streets, roads);
        if (b == null) return null;
        CurtainPlan p = new CurtainPlan(line(outline(core, streets, roads, b)), b);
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
        p.placeRoads(roads, surface);
        p.placeGates(houses, streets, surface);
        p.stretches(surface);
        p.placeTowers();
        p.climb();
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

    /** Does a country road go through the wall, or a tower on it, here? */
    static boolean onRoad(int x, int z, List<int[]> roads) {
        for (int[] p : roads) if (Math.abs(p[0] - x) <= ROAD_HALF && Math.abs(p[1] - z) <= ROAD_HALF && Math.hypot(p[0] - x, p[1] - z) <= ROAD_HALF) return true;
        return false;
    }

    private void placeRoads(List<int[]> all, IntBinaryOperator surface) {
        List<int[]> roads = all.stream().filter(p -> p[0] >= box[0] - 6 && p[0] <= box[2] + 6 && p[1] >= box[1] - 6 && p[1] <= box[3] + 6).toList();
        if (roads.isEmpty()) return;
        ways = roads;
        int n = cells.size();
        for (int i = 0; i < n; i++) if (!open[i]) {
            Cell c = cells.get(i);
            for (int d = -3; d <= 1 && !road[i]; d++) road[i] = onRoad(c.x + c.nx * d, c.z + c.nz * d, roads);
        }
        for (int[] r : roadRuns()) {
            int[] g = roadGround(r, surface);
            if (r[1] > ROAD_RUN || g == null || g[1] - g[0] > 4) for (int k = 0; k < r[1]; k++) { open[(r[0] + k) % n] = true; road[(r[0] + k) % n] = false; } // it runs along the wall, or climbs through it: no arch spans that
        }
    }

    /** The stretches of the line roads take: {first cell, length}. */
    List<int[]> roadRuns() {
        List<int[]> out = new ArrayList<>();
        int n = cells.size();
        for (int i = 0; i < n; i++) if (road[i] && !road[Math.floorMod(i - 1, n)]) { int len = 1; while (len < n && road[(i + len) % n]) len++; out.add(new int[] {i, len}); }
        return out;
    }

    private int[] roadGround(int[] run, IntBinaryOperator surface) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int k = 0; k < run[1]; k++) for (int d = 0; d < 3; d++) {
            Cell c = cells.get((run[0] + k) % cells.size());
            int y = surface.applyAsInt(c.x - c.nx * d, c.z - c.nz * d);
            if (y == Integer.MIN_VALUE) return null;
            lo = Math.min(lo, y); hi = Math.max(hi, y);
        }
        return new int[] {lo, hi};
    }

    private boolean roadNear(int i, int r) { for (int k = -r; k <= r; k++) if (road[Math.floorMod(i + k, cells.size())]) return true; return false; }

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
        if (!gates.isEmpty() || !roadRuns().isEmpty()) return;
        int best = -1; double score = Double.MAX_VALUE;            // no street reaches the wall: one gate, low and level
        for (int i = 0; i < cells.size(); i++) if (fromCorner(i) >= 10 && !openNear(i, 8)) {
            double s = ground[i] + 5.0 * rise(i, surface);
            if (s < score) { score = s; best = i; }
        }
        if (best >= 0) gate(best, surface);
    }

    /** The boxes of a village's own street pieces as street lines for {@link #of}. Most are squares of 16 that do not say which way the street in them runs: such a one counts for both, unless it carries the lines of its path ({@link StreetWays}). */
    static List<int[]> lines(List<int[]> pieces) {
        List<int[]> out = new ArrayList<>();
        for (int[] s : pieces) {
            if (s.length > 4) { out.addAll(StreetWays.lines(List.of(s))); continue; }
            int w = s[2] - s[0] + 1, d = s[3] - s[1] + 1, x = (s[0] + s[2]) / 2, z = (s[1] + s[3]) / 2;
            if (w > d || w >= 10) out.add(new int[] {s[0], z - 1, s[2], z + 1});
            if (d >= w || d >= 10) out.add(new int[] {x - 1, s[1], x + 1, s[3]});
        }
        return out;
    }

    /** A side of the town with a gate needs no second one for a street that only ends near the wall. */
    private boolean gateOnSide(Cell c) { return gates.stream().map(g -> cells.get(g.at)).anyMatch(o -> o.nx == c.nx && o.nz == c.nz); }

    private void gate(int i, IntBinaryOperator surface) {
        if (openNear(i, 3) || roadNear(i, 9) || fromCorner(i) < 5) return;
        for (Gate g : gates) if (apart(g.at, i) < 16) return;
        gates.add(new Gate(i, gates.stream().noneMatch(g -> g.house && apart(g.at, i) < 40) && fromCorner(i) >= 12 && !openNear(i, 10) && !roadNear(i, 28) && standsHere(i, surface)));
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

    private boolean[] fixed;                             // the walk's height is given here: a gate, a road
    private final List<Integer> joints = new ArrayList<>(); // where one stretch of wall ends and the next begins

    /** The height of the walk: what gates and roads need, and level stretches between them. */
    private void stretches(IntBinaryOperator surface) {
        int n = cells.size();
        fixed = new boolean[n];
        for (Gate g : gates) for (int k = -(g.house ? 11 : 3); k <= (g.house ? 11 : 3); k++) { int j = Math.floorMod(g.at + k, n); fixed[j] = true; top[j] = ground[g.at] + (g.house ? GATE_WALK : HEIGHT); }
        for (int[] r : roadRuns()) for (int k = -7, y = roadGround(r, surface)[1] + GATE_WALK; k < r[1] + 7; k++) // as far as its gate's own towers reach
            { int j = Math.floorMod(r[0] + k, n); if (road[j] || !fixed[j]) { fixed[j] = true; top[j] = y; } }
        int[] under = new int[n];                              // the highest ground under the wall's three blocks
        for (int i = 0; i < n; i++) { Cell c = cells.get(i); under[i] = ground[i]; for (int d = 1; d < 3; d++) under[i] = Math.max(under[i], surface.applyAsInt(c.x - c.nx * d, c.z - c.nz * d)); }
        int[] crown = even(under), base = even(ground);
        boolean[] corner = corners();
        for (int i = 0; i < n; i++) {
            if (!free(i) || free(Math.floorMod(i - 1, n)) && !corner[i]) continue;
            int len = 1;
            while (len < n && free((i + len) % n) && !corner[(i + len) % n]) len++;
            int parts = 1;
            while ((worst(crown, i, len, parts) > LEVEL + 3 || len / parts > TOWERS) && len / (parts + 1) >= SHORTEST) parts++;
            for (int q = 0; q < parts; q++) {
                int from = len * q / parts, to = len * (q + 1) / parts;
                joints.add((i + from) % n);
                stretch(base, crown, i + from, to - from);
            }
        }
        for (int i = 0; i < n; i++) if (fixed[i] && !open[i]) for (int s = -1; s <= 1; s += 2) // stairs down to a gate that lies lower than the stretch beside it
            for (int k = 1; k < 24; k++) { int j = Math.floorMod(i + s * k, n); if (!free(j)) break; top[j] = Math.min(top[j], Math.max(top[i] + k, crown[j] + LOW - 2)); }
    }

    /** Each height as most of its neighbours have it: a post, a haystack or a hole on the line does not lift or lower fifty blocks of wall. */
    private int[] even(int[] y) {
        int n = y.length;
        int[] out = new int[n], w = new int[9];
        for (int i = 0; i < n; i++) {
            int m = 0;
            for (int k = -4; k <= 4; k++) { int v = y[Math.floorMod(i + k, n)]; if (v != Integer.MIN_VALUE) w[m++] = v; }
            java.util.Arrays.sort(w, 0, m);
            out[i] = m == 0 ? y[i] : w[m / 2];
        }
        return out;
    }

    private boolean free(int i) { return !open[i] && !fixed[i]; }

    /** Corners that get a tower of their own: those that stick out first, then the inner ones with room to spare. */
    private boolean[] corners() {
        int n = cells.size();
        boolean[] out = new boolean[n];
        for (int inner = 0; inner < 2; inner++) for (int i = 0; i < n; i++) {
            Cell c = cells.get(i), q = cells.get(Math.floorMod(i - 1, n));
            if (!c.corner || (c.nx == q.ax && c.nz == q.az) != (inner == 0)) continue;
            boolean room = true;
            for (int k = 1; k < CORNERS && room; k++) room = !out[(i + k) % n] && !out[Math.floorMod(i - k, n)];
            out[i] = room;
        }
        return out;
    }

    private int rise(int[] y, int from, int len) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int k = 0; k < len; k++) { int v = y[(from + k) % y.length]; lo = Math.min(lo, v); hi = Math.max(hi, v); }
        return hi - lo;
    }

    /** The most the ground rises under one of so many equal parts of a run. */
    private int worst(int[] y, int from, int len, int parts) {
        int w = 0;
        for (int q = 0; q < parts; q++) w = Math.max(w, rise(y, from + len * q / parts, len * (q + 1) / parts - len * q / parts));
        return w;
    }

    private void stretch(int[] base, int[] crown, int from, int len) {
        int n = cells.size(), lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int k = 0; k < len; k++) { int i = (from + k) % n; lo = Math.min(lo, base[i]); hi = Math.max(hi, crown[i]); }
        for (int k = 0; k < len; k++) {
            int i = (from + k) % n, sum = 0, m = 0;
            if (hi - lo <= LEVEL) { top[i] = Math.max(hi + LOW, lo + HEIGHT); continue; }
            for (int d = -3; d <= 3; d++) if (k + d >= 0 && k + d < len) { sum += crown[(from + k + d) % n]; m++; }
            top[i] = Math.max(crown[i] + HEIGHT - 1, Math.min(crown[i] + MOST, Math.round((float) sum / m) + HEIGHT));
        }
    }

    /** Where no tower takes up a change of height the walk climbs a block at a time, as long as the wall stays a wall; on steeper ground the step stays a step. */
    private void climb() {
        int n = cells.size();
        boolean[] tower = new boolean[n];
        for (int t : towers) tower[t] = true;
        for (int pass = 0; pass < 64; pass++) {
            boolean ch = false;
            for (int i = 0; i < n; i++) for (int s = -1; s <= 1; s += 2) {
                int j = Math.floorMod(i + s, n);
                if (!free(i) || open[j] || tower[i] || tower[j]) continue;
                int want = Math.min(top[j] - 1, ground[i] + LEVEL + LOW);
                if (top[i] < want) { top[i] = want; ch = true; }
            }
            if (!ch) break;
        }
    }

    // ---- towers ----

    private void placeTowers() {
        int n = cells.size();
        for (int[] r : roadRuns()) if (r[1] > WIDE) for (int s = -1; s <= 1; s += 2) for (int k = 9; k <= 14; k++) { // a road's gate brings its own towers; an opening too wide for one gets a tower on each side
            int i = Math.floorMod(s < 0 ? r[0] - k : r[0] + r[1] - 1 + k, n);
            if (openNear(i, TOWER) || fromCorner(i) < 8 || onWay(i)) continue;
            if (towers.stream().allMatch(t -> apart(t, i) >= 9)) towers.add(i);
            break;
        }
        for (int i = 0; i < n; i++) if (!open[i] && (open[Math.floorMod(i - 1, n)] || open[(i + 1) % n])) tower(i, 12);
        boolean[] corner = corners();
        for (int i = 0; i < n; i++) if (corner[i] && !open[i]) tower(i, 9);
        for (int i : joints) if (!corner[i]) tower(i, 20);
        for (int t : towers) if (watch < 0 || top[t] > top[watch]) watch = t;
        int lo = Integer.MAX_VALUE; for (int i = 0; i < n; i++) if (!open[i]) lo = Math.min(lo, ground[i]);
        if (watch >= 0 && ground[watch] - lo < 8) watch = -1;        // on level ground no tower stands out
    }

    /** The middle of a tower: in the middle of the wall, at a corner of both walls. */
    int[] middle(int t) {
        Cell c = cells.get(t), q = c.corner ? cells.get(Math.floorMod(t - 1, cells.size())) : null;
        return new int[] {c.x - c.nx - (q == null ? 0 : q.nx), c.z - c.nz - (q == null ? 0 : q.nz)};
    }

    /** The wall walk just outside a tower on the side towards (dx, dz): its height, or MIN_VALUE where no wall goes on. */
    int walk(int t, int dx, int dz, int radius) {
        int[] m = middle(t);
        for (int k = -radius - 3; k <= radius + 3; k++) {
            int i = Math.floorMod(t + k, cells.size());
            Cell c = cells.get(i);
            if (c.x - c.nx == m[0] + dx * (radius + 1) && c.z - c.nz == m[1] + dz * (radius + 1)) return open[i] ? Integer.MIN_VALUE : top[i];
        }
        return Integer.MIN_VALUE;
    }

    /** Would a tower here stand on a country road? */
    private boolean onWay(int i) {
        Cell c = cells.get(i);
        for (int a = -STRONG; a <= STRONG; a++) for (int b = -STRONG - 1; b < STRONG; b++) if (onRoad(c.x + c.ax * a + c.nx * b, c.z + c.az * a + c.nz * b, ways)) return true;
        return false;
    }

    private void tower(int i, int gap) {
        if (onWay(i) || roadNear(i, 11)) return;
        for (int t : towers) if (apart(t, i) < gap) return;
        for (Gate g : gates) if (apart(g.at, i) < (g.house ? 16 : 8)) return;
        towers.add(i);
    }
}
