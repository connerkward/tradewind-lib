// Conner Ward via Claude 2026
package io.github.connerkward.tradewindlib;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Makes one wall of the stone walls of two neighbouring towns (Conner, 2026-12-24: "towns should be able to demolish small sections of stone wall where it makes sense"):
 * the stretches that face each other come down, two short walls close the gap between what is left, and everything else stands as it did. Gates in those stretches stay,
 * with a little wall on either side, as the inner gates of old double towns do. Where a player has built on a stretch, or keeps something in a tower of it, that bit stays too.
 * Pure but for the {@link WallSite} it reads and writes (tested in {@code WallJoinTest}).
 */
final class WallJoin {
    /** Farthest the walls may stand apart, longest a link may be, and the shortest front the two must share. */
    static final int GAP = 48, LINK = 72, FRONT = 44;
    /** Wall left on each side of a gate that stays, from its middle. */
    static final int BESIDE = 11;

    /** One of the two towns: its wall's columns and its middle. */
    record Town(LongOpenHashSet wall, int x, int z) {}

    private final WallSite site;
    private final Curtain.Mat m;
    private final boolean alongZ;                 // the towns lie north and south of each other: u is x, v is z
    private final List<int[]> keep;
    /** What came down, by town; the new walls; what still stands, as boxes {x0, z0, x1, z1}; the box round it all {x, z, width, depth, 2}. */
    final LongOpenHashSet gone = new LongOpenHashSet();
    final List<CurtainPlan> links = new ArrayList<>();
    final List<int[]> stands = new ArrayList<>();
    int[] ring;
    /** What in the way of taking a column down is not the wall's own, for the log. */
    final java.util.Map<Block, Integer> kept = new java.util.LinkedHashMap<>();

    private WallJoin(WallSite site, Curtain.Mat m, boolean alongZ, List<int[]> keep) { this.site = site; this.m = m; this.alongZ = alongZ; this.keep = keep; }

    private int x(int u, int v) { return alongZ ? u : v; }
    private int z(int u, int v) { return alongZ ? v : u; }
    private long key(int u, int v) { return WallLines.key(x(u, v), z(u, v)); }
    private BlockState at(int u, int y, int v) { return site.getBlockState(new BlockPos(x(u, v), y, z(u, v))); }
    private void set(int u, int y, int v, BlockState s) { site.set(new BlockPos(x(u, v), y, z(u, v)), s); }
    private int top(int u, int v) { return site.has(x(u, v), z(u, v)) ? Curtain.surface(site, x(u, v), z(u, v)) : Integer.MIN_VALUE; }

    /** A town as this sees it: the columns by u, the box, and the side that faces the other. */
    private final class Side {
        final TreeMap<Integer, List<Integer>> cols = new TreeMap<>();
        final int mid, out;                       // the middle's v; +1 when the other town lies at larger v
        int u0 = Integer.MAX_VALUE, u1 = Integer.MIN_VALUE, v0 = Integer.MAX_VALUE, v1 = Integer.MIN_VALUE;
        final LongOpenHashSet wall;

        Side(Town t, int out) {
            wall = t.wall; mid = alongZ ? t.z : t.x; this.out = out;
            for (long k : t.wall) {
                int x = (int) (k >> 32), z = (int) k, u = alongZ ? x : z, v = alongZ ? z : x;
                u0 = Math.min(u0, u); u1 = Math.max(u1, u); v0 = Math.min(v0, v); v1 = Math.max(v1, v);
                cols.computeIfAbsent(u, q -> new ArrayList<>()).add(v);
            }
        }

        /** The outermost column of the wall towards the other town; null where it has none. */
        Integer face(int u) {
            Integer best = null;
            for (int v : cols.getOrDefault(u, List.of())) if ((v - mid) * out > 0 && (best == null || (v - best) * out > 0)) best = v;
            return best;
        }

        /** Blocks of wall in a row from the face inwards. */
        int deep(int u) { Integer f = face(u); int n = 0; if (f != null) while (wall.contains(key(u, f - n * out))) n++; return n; }

        /** A plain stretch of wall, straight for two blocks either side, with its walk above the ground outside. */
        boolean plain(int u) {
            Integer f = face(u);
            if (f == null) return false;
            for (int d = -2; d <= 2; d++) if (deep(u + d) != 3 || !f.equals(face(u + d))) return false;
            int walk = walk(u), ground = top(u, f + 2 * out);
            return ground != Integer.MIN_VALUE && walk - ground >= 3 && walk - ground <= 12 && !passage(u);
        }

        /** Height of the wall walk, or MIN_VALUE. */
        int walk(int u) {
            Integer f = face(u);
            int y = f == null ? Integer.MIN_VALUE : top(u, f - out);
            return y != Integer.MIN_VALUE && at(u, y, f - out).getBlock() instanceof StairBlock ? y - 1 : y;
        }

        /** Does a way go through the wall here, under something? */
        boolean passage(int u) {
            Integer f = face(u);
            if (f == null) return false;
            int g = Integer.MAX_VALUE;                                           // a gatehouse stands out from the wall: the land before it
            for (int k = 3; k <= 12; k += 3) { int y = top(u, f + k * out); if (y != Integer.MIN_VALUE) g = Math.min(g, y); }
            if (g == Integer.MAX_VALUE || !Curtain.soft(at(u, g + 1, f - out)) || !Curtain.soft(at(u, g + 2, f - out))) return false;
            for (int y = g + 3; y <= g + 14; y++) if (!Curtain.soft(at(u, y, f - out))) return true;
            return false;
        }
    }

    /** Plans it, or null when it makes no sense here: the walls overlap or stand too far apart, share too short a front, or no ground is free for a link. Changes nothing. */
    static WallJoin plan(WallSite site, Curtain.Mat m, Town a, Town b, List<int[]> keep) {
        boolean alongZ = Math.abs(a.z - b.z) >= Math.abs(a.x - b.x);
        WallJoin j = new WallJoin(site, m, alongZ, keep);
        boolean aFirst = alongZ ? a.z <= b.z : a.x <= b.x;
        return j.plan(j.new Side(aFirst ? a : b, 1), j.new Side(aFirst ? b : a, -1)) ? j : null;
    }

    private int uw, ue;

    private boolean plan(Side a, Side b) {
        if (a.wall.isEmpty() || b.wall.isEmpty() || b.v0 <= a.v1 + 1 || b.v0 - a.v1 > GAP) return false;
        int lo = Math.max(a.u0, b.u0), hi = Math.min(a.u1, b.u1), reach = (hi - lo) / 3;
        if (hi - lo < FRONT) return false;
        uw = ue = Integer.MIN_VALUE;
        for (int u = lo; u <= lo + reach && uw == Integer.MIN_VALUE; u++) if (link(a, b, u, 1)) uw = u;
        for (int u = hi; u >= hi - reach && ue == Integer.MIN_VALUE; u--) if (link(a, b, u, -1)) ue = u;
        if (uw == Integer.MIN_VALUE || ue == Integer.MIN_VALUE) return false;
        for (Side s : List.of(a, b)) down(s);
        links.add(wall(a, b, uw, 1));
        links.add(wall(a, b, ue, -1));
        for (Side s : List.of(a, b)) stand(s);
        for (int[] l : new int[][] {{uw, uw + 2}, {ue - 2, ue}}) stands.add(box(l[0], a.face(l[0]) + 1, l[1], b.face(l[0]) - 1));
        int[] all = box(Math.min(a.u0, b.u0) + 2, a.v0 + 2, Math.max(a.u1, b.u1) - 2, b.v1 - 2);   // corner towers stand two blocks out from the line
        ring = new int[] {all[0], all[1], all[2] - all[0], all[3] - all[1], 2};
        return true;
    }

    private int[] box(int u0, int v0, int u1, int v1) { return new int[] {x(u0, v0), z(u0, v0), x(u1, v1), z(u1, v1)}; }

    /** Can a wall three wide stand here from the one town's wall to the other's, its outer line at {@code u} and the rest of it further in ({@code in})? */
    private boolean link(Side a, Side b, int u, int in) {
        int mid = u + in;
        if (!a.plain(mid) || !b.plain(mid)) return false;
        for (int d = -BESIDE; d <= BESIDE; d++) if (a.passage(mid + d) || b.passage(mid + d)) return false;
        int from = a.face(mid) + 1, to = b.face(mid) - 1;
        if (to < from || to - from >= LINK) return false;
        int before = Integer.MIN_VALUE;
        for (int v = from; v <= to; v++) for (int d = -2; d <= 2; d++) {
            int y = top(mid + d, v), x = x(mid + d, v), z = z(mid + d, v);
            if (y == Integer.MIN_VALUE || !TownWallPiece.natural(at(mid + d, y, v))) return false;     // water, a road, anything built
            for (int[] k : keep) if (x >= k[0] - 1 && x <= k[2] + 1 && z >= k[1] - 1 && z <= k[3] + 1) return false;
            if (d == 0) { if (before != Integer.MIN_VALUE && Math.abs(y - before) > 3) return false; before = y; }
        }
        return true;
    }

    /** The stretch of a town's wall between the links, but for its gates and what players made of it. */
    private void down(Side s) {
        boolean[] stays = new boolean[ue - uw + 1];
        for (int u = uw; u <= ue; u++) if (s.passage(u)) for (int k = -BESIDE; k <= BESIDE; k++) if (u + k >= uw && u + k <= ue) stays[u + k - uw] = true;
        for (int u = uw; u < uw + 3; u++) stays[u - uw] = stays[ue - u] = true;
        for (int k = 3; k <= 12 && s.deep(uw + k) > 3; k++) stays[k] = true;                              // no tower is cut in two
        for (int k = 3; k <= 12 && s.deep(ue - k) > 3; k++) stays[ue - uw - k] = true;
        List<int[]> cols = new ArrayList<>(), theirs = new ArrayList<>();
        for (int u = uw; u <= ue; u++) if (!stays[u - uw]) for (int v : s.cols.getOrDefault(u, List.of())) if ((v - s.mid) * s.out > 0) {
            int g = ground(s, u, v);
            if (g == Integer.MIN_VALUE || !ours(u, v, g)) theirs.add(new int[] {u, v}); else cols.add(new int[] {u, v});
        }
        for (int[] c : cols) if (theirs.stream().noneMatch(t -> Math.abs(t[0] - c[0]) <= 4 && Math.abs(t[1] - c[1]) <= 4)) gone.add(key(c[0], c[1]));
    }

    /** Is everything over the ground in this column the wall's own? */
    private boolean ours(int u, int v, int g) {
        for (int y = site.height(x(u, v), z(u, v)); y > g; y--) {
            BlockState s = at(u, y, v);
            if (Curtain.soft(s) || own(s) || y <= g + 4 && (TownWallPiece.natural(s) || WallRoads.road(s))) continue;               // the land may lie a little higher here than beside the wall
            kept.merge(s.getBlock(), 1, Integer::sum);
            return false;
        }
        return true;
    }

    private boolean own(BlockState s) {
        for (Block b : new Block[] {m.stone(), m.stoneStairs(), m.stoneSlab(), m.dressed(), m.dressedStairs(), m.log(), m.planks(), m.roofStairs(), m.roofSlab(), Blocks.LADDER, Blocks.LANTERN}) if (s.is(b)) return true;
        return false;
    }

    /** The land under a column of the wall, between that on both sides of it; MIN_VALUE when there is none to go by. */
    private int ground(Side s, int u, int v) {
        int[] y = new int[2], far = new int[2];
        for (int e = 0; e < 2; e++) { int[] n = beside(s, u, v, e == 0 ? 1 : -1); y[e] = n == null ? Integer.MIN_VALUE : n[0]; far[e] = n == null ? 0 : n[1]; }
        if (y[0] == Integer.MIN_VALUE) return y[1];
        return y[1] == Integer.MIN_VALUE ? y[0] : Math.round((y[0] * far[1] + y[1] * far[0]) / (float) (far[0] + far[1]));
    }

    /** The nearest open land from this column that way: {height, blocks off}. */
    private int[] beside(Side s, int u, int v, int way) {
        for (int k = 1; k <= 14; k++) {
            if (s.wall.contains(key(u, v + k * way))) continue;
            int y = top(u, v + k * way);
            if (y != Integer.MIN_VALUE && TownWallPiece.natural(at(u, y, v + k * way))) return new int[] {y, k};
        }
        return null;
    }

    private CurtainPlan wall(Side a, Side b, int u, int in) {
        int from = a.face(u + in) + 1, to = b.face(u + in) - 1, n = to - from + 1;
        int nx = x(-in, 0), nz = z(-in, 0), ax = -nz, az = nx, step = ax + az;                               // walked clockwise, as every wall is: outward (az, -ax)
        List<CurtainPlan.Cell> cells = new ArrayList<>();
        int[] low = new int[n], high = new int[n];
        for (int i = 0; i <= n; i++) {
            int v = step > 0 ? from + i : to - i;
            cells.add(new CurtainPlan.Cell(x(u, v), z(u, v), nx, nz, ax, az, false));
            if (i == n) break;
            low[i] = Integer.MAX_VALUE; high[i] = Integer.MIN_VALUE;
            for (int d = 0; d < 3; d++) { int y = top(u + d * in, v); low[i] = Math.min(low[i], y); high[i] = Math.max(high[i], y); }
        }
        int first = (step > 0 ? a : b).walk(u + in), last = (step > 0 ? b : a).walk(u + in);
        return CurtainPlan.link(cells, low, high, first, last);
    }

    /** What is left of a town's wall, as boxes: its three other sides, and what stands of this one. */
    private void stand(Side s) {
        int near = s.out > 0 ? s.v1 : s.v0, far = s.out > 0 ? s.v0 : s.v1;
        stands.add(box(s.u0, Math.min(near, far), s.u0 + 5, Math.max(near, far)));
        stands.add(box(s.u1 - 5, Math.min(near, far), s.u1, Math.max(near, far)));
        stands.add(box(s.u0, Math.min(far, far + 5 * s.out), s.u1, Math.max(far, far + 5 * s.out)));
        int from = Integer.MIN_VALUE, lo = 0, hi = 0;
        for (int u = s.u0; u <= s.u1 + 1; u++) {
            Integer f = s.face(u);
            boolean wall = u <= s.u1 && f != null && !gone.contains(key(u, f));
            if (wall && from != Integer.MIN_VALUE && f - 2 * s.out <= hi + 3 && f >= lo - 3) { lo = Math.min(lo, Math.min(f, f - 2 * s.out)); hi = Math.max(hi, Math.max(f, f - 2 * s.out)); continue; }
            if (from != Integer.MIN_VALUE) stands.add(box(from, lo, u - 1, hi));
            from = wall ? u : Integer.MIN_VALUE;
            if (wall) { lo = Math.min(f, f - 2 * s.out); hi = Math.max(f, f - 2 * s.out); }
        }
    }

    /** Does it: first the new walls, so the town is never open, then the old stretches come down and the ground is made good. */
    void build(Town a, Town b) {
        LongOpenHashSet all = new LongOpenHashSet(a.wall); all.addAll(b.wall);
        List<int[]> todo = new ArrayList<>();                                                                    // {u, v, ground}, read before anything changes
        List<BlockState> cover = new ArrayList<>();
        boolean aFirst = alongZ ? a.z <= b.z : a.x <= b.x;
        Side[] sides = {new Side(aFirst ? a : b, 1), new Side(aFirst ? b : a, -1)};
        for (Side s : sides) for (var e : s.cols.entrySet()) for (int v : e.getValue()) if (gone.contains(key(e.getKey(), v))) {
            int u = e.getKey();
            int[] n = beside(s, u, v, s.out), i = beside(s, u, v, -s.out), by = n == null || i != null && i[1] < n[1] ? i : n;
            todo.add(new int[] {u, v, ground(s, u, v)});
            cover.add(at(u, by[0], v + by[1] * (by == n ? s.out : -s.out)));
        }
        for (CurtainPlan l : links) Curtain.build(site, l, m, null);
        for (Side s : sides) for (int l = 0; l < 2; l++) for (int d = 1; d <= 2; d++) {                          // from the old walk on to the new
            int u = l == 0 ? uw + d : ue - d, f = s.face(u), w = s.walk(u);
            for (int y = w + 1; y <= w + 2; y++) if (own(at(u, y, f))) set(u, y, f, Blocks.AIR.defaultBlockState());
        }
        for (int i = 0; i < todo.size(); i++) {
            int u = todo.get(i)[0], v = todo.get(i)[1], g = todo.get(i)[2];
            for (int y = site.height(x(u, v), z(u, v)) + 1; y > g; y--) if (own(at(u, y, v))) set(u, y, v, Blocks.AIR.defaultBlockState());
            BlockState top = cover.get(i), under = top.is(BlockTags.DIRT) ? Blocks.DIRT.defaultBlockState() : top;
            for (int y = g; y > g - 6; y--) if (y == g || y > g - 3 && own(at(u, y, v)) || Curtain.soft(at(u, y, v))) set(u, y, v, y == g ? top : under);
            for (int p = -2; p <= 2; p++) for (int q = -2; q <= 2; q++) {                                        // ladders that leant on it, eaves over it
                int x = x(u + p, v + q), z = z(u + p, v + q);
                if (all.contains(WallLines.key(x, z)) || keep.stream().anyMatch(k -> x >= k[0] && x <= k[2] && z >= k[1] && z <= k[3])) continue;
                for (int y = Math.max(site.height(x, z), g + 12); y > g; y--) {
                    BlockState s = site.getBlockState(new BlockPos(x, y, z));
                    if (s.is(Blocks.LADDER) || y > g + 8 && (s.is(m.roofStairs()) || s.is(m.roofSlab()) || s.is(m.planks()))) site.set(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }
}
