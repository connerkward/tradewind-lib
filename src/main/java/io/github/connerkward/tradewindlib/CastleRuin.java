package io.github.connerkward.tradewindlib;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a raze leaves of a castle or great tower in a stone wall (MM-629). It listens to {@link CastleBuild} building the whole one: the ground work goes through as
 * it is, of everything above the yard only masonry that stands on the ground without a break stays, cut to an uneven height. Floors, roofs, doors, ladders,
 * lights and furniture are gone, and so is whatever stood over an opening.
 */
final class CastleRuin implements CastleBuild.Out {
    private final CastlePlan.Node n;
    private final CastleBuild.Out to;
    private final long seed;
    private final Set<Block> masonry = new HashSet<>();
    private final Map<Long, TreeMap<Integer, BlockState>> cols = new LinkedHashMap<>();

    CastleRuin(CastlePlan.Node n, CastleBuild.Out to, long seed) { this.n = n; this.to = to; this.seed = seed; }

    @Override public boolean in(int x, int z) { return to.in(x, z); }
    @Override public int ground(int x, int z) { return to.ground(x, z); }
    @Override public BlockState stone(Block b, int x, int y, int z) { BlockState s = to.stone(b, x, y, z); masonry.add(s.getBlock()); return s; }

    @Override public void put(int x, int y, int z, BlockState s) {
        boolean earth = s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.SAND) || s.is(Blocks.SANDSTONE) && y <= n.floor();
        if (y <= n.floor() || earth || s.isAir()) to.put(x, y, z, s);
        if (y > n.floor()) cols.computeIfAbsent(FortPlan.key(x, z), k -> new TreeMap<>()).put(y, s);
    }

    /** Slow noise over the plan, 0 to 1. */
    private double wave(int x, int z) {
        int w = 5, a = Math.floorDiv(x, w), b = Math.floorDiv(z, w);
        double u = Math.floorMod(x, w) / (double) w, v = Math.floorMod(z, w) / (double) w;
        double p = at(a, b) * (1 - u) + at(a + 1, b) * u, q = at(a, b + 1) * (1 - u) + at(a + 1, b + 1) * u;
        return p * (1 - v) + q * v;
    }
    private double at(int a, int b) { return RuinRules.unit(seed, a, 629, b, 21); }

    private double share(int x, int z) {
        double w = wave(x, z);
        if (n.kind() != CastlePlan.CASTLE) return 0.3 + 0.5 * w;
        int a = n.along(x, z), b = n.out(x, z), r = CastlePlan.WARD;
        if (Math.abs(a) <= 6 && b >= -2 && b <= 10) return 0.25 + 0.6 * w;                  // the keep stays the tallest
        if (Math.abs(a) >= r - 5 && Math.abs(b) >= r - 5) return Math.min(0.9, WallRuin.tower(seed, n.x() + Integer.signum(a), n.z() + Integer.signum(b)) * (0.7 + 0.5 * w));
        return w < 0.33 ? 0.1 * w : 0.3 + 0.65 * w;                                         // the ward's walls, breached
    }

    /** Puts what is left; returns its columns: x, z, lowest block, top as built, blocks kept. */
    List<int[]> finish() {
        List<int[]> out = new ArrayList<>();
        int low = n.floor() + 1;
        for (var e : cols.entrySet()) {
            TreeMap<Integer, BlockState> c = e.getValue();
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey(), high = 0;
            while (c.containsKey(low + high) && masonry.contains(c.get(low + high).getBlock())) high++;
            if (high == 0) continue;
            int keep = WallRuin.kept(seed, x, z, share(x, z), high);
            for (int k = 0; k < keep; k++) to.put(x, low + k, z, c.get(low + k));
            out.add(new int[]{x, z, low, low + high + 2, keep});
        }
        return out;
    }
}
