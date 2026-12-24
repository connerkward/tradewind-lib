package io.github.connerkward.tradewindlib;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a raze leaves of a round palisade (MM-629). It listens to {@link FortBuild} building the whole one, and of every column keeps only what stands on the
 * ground without a break, cut to the height {@link WallRuin} gives that place: posts and the lower walls of the towers. Walkways, roofs, platforms, ladders and
 * lights are gone. The ground work of the gates (path and earth) stays as it was.
 */
final class FortRuin implements FortBuild.Out {
    private final FortPlan p;
    private final FortBuild.Out to;
    private final long seed;
    private final double[][] left;
    private final Map<Long, Post> posts = new LinkedHashMap<>();

    private static final class Post { int x, z, top = Integer.MIN_VALUE; BlockState wood; final TreeMap<Integer, BlockState> more = new TreeMap<>(); }

    FortRuin(FortPlan p, FortBuild.Out to, long seed) {
        this.p = p; this.to = to; this.seed = seed;
        left = new double[p.loops.size()][];
        for (int k = 0; k < left.length; k++) {
            FortPlan.Loop l = p.loops.get(k);
            boolean[] gate = new boolean[l.length()];
            for (int i = 0; i < gate.length; i++) {
                FortPlan.Node n = l.node[i] < 0 ? null : p.nodes.get(l.node[i]);
                gate[i] = n != null && n.kind() == FortPlan.GATE && Math.abs((l.x[i] - n.x()) * n.nz() + (l.z[i] - n.z()) * n.nx()) <= FortPlan.OPEN;
            }
            left[k] = WallRuin.shares(seed + k, gate.length, true, gate);
        }
    }

    private Post post(int x, int z) { return posts.computeIfAbsent(FortPlan.key(x, z), k -> { Post q = new Post(); q.x = x; q.z = z; return q; }); }

    @Override public boolean in(int x, int z) { return to.in(x, z); }
    @Override public int ground(int x, int z) { return to.ground(x, z); }
    @Override public boolean road(int x, int z) { return to.road(x, z); }
    @Override public void clear(int x, int y, int z) { to.clear(x, y, z); }
    @Override public void put(int x, int y, int z, BlockState s) {
        if (s.is(Blocks.DIRT_PATH)) to.put(x, y, z, s);
        else if (log(s)) post(x, z).more.put(y, s);
    }
    @Override public void down(int x, int y, int z, BlockState s) {
        if (s.is(Blocks.DIRT)) { to.down(x, y, z, s); return; }
        Post q = post(x, z);
        if (y > q.top) { q.top = y; q.wood = s; }
    }

    private static boolean log(BlockState s) { return s.hasProperty(RotatedPillarBlock.AXIS) && s.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y && !s.is(Blocks.HAY_BLOCK); }

    /** The share left at this place: the line's, and a tower's own where one stands. */
    private double share(int x, int z) {
        for (FortPlan.Node n : p.nodes) {
            int r = switch (n.kind()) { case FortPlan.TOWER, FortPlan.WATCHTOWER -> 2; case FortPlan.BLOCKHOUSE, FortPlan.KEEP -> 3; default -> -1; };
            if (Math.max(Math.abs(x - n.x()), Math.abs(z - n.z())) <= r) return WallRuin.tower(seed, n.x(), n.z());
        }
        double s = 1;
        boolean near = false;
        for (int k = 0; k < left.length; k++) {
            int i = p.nearest(k, x, z);
            if (i < 0 || p.away(k, x, z) > 4) continue;
            near = true;
            FortPlan.Loop l = p.loops.get(k);
            FortPlan.Node n = l.node[i] < 0 ? null : p.nodes.get(l.node[i]);
            boolean gate = n != null && n.kind() == FortPlan.GATE;
            s = Math.min(s, gate ? Math.max(WallRuin.STUB, left[k][i]) : left[k][i]);     // the gate's own posts stand beside the way through, never in it
        }
        return near ? s : 0.6;
    }

    void finish() {
        for (Post q : posts.values()) {
            int g = to.ground(q.x, q.z), top = Math.max(q.top, g);
            if (q.wood == null) { q.wood = q.more.isEmpty() ? null : q.more.firstEntry().getValue(); if (q.wood == null) continue; }
            while (q.more.containsKey(top + 1)) top++;                                    // walls laid course by course
            boolean pole = !log(q.wood);                                                  // a fence: the prop of a walkway, or a stake
            double share = share(q.x, q.z);
            int high = top - g;
            if (high <= 0) continue;
            int keep = pole && RuinRules.unit(seed, q.x, 629, q.z, 14) < 0.55 ? 0 : WallRuin.kept(seed, q.x, q.z, share, high);
            BlockState s = pole ? q.wood : TownWallPiece.charred(seed, q.x, q.z, q.wood);
            for (int y = g + 1; y <= g + keep; y++) to.put(q.x, y, q.z, s);
            if (keep == 0 && !pole && !to.road(q.x, q.z) && RuinRules.unit(seed, q.x, 629, q.z, 15) < 0.25)      // a post that fell lies there
                to.put(q.x, g + 1, q.z, s.hasProperty(RotatedPillarBlock.AXIS) ? s.setValue(RotatedPillarBlock.AXIS, RuinRules.unit(seed, q.x, 629, q.z, 16) < 0.5 ? Direction.Axis.X : Direction.Axis.Z) : s);
        }
    }
}
