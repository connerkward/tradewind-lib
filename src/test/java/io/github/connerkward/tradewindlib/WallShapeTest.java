package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** MM-619: the village wall follows water in right-angled steps. */
class WallShapeTest {
    private static final int U = 119, V = 95;
    private static int[] ring(List<int[]> gates) { return WallRing.closedRing(0, U, 0, V, gates); }

    /** One closed line, right normals, every house inside, towers only at corners. */
    private static WallLayout check(int[] cells, List<int[]> houses) {
        var lay = new WallLayout(cells, true);
        assertEquals(cells.length / 3, lay.n, "the path takes in every cell");
        var in = new java.util.HashSet<Long>();
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        var line = new java.util.HashSet<Long>();
        for (int i = 0; i < cells.length; i += 3) line.add(k(cells[i], cells[i + 1]));
        var outside = new java.util.HashSet<Long>();
        q.add(new int[]{-3, -3}); outside.add(k(-3, -3));
        while (!q.isEmpty()) { int[] c = q.poll(); for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { int a = c[0] + d[0], b = c[1] + d[1]; if (a < -3 || b < -3 || a > U + 3 || b > V + 3 || line.contains(k(a, b)) || !outside.add(k(a, b))) continue; q.add(new int[]{a, b}); } }
        for (int[] h : houses) for (int u = h[0]; u <= h[2]; u++) for (int v = h[1]; v <= h[3]; v++) { assertFalse(outside.contains(k(u, v)), "a house outside"); assertFalse(line.contains(k(u, v)), "a house in the wall"); }
        for (int i = 0; i < lay.n; i++) {
            int j = i;
            if (lay.deep[i] == 3) assertTrue(outside.contains(k(lay.u[i] + lay.du[i], lay.v[i] + lay.dv[i])) || lay.type[i] == WallRing.TOWER && line.contains(k(lay.u[i] + lay.du[i], lay.v[i] + lay.dv[i])) /* where a slant sets off, a tower may sit on the line */, () -> "outward is out: " + lay.u[j] + "," + lay.v[j] + around(lay, j));
            if (lay.type[i] != WallRing.TOWER && lay.deep[i] == 3 && !besideSlant(lay, i)) for (int d = 1; d < 3; d++) assertTrue(outside.contains(k(lay.u[i] + lay.du[i] * d, lay.v[i] + lay.dv[i] * d)) || lay.covered[i], "the wall's thickness lies outside the line");
        }
        int sum = 0;
        for (int[] s : lay.sides()) sum += s[4];
        for (int[] s : lay.slants()) sum += s[1];
        for (int t : lay.towers) if (lay.slant[(t + 1) % lay.n]) sum++;
        assertEquals(lay.n, sum, "the sides make up the ring");
        return lay;
    }
    private static long k(int u, int v) { return ((long) u << 32) ^ (v & 0xffffffffL); }

    @Test void dryGroundKeepsTheRectangle() {
        int[] c = ring(List.of());
        assertSame(c, WallShape.bend(c, U, V, List.of(new int[]{40, 40, 60, 60}), WallShape.STONE, (u, v) -> false));
        check(c, List.of(new int[]{40, 40, 60, 60}));
        assertEquals(4, new WallLayout(c, true).sides().size());
    }

    @Test void aLakeAtTheCornerIsWalkedRound() {
        List<int[]> houses = List.of(new int[]{50, 40, 70, 60});
        WallShape.Bad lake = (u, v) -> Math.hypot(u, v) < 30;
        for (var s : List.of(WallShape.STONE, WallShape.PALISADE)) {
            int[] c = WallShape.bend(ring(List.of(new int[]{1, 60, 7})), U, V, houses, s, lake);
            var lay = check(c, houses);
            int th = s == WallShape.STONE ? 3 : 1, gate = 0;
            for (int i = 0; i < lay.n; i++) { for (int d = 0; d < th; d++) assertFalse(lake.at(lay.u[i] + lay.du[i] * d, lay.v[i] + lay.dv[i] * d), "wall in the lake"); if (lay.type[i] == WallRing.GATE) gate++; }
            assertEquals(7, gate, "the gate is still there");
        }
    }

    @Test void anyGroundGivesOneClosedLine() {
        Random r = new Random(619);
        int bent = 0, stepped = 0;
        for (int n = 0; n < 1500; n++) {
            List<int[]> houses = new ArrayList<>(), ponds = new ArrayList<>();
            for (int i = 0; i < 3 + r.nextInt(12); i++) { int u = 3 + r.nextInt(U - 16), v = 3 + r.nextInt(V - 16); houses.add(new int[]{u, v, u + 4 + r.nextInt(7), v + 4 + r.nextInt(7)}); }
            for (int i = 0; i < 1 + r.nextInt(7); i++) ponds.add(new int[]{r.nextInt(U), r.nextInt(V), 3 + r.nextInt(30), 3 + r.nextInt(30)});
            int[] c = ring(List.of(new int[]{r.nextInt(4), 20 + r.nextInt(50), 7}));
            for (var s : List.of(WallShape.STONE, WallShape.PALISADE)) {
                int[] b = WallShape.bend(c, U, V, houses, s, (u, v) -> { for (int[] p : ponds) if (Math.pow((u - p[0]) / (double) p[2], 2) + Math.pow((v - p[1]) / (double) p[3], 2) < 1) return true; return false; });
                var lay = check(b, houses);
                if (b != c) bent++;
                if (lay.slants().isEmpty() && lay.towers.size() > 8) stepped++;
                lay.plan(2, (x, y) -> true);
                boolean[] wet = new boolean[lay.n]; for (int i = 0; i < 20; i++) wet[r.nextInt(lay.n)] = true;
                lay.shoreTowers(lay.leftOut(wet));
            }
        }
        assertTrue(bent > 1000, "most of these bend: " + bent);
        assertTrue(stepped < bent / 20, "few are left in steps: " + stepped + " of " + bent);
    }

    /** Within a few cells of a corner where a slant ends: there the two walls run into each other. */
    private static boolean besideSlant(WallLayout l, int i) {
        for (int t : l.towers) if ((l.slant[(t + 1) % l.n] || l.slant[Math.floorMod(t - 1, l.n)]) && Math.max(Math.abs(l.u[t] - l.u[i]), Math.abs(l.v[t] - l.v[i])) <= 8) return true;
        return false;
    }

    private static String around(WallLayout l, int i) { var b = new StringBuilder(" line"); for (int k = -4; k <= 4; k++) { int c = Math.floorMod(i + k, l.n); b.append(' ').append(l.u[c]).append(',').append(l.v[c]).append(l.type[c] == WallRing.TOWER ? "T" : ""); } 
        for (int v = l.v[i] - 8; v <= l.v[i] + 24; v++) { b.append('\n'); for (int u = l.u[i] - 12; u <= l.u[i] + 40; u++) { char ch = '.'; for (int c = 0; c < l.n; c++) if (l.u[c] == u && l.v[c] == v) ch = l.type[c] == WallRing.TOWER ? 'T' : l.type[c] == WallRing.GATE ? 'G' : '#'; b.append(ch); } } return b.toString(); }

    private static double turn(WallLayout l, int q) {
        int k = l.towers.size(), a = l.towers.get(Math.floorMod(q - 1, k)), t = l.towers.get(q), b = l.towers.get((q + 1) % k);
        double x = l.u[t] - l.u[a], y = l.v[t] - l.v[a], x2 = l.u[b] - l.u[t], y2 = l.v[b] - l.v[t];
        return Math.toDegrees(Math.atan2(x * y2 - y * x2, x * x2 + y * y2));
    }

    /** MM-662, Conner's picture: a slanting shore gave a wall that folded back and forth in steps. */
    @Test void aSlantingShoreGetsAStraightWall() {
        List<int[]> houses = List.of(new int[]{20, 20, 30, 30}, new int[]{15, 60, 28, 72}, new int[]{50, 18, 62, 26});
        for (double wave : new double[]{0, 5, 9}) for (var s : List.of(WallShape.STONE, WallShape.PALISADE)) {
            WallShape.Bad sea = (u, v) -> u + 0.8 * v + wave * Math.sin(v / 6.0) > 118;
            int[] c = WallShape.bend(ring(List.of(new int[]{2, 40, 7})), U, V, houses, s, sea);
            var lay = check(c, houses);
            assertTrue(lay.slants().size() >= 1, "it runs aslant");
            assertTrue(lay.towers.size() <= 8, "few corners: " + lay.towers.size());
            for (int q = 0; q < lay.towers.size(); q++) assertTrue(Math.abs(turn(lay, q)) <= 115, "it never doubles back: " + turn(lay, q));
            for (int i = 0; i < lay.n; i++) for (int d = 0; d < (s.thick() == 3 ? lay.deep[i] : 1); d++) assertFalse(sea.at(lay.u[i] + lay.du[i] * d, lay.v[i] + lay.dv[i] * d), "wall in the sea");
        }
    }

    /** The wall is solid across every slanting stretch, its walk two wide or more, and level along a row. */
    @Test void aSlantingStretchIsSolid() {
        for (int[] end : new int[][]{{40, 40}, {40, 13}, {13, 40}, {40, 1}, {29, 28}}) {
            int[] c = WallLine.cells(List.of(new int[]{0, 60}, new int[]{0, end[1]}, new int[]{end[0], 0}, new int[]{70, 0}, new int[]{70, 60}), new int[0]);
            var lay = check2(c);
            assertEquals(1, lay.slants().size());
            boolean flat = end[0] >= end[1];
            java.util.TreeMap<Integer, java.util.TreeSet<Integer>> rows = new java.util.TreeMap<>();
            for (int i = 0; i < lay.n; i++) if (lay.slant[i]) for (int d = 0; d < lay.deep[i]; d++)
                assertTrue(rows.computeIfAbsent(flat ? lay.u[i] : lay.v[i], k -> new java.util.TreeSet<>()).add(flat ? lay.v[i] + d * lay.dv[i] : lay.u[i] + d * lay.du[i]), "no block belongs to two cells");
            int before = -1;
            for (var r : rows.entrySet()) {
                assertEquals(r.getValue().size() - 1, r.getValue().last() - r.getValue().first(), "no hole in a row");
                assertTrue(r.getValue().size() == 3 || r.getValue().size() == 4 || r.getKey().equals(rows.firstKey()) || r.getKey().equals(rows.lastKey()), "three or four thick");
                assertTrue(before < 0 || r.getKey() == before + 1, "no row is missing"); before = r.getKey();
            }
            int[] want = new int[lay.n], low = new int[lay.n];
            for (int i = 0; i < lay.n; i++) want[i] = 70 + (lay.u[i] + lay.v[i]) / 9;
            lay.plan(2, (a, b) -> true);
            for (int[] f : lay.flights) for (int k = 0; k < f[2]; k++) assertFalse(lay.slant[f[0] + f[1] * k], "no stairs aslant");
            int[] h = lay.heights(want, low);
            for (int i = 0; i < lay.n; i++) { assertTrue(Math.abs(h[i] - h[(i + 1) % lay.n]) <= 1); if (lay.partner(i) >= 0) assertEquals(h[i], h[lay.partner(i)], "a row is level"); }
        }
    }

    private static WallLayout check2(int[] c) { assertNotNull(c); var l = new WallLayout(c, true); assertEquals(c.length / 3, l.n); return l; }

    /** Maps to look at: -DWALL_OUT or the environment names the folder. */
    @Test void maps() throws Exception {
        String dir = System.getenv("WALL_OUT");
        if (dir == null) return;
        for (int seed = 0; seed < 12; seed++) {
            Random r = new Random(seed * 31 + 5);
            List<int[]> houses = new ArrayList<>();
            double a = r.nextDouble() * 6.28, off = 22 + r.nextInt(22), w1 = 3 + r.nextInt(9), w2 = 5 + r.nextInt(9); boolean river = seed % 3 == 2;
            WallShape.Bad sea = (u, v) -> { double x = u - U / 2.0, y = v - V / 2.0, d = x * Math.cos(a) + y * Math.sin(a), e = -x * Math.sin(a) + y * Math.cos(a), k = d + w1 * Math.sin(e / w2) - off; return river ? k > 0 && k < 14 : k > 0; };
            for (int t = 0; t < 400 && houses.size() < 14; t++) {
                int u = 8 + r.nextInt(U - 26), v = 8 + r.nextInt(V - 26); int[] h = {u, v, u + 5 + r.nextInt(6), v + 5 + r.nextInt(6)}; boolean ok = true;
                for (int x = h[0] - 7; x <= h[2] + 7; x += 2) for (int y = h[1] - 7; y <= h[3] + 7; y += 2) ok &= !sea.at(x, y);
                for (int[] q : houses) ok &= h[0] > q[2] + 3 || h[2] < q[0] - 3 || h[1] > q[3] + 3 || h[3] < q[1] - 3;
                if (ok) houses.add(h);
            }
            int[] c = WallShape.bend(ring(List.of(new int[]{r.nextInt(4), 40 + r.nextInt(20), 7})), U, V, houses, WallShape.STONE, sea);
            var lay = new WallLayout(c, true);
            var im = new java.awt.image.BufferedImage((U + 9) * 4, (V + 9) * 4, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.util.function.BiConsumer<int[], Integer> dot = (p, col) -> { for (int x = 0; x < 4; x++) for (int y = 0; y < 4; y++) { int i = (p[0] + 4) * 4 + x, j = (p[1] + 4) * 4 + y; if (i >= 0 && j >= 0 && i < im.getWidth() && j < im.getHeight()) im.setRGB(i, j, col); } };
            for (int u = -4; u <= U + 4; u++) for (int v = -4; v <= V + 4; v++) dot.accept(new int[]{u, v}, sea.at(u, v) ? 0x4f8fd0 : 0x6fa050);
            for (int[] h : houses) for (int u = h[0]; u <= h[2]; u++) for (int v = h[1]; v <= h[3]; v++) dot.accept(new int[]{u, v}, 0xa0522d);
            for (int i = 0; i < lay.n; i++) for (int d = lay.deep[i] - 1; d >= 0; d--) dot.accept(new int[]{lay.u[i] + d * lay.du[i], lay.v[i] + d * lay.dv[i]}, lay.type[i] == WallRing.GATE ? 0xffe060 : d == 2 ? 0x404040 : 0xc0c0c0);
            for (int t : lay.towers) for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) dot.accept(new int[]{lay.u[t] + lay.du[t] + x, lay.v[t] + lay.dv[t] + y}, 0xd03030);
            javax.imageio.ImageIO.write(im, "png", new java.io.File(dir, "wall-" + seed + ".png"));
        }
    }
}
