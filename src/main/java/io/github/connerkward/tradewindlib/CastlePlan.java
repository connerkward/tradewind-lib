package io.github.connerkward.tradewindlib;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * Strongpoints in a village's stone wall (MM-635): a castle, that is a small ward with its own walls, four towers, a gate to the village and a keep, or a single great
 * tower. The wall runs into one side and out of the other, and its walk goes on over the castle's. This class only finds the places and the way from each gate to the
 * nearest street; {@link CastleBuild} builds them. No Minecraft classes, so it is unit-testable.
 */
final class CastlePlan {
    private CastlePlan() {}

    /** GATE: a gatehouse ({@link TownGate}) over one of the ring's gates; its {@code way} is not a path but {look, half the passage beyond 2}. */
    static final int CASTLE = 0, TOWER = 1, GATE = 2;
    /** Half the width of a castle's ward over its walls, and of a great tower. */
    static final int WARD = 14, DRUM = 5;
    /** The walls stand at least this high over the ward: a wagon gate and its lintel. */
    static final int HIGH = WagonGate.MAIN_H + 2;
    private static final int GRID = 7, ROAD = 28;
    /** A gatehouse at its widest and a bit of wall. */
    private static final int GATE_ROOM = 14;

    /** {@code (x, z)} is the middle, {@code (nx, nz)} points out of the village, {@code floor} is the top block of the ground inside, {@code way} the path from the gate (x, z pairs). */
    record Node(int kind, int x, int z, int nx, int nz, int floor, int[] way) {
        int half() { return kind == GATE ? TownGate.side(way[0], way[1]) - (way[0] == TownGate.TALL ? 0 : 1) : kind == CASTLE ? WARD : DRUM; }
        /** Steps along the wall and out of the village, from the middle. */
        int along(int px, int pz) { return -(px - x) * nz + (pz - z) * nx; }
        int out(int px, int pz) { return (px - x) * nx + (pz - z) * nz; }
        int px(int a, int b) { return x - a * nz + b * nx; }
        int pz(int a, int b) { return z + a * nx + b * nz; }
        /** Inside its walls or within {@code more} blocks of them. */
        boolean holds(int px, int pz, int more) { return Math.max(Math.abs(px - x), Math.abs(pz - z)) <= half() + more; }
    }

    static int[] save(List<Node> nodes) {
        List<Integer> v = new ArrayList<>();
        for (Node n : nodes) {
            Collections.addAll(v, n.kind, n.x, n.z, n.nx, n.nz, n.floor, n.way.length);
            for (int w : n.way) v.add(w);
        }
        return v.stream().mapToInt(Integer::intValue).toArray();
    }

    static List<Node> load(int[] v) {
        List<Node> out = new ArrayList<>();
        for (int c = 0; c + 6 < v.length; ) {
            int[] way = java.util.Arrays.copyOfRange(v, c + 7, c + 7 + v[c + 6]);
            out.add(new Node(v[c], v[c + 1], v[c + 2], v[c + 3], v[c + 4], v[c + 5], way));
            c += 7 + way.length;
        }
        return out;
    }

    /**
     * Places up to one castle and {@code towers} great towers on the ring. {@code ox, oz} = world position of ring cell (0, 0); {@code ground} = the level the wall is
     * planned for: a ward much higher or lower would leave the wall's walk out of reach.
     */
    static List<Node> of(WallLayout lay, int ox, int oz, int ground, List<int[]> houses, List<int[]> streets, FortPlan.Land raw, boolean castle, int towers, long seed) {
        Map<Long, int[]> known = new HashMap<>();                 // heights on a coarse grid: one costs the generator milliseconds
        java.util.function.BiFunction<Integer, Integer, int[]> at = (x, z) -> {
            int gx = Math.round(x / (float) GRID) * GRID, gz = Math.round(z / (float) GRID) * GRID;
            return known.computeIfAbsent(FortPlan.key(gx, gz), k -> new int[]{raw.ground(gx, gz), raw.wet(gx, gz) ? 1 : 0});
        };
        java.util.Random r = new java.util.Random(seed);
        List<Node> out = new ArrayList<>();
        if (castle) { Node n = best(lay, ox, oz, ground, houses, streets, at, CASTLE, out, r); if (n != null) out.add(n); }
        for (int k = 0; k < towers; k++) { Node n = best(lay, ox, oz, ground, houses, streets, at, TOWER, out, r); if (n != null) out.add(n); }
        return out;
    }

    private static Node best(WallLayout lay, int ox, int oz, int ground, List<int[]> houses, List<int[]> streets, java.util.function.BiFunction<Integer, Integer, int[]> at,
                             int kind, List<Node> others, java.util.Random r) {
        int half = kind == CASTLE ? WARD : DRUM, room = half + (kind == CASTLE ? 7 : 5);
        record Try(Node n, double score) {}
        List<Try> found = new ArrayList<>();
        List<int[]> spots = new ArrayList<>();
        for (int i = 0; i < lay.n; i += kind == CASTLE ? 4 : 3) for (int o : kind == CASTLE ? new int[]{8, 4, 0, -4, -7} : new int[]{1}) spots.add(new int[]{i, o});
        Collections.shuffle(spots, r);
        for (int[] s : spots) {
            int i = s[0], o = s[1];
            if (!plain(lay, i, room)) continue;
            Node n = new Node(kind, ox + lay.u[i] + lay.du[i] * o, oz + lay.v[i] + lay.dv[i] * o, lay.du[i], lay.dv[i], 0, new int[0]);
            if (hits(houses, n, kind == CASTLE ? 5 : 3) || hits(streets, n, 3)) continue;
            boolean near = false;
            for (Node q : others) near |= Math.abs(q.x - n.x) + Math.abs(q.z - n.z) < 60;
            for (int k = 0; k < lay.n && !near; k++) if (Math.floorMod(k - i + room, lay.n) > 2 * room) near = n.holds(ox + lay.u[k], oz + lay.v[k], kind == CASTLE ? 6 : 4);     // another side of the wall
            for (int k = 0; k < lay.n && !near; k++) near = lay.type[k] == TownWallPiece.GATE && n.holds(ox + lay.u[k], oz + lay.v[k], GATE_ROOM);   // a gatehouse may come there
            if (near) continue;
            List<Integer> h = new ArrayList<>();
            boolean wet = false;
            for (int a = -half - 3; a <= half + 3 && !wet; a += Math.max(3, (half + 3) / 2)) for (int b = -half - 3; b <= half + 3 && !wet; b += Math.max(3, (half + 3) / 2)) {
                int[] g = at.apply(n.px(a, b), n.pz(a, b));
                wet = g[1] == 1; h.add(g[0]);
            }
            if (wet) continue;
            Collections.sort(h);
            int mid = h.get(h.size() / 2), floor = Math.max(ground - 2, Math.min(ground + 3, mid)), relief = h.get(h.size() - 1) - h.get(0);
            if (relief > (kind == CASTLE ? 9 : 8) || Math.abs(floor - mid) > 3) continue;
            int[] way = way(n, floor, houses, streets, at);
            if (way == null && kind == CASTLE) continue;
            found.add(new Try(new Node(kind, n.x, n.z, n.nx, n.nz, floor, way == null ? new int[0] : way), mid - 1.5 * relief + 5 * r.nextDouble()));     // castles like the high ground
            if (found.size() >= (kind == CASTLE ? 10 : 6)) break;
        }
        return found.stream().max(java.util.Comparator.comparingDouble(Try::score)).map(Try::n).orElse(null);
    }

    /**
     * The gatehouses of a ring: one over every gate that has straight wall enough either side, no house in its way and ground its footings can reach. The other gates stay
     * plain openings, also one too close to another gatehouse or to a strongpoint ({@code taken}). Its floor is the
     * ground where it stands, not the wall's own level: the wall comes down or up to it. A gate as wide as a wagon needs gets the wider gatehouse.
     */
    static List<Node> gates(WallLayout lay, int ox, int oz, List<int[]> houses, List<Node> taken, FortPlan.Land land, int look) {
        List<Node> out = new ArrayList<>();
        for (int a = 0; a < lay.n; a++) {
            if (lay.type[a] != TownWallPiece.GATE || lay.type[Math.floorMod(a - 1, lay.n)] == TownWallPiece.GATE) continue;
            int wide = 1;
            while (wide < lay.n && lay.type[(a + wide) % lay.n] == TownWallPiece.GATE) wide++;
            int c = (a + wide / 2) % lay.n, e = wide >= WagonGate.MAIN_W ? 1 : 0, side = TownGate.side(look, e) + 1;
            boolean ok = wide <= WagonGate.MAIN_W;
            for (int k = -side - 2; k <= side + 2 && ok; k++) {
                int i = Math.floorMod(c + k, lay.n);
                ok = !lay.covered[i] && !lay.slant[i] && lay.du[i] == lay.du[c] && lay.dv[i] == lay.dv[c] && lay.type[i] != TownWallPiece.TOWER
                        && (lay.type[i] == TownWallPiece.GATE) == (Math.floorMod(i - a, lay.n) < wide);
            }
            if (!ok) continue;
            int F = land.ground(ox + lay.u[c] + lay.du[c], oz + lay.v[c] + lay.dv[c]), low = F, high = F;
            Node n = new Node(GATE, ox + lay.u[c] + lay.du[c], oz + lay.v[c] + lay.dv[c], lay.du[c], lay.dv[c], F, new int[]{look, e});
            for (List<Node> l : List.of(taken, out)) for (Node o : l) ok &= Math.max(Math.abs(o.x - n.x), Math.abs(o.z - n.z)) > o.half() + side + 3;
            for (int k = -side; k <= side && ok; k++) for (int d = -3; d <= 5 && ok; d++) for (int[] h : houses) if (in(h, n.px(k, d), n.pz(k, d), 0)) { ok = false; break; }
            for (int k = -side; k <= side && ok; k += side / 2) for (int d = -3; d <= 5 && ok; d += 4) {
                int x = n.px(k, d), z = n.pz(k, d), g = land.ground(x, z);
                low = Math.min(low, g); high = Math.max(high, g);
                ok = !land.wet(x, z) && CurtainPlan.gateFits(F, low, high);
            }
            if (ok) out.add(n);
        }
        return out;
    }

    /** Nothing but straight wall for {@code room} cells either way: no gate, tower or bend. */
    private static boolean plain(WallLayout lay, int i, int room) {
        for (int k = -room; k <= room; k++) {
            int c = Math.floorMod(i + k, lay.n);
            if (lay.type[c] != TownWallPiece.WALL || lay.covered[c] || lay.slant[c] || lay.du[c] != lay.du[i] || lay.dv[c] != lay.dv[i]) return false;
        }
        return true;
    }

    private static boolean hits(List<int[]> boxes, Node n, int more) {
        int h = n.half() + more;
        for (int[] b : boxes) if (b[0] <= n.x + h && b[2] >= n.x - h && b[1] <= n.z + h && b[3] >= n.z - h) return true;
        return false;
    }

    /** From the gate to the nearest street, round the houses; null when there is none within reach or the gate opens on to a wall. Ends beside the street. */
    private static int[] way(Node n, int floor, List<int[]> houses, List<int[]> streets, java.util.function.BiFunction<Integer, Integer, int[]> at) {
        int h = n.half(), sx = n.px(0, -h - 3), sz = n.pz(0, -h - 3);
        for (int a = -2; a <= 2; a++) for (int b = 1; b <= 6; b++) for (int[] q : houses) if (in(q, n.px(a, -h - b), n.pz(a, -h - b), 0)) return null;
        ArrayDeque<int[]> q = new ArrayDeque<>();
        Map<Long, int[]> from = new HashMap<>();
        q.add(new int[]{sx, sz}); from.put(FortPlan.key(sx, sz), new int[]{sx, sz});
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] s : streets) if (in(s, c[0], c[1], 1)) {
                LinkedList<Integer> v = new LinkedList<>();
                for (int[] p = c; ; p = from.get(FortPlan.key(p[0], p[1]))) { v.addFirst(p[1]); v.addFirst(p[0]); if (p[0] == sx && p[1] == sz) break; }
                return v.stream().mapToInt(Integer::intValue).toArray();
            }
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = c[0] + d[0], b = c[1] + d[1];
                if (Math.abs(a - sx) + Math.abs(b - sz) > ROAD || n.out(a, b) >= -h - 2 || from.containsKey(FortPlan.key(a, b))) continue;
                boolean shut = at.apply(a, b)[1] == 1;
                for (int[] o : houses) shut |= in(o, a, b, 1);
                if (shut) continue;
                from.put(FortPlan.key(a, b), c); q.add(new int[]{a, b});
            }
        }
        return null;
    }

    private static boolean in(int[] b, int x, int z, int more) { return x >= b[0] - more && x <= b[2] + more && z >= b[1] - more && z <= b[3] + more; }

    /** Which ring cells a strongpoint takes the place of. */
    static boolean[] held(WallLayout lay, int ox, int oz, List<Node> nodes) {
        boolean[] h = new boolean[lay.n];
        for (Node n : nodes) for (int i = 0; i < lay.n; i++) h[i] |= n.holds(ox + lay.u[i], oz + lay.v[i], 0);
        return h;
    }

    /**
     * The heights of the wall with its strongpoints: the wall's walk meets each of them level, so one can walk on. {@code tops} is filled with the height of every
     * strongpoint's own walls. As {@link WallLayout#heights}, heights are only ever raised, so this ends.
     */
    static int[] heights(WallLayout lay, int ox, int oz, int[] target, int[] lowest, List<Node> nodes, int[] tops) {
        int[] t = target.clone(), lo = lowest.clone();
        for (int k = 0; k < tops.length; k++) tops[k] = nodes.get(k).floor + HIGH;
        for (int round = 0; ; round++) {
            for (int k = 0; k < tops.length; k++) for (int i = 0; i < lay.n; i++) if (nodes.get(k).holds(ox + lay.u[i], oz + lay.v[i], 2)) { t[i] = tops[k]; lo[i] = tops[k]; }
            int[] h = lay.heights(t, lo);
            boolean level = true;
            for (int k = 0; k < tops.length; k++) for (int i = 0; i < lay.n; i++) if (nodes.get(k).holds(ox + lay.u[i], oz + lay.v[i], 2) && h[i] > tops[k]) { tops[k] = h[i]; level = false; }
            if (level || round > 60) return h;
        }
    }
}
