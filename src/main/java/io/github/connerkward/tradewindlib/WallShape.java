// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bends a village's rectangular wall ring along water and cliffs (MM-619, Conner: walls must not stand on water, they should follow it "a little bit",
 * rectilinearly, "the palisade even more so"). The rectangle is divided into tiles; from its edge inwards, tiles with bad ground are taken out as long as no
 * house, gate or too great a depth is in the way. What is left is the village's outline, all right angles; {@link WallLine} then draws the wall along it in as few straight
 * stretches as it can, at any slant (MM-662, Conner: "diagonal walls instead of this snaking"). Masonry takes large tiles, posts small ones. Where no line on land is possible the ring stays in the water and {@link TownWallPiece} leaves the wall out there. Pure geometry, unit-tested.
 */
public final class WallShape {
    private WallShape() {}

    /** Tile size, how far in from the rectangle the line may go, how far the line keeps from bad ground, and from a gate's middle along the wall. */
    public record Style(int tile, int depth, int clear, int gate, int thick) {}
    public static final Style STONE = new Style(12, 36, 4, 16, 3), PALISADE = new Style(4, 44, 1, 8, 1);
    /** Free blocks between a house and the line. */
    static final int HOUSE = VillageWalls.MARGIN + 1;

    /** Ground no wall should stand on, at ring coordinates. */
    public interface Bad { boolean at(int u, int v); }

    /**
     * @param cells  a {@link WallRing#closedRing} from 0, 0 to uR, vB
     * @param houses boxes {minU, minV, maxU, maxV} the wall must go round
     * @return the bent ring as the same triples, or {@code cells} itself when nothing is in its way
     */
    public static int[] bend(int[] cells, int uR, int vB, List<int[]> houses, Style s, Bad bad) {
        int g = s.tile(), nu = (uR + 1) / g, nv = (vB + 1) / g;
        if (nu < 3 || nv < 3) return cells;
        int[] bu = edges(nu, g, uR), bv = edges(nv, g, vB);
        boolean[][] keep = new boolean[nu][nv], out = new boolean[nu][nv];
        for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) {
            int u0 = bu[a], u1 = bu[a + 1] - 1, v0 = bv[b], v1 = bv[b + 1] - 1;
            keep[a][b] = Math.min(Math.min(u1 + 1, uR + 1 - u0), Math.min(v1 + 1, vB + 1 - v0)) > s.depth();
            for (int[] h : houses) if (h[0] - HOUSE <= u1 && h[2] + HOUSE >= u0 && h[1] - HOUSE <= v1 && h[3] + HOUSE >= v0) { keep[a][b] = true; break; }
        }
        List<int[]> gates = WallRing.gateRuns(cells, uR, vB), dry = new ArrayList<>(gates);
        dry.removeIf(r -> bad.at(r[0], r[1]) && bad.at(r[0] - 6 * r[2], r[1] - 6 * r[3]));            // a gate on to the water leads nowhere, unless the village has no other
        for (int[] r : dry.isEmpty() ? gates : dry) for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) {      // the wall stays put at a gate
            int k = s.gate();
            if (bu[a] <= r[0] + k && bu[a + 1] > r[0] - k && bv[b] <= r[1] + k && bv[b + 1] > r[1] - k) keep[a][b] = true;
        }
        Map<Long, Boolean> seen = new HashMap<>();
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        boolean[][] asked = new boolean[nu][nv];
        for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if (a == 0 || b == 0 || a == nu - 1 || b == nv - 1) { q.add(new int[]{a, b}); asked[a][b] = true; }
        boolean any = false;
        while (!q.isEmpty()) {                                   // from the edge inwards, so the ground is only asked for where the line may run
            int[] c = q.poll();
            if (keep[c[0]][c[1]] || !bad(bu[c[0]] - s.clear(), bv[c[1]] - s.clear(), bu[c[0] + 1] - 1 + s.clear(), bv[c[1] + 1] - 1 + s.clear(), bad, seen)) continue;
            out[c[0]][c[1]] = any = true;
            for (int[] d : NB) { int a = c[0] + d[0], b = c[1] + d[1]; if (a >= 0 && b >= 0 && a < nu && b < nv && !asked[a][b]) { asked[a][b] = true; q.add(new int[]{a, b}); } }
        }
        if (!any) return cells;
        for (int round = 0; round < 40; round++) if (!tidy(out, keep, nu, nv)) break;
        int[] bent = trace(cells, out, bu, bv, nu, nv, uR, vB);
        if (bent == null) return cells;
        int[] straight = WallLine.straighten(bent, uR, vB, houses, s, (u, v) -> seen.computeIfAbsent(key(Math.floorDiv(u, 4) * 4, Math.floorDiv(v, 4) * 4), k -> bad.at(Math.floorDiv(u, 4) * 4, Math.floorDiv(v, 4) * 4)));
        return straight == null ? bent : straight;
    }

    private static final int[][] NB = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Tile borders; the last tile takes the remainder. */
    private static int[] edges(int n, int g, int last) {
        int[] e = new int[n + 1];
        for (int i = 0; i < n; i++) e[i] = i * g;
        e[n] = last + 1;
        return e;
    }

    private static boolean bad(int u0, int v0, int u1, int v1, Bad bad, Map<Long, Boolean> seen) {
        for (int u = Math.floorDiv(u0, 4) * 4; u <= u1; u += 4) for (int v = Math.floorDiv(v0, 4) * 4; v <= v1; v += 4) {
            if (u < u0 || v < v0) continue;
            final int a = u, b = v;
            if (seen.computeIfAbsent(((long) a << 32) ^ (b & 0xffffffffL), k -> bad.at(a, b))) return true;
        }
        return false;
    }

    private static boolean out(boolean[][] o, int a, int b) { return a < 0 || b < 0 || a >= o.length || b >= o[0].length || o[a][b]; }

    /** Is (a, b) part of a 2 x 2 block of tiles that are all out (or all in)? */
    private static boolean block(boolean[][] o, int a, int b, boolean is) {
        for (int i = a - 1; i <= a; i++) for (int j = b - 1; j <= b; j++)
            if (out(o, i, j) == is && out(o, i + 1, j) == is && out(o, i, j + 1) == is && out(o, i + 1, j + 1) == is) return true;
        return false;
    }

    /** One pass of smoothing: slots and fingers one tile wide go, tiles meet by their sides only, and both the village and the ground outside stay in one piece. */
    private static boolean tidy(boolean[][] o, boolean[][] keep, int nu, int nv) {
        boolean ch = false;
        for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if (!o[a][b] && !keep[a][b] && !block(o, a, b, false)) { o[a][b] = true; ch = true; }
        for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if (o[a][b] && !block(o, a, b, true)) { o[a][b] = false; ch = true; }
        for (int a = -1; a < nu; a++) for (int b = -1; b < nv; b++) {
            boolean p = out(o, a, b), q = out(o, a + 1, b), r = out(o, a, b + 1), t = out(o, a + 1, b + 1);
            if (p != t || q != r || p == q) continue;            // corner to corner: give one back
            int[][] c = p ? new int[][]{{a, b}, {a + 1, b + 1}} : new int[][]{{a + 1, b}, {a, b + 1}};
            for (int[] k : c) if (k[0] >= 0 && k[1] >= 0 && k[0] < nu && k[1] < nv) { o[k[0]][k[1]] = false; ch = true; break; }
        }
        // ground outside that is cut off from the edge belongs to the village again
        boolean[][] edge = flood(o, true, null);
        for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if (o[a][b] && !edge[a][b]) { o[a][b] = false; ch = true; }
        // pieces of the village beyond the water: without a house they are given up
        int best = 0; boolean[][] main = null;
        boolean[][] done = new boolean[nu][nv];
        for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if (!o[a][b] && !done[a][b]) {
            boolean[][] f = flood(o, false, new int[]{a, b});
            int n = 0;
            for (int i = 0; i < nu; i++) for (int j = 0; j < nv; j++) if (f[i][j]) { done[i][j] = true; n++; }
            if (n > best) { best = n; main = f; }
        }
        if (main != null) for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if (!o[a][b] && !main[a][b] && !keep[a][b]) { o[a][b] = true; ch = true; }
        return ch;
    }

    private static boolean[][] flood(boolean[][] o, boolean is, int[] from) {
        int nu = o.length, nv = o[0].length;
        boolean[][] f = new boolean[nu][nv];
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        if (from != null) { q.add(from); f[from[0]][from[1]] = true; }
        else for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if ((a == 0 || b == 0 || a == nu - 1 || b == nv - 1) && o[a][b] == is) { q.add(new int[]{a, b}); f[a][b] = true; }
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : NB) { int a = c[0] + d[0], b = c[1] + d[1]; if (a >= 0 && b >= 0 && a < nu && b < nv && !f[a][b] && o[a][b] == is) { f[a][b] = true; q.add(new int[]{a, b}); } }
        }
        return f;
    }

    /** The ring along the inner side of the outline, towers at its corners, gates where they were. Null when it is not one closed line. */
    private static int[] trace(int[] cells, boolean[][] o, int[] bu, int[] bv, int nu, int nv, int uR, int vB) {
        boolean[][] in = new boolean[uR + 3][vB + 3];             // shifted by one, so the outside is there all round
        for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) if (!o[a][b]) for (int u = bu[a]; u < bu[a + 1]; u++) for (int v = bv[b]; v < bv[b + 1]; v++) in[u + 1][v + 1] = true;
        Map<Long, Integer> old = new HashMap<>();
        for (int i = 0; i + 2 < cells.length; i += 3) old.put(key(cells[i], cells[i + 1]), cells[i + 2]);
        java.util.LinkedHashSet<Long> ring = new java.util.LinkedHashSet<>();
        for (int u = 0; u <= uR; u++) for (int v = 0; v <= vB; v++) if (in[u + 1][v + 1]) {
            boolean edge = false;
            for (int a = 0; a <= 2 && !edge; a++) for (int b = 0; b <= 2 && !edge; b++) edge = !in[u + a][v + b];
            if (edge) ring.add(key(u, v));
        }
        if (ring.isEmpty()) return null;
        List<Integer> res = new ArrayList<>();
        for (long k : ring) {
            int u = (int) (k >> 32), v = (int) k, n = 0;
            boolean w = ring.contains(key(u - 1, v)), e = ring.contains(key(u + 1, v)), f = ring.contains(key(u, v - 1)), b = ring.contains(key(u, v + 1));
            for (boolean x : new boolean[]{w, e, f, b}) if (x) n++;
            if (n != 2) return null;
            boolean corner = !(w && e || f && b);
            WallRing.add(res, u, v, corner ? WallRing.TOWER : old.getOrDefault(key(u, v), WallRing.WALL) == WallRing.GATE ? WallRing.GATE : WallRing.WALL);
        }
        long start = ring.iterator().next(), at = start, before = Long.MIN_VALUE;                 // one line, not two
        int len = 0;
        do {
            int u = (int) (at >> 32), v = (int) at;
            long next = Long.MIN_VALUE;
            for (int[] d : NB) { long c = key(u + d[0], v + d[1]); if (c != before && ring.contains(c)) { next = c; break; } }
            before = at; at = next; len++;
        } while (at != start && at != Long.MIN_VALUE && len <= ring.size());
        if (len != ring.size()) return null;
        int[] c = new int[res.size()];
        for (int i = 0; i < c.length; i++) c[i] = res.get(i);
        return c;
    }

    private static long key(int u, int v) { return ((long) u << 32) ^ (v & 0xffffffffL); }
}
