// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.siting;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Terrain fit (MM-D633): a rigid surface structure must not stand on a pedestal or overhang a drop. The start is placed from ONE height (the heightmap at
 * its start point), so on a slope the downhill part hangs in the air (gen11 -1438,110,380: a Cloudy Temple with 18-42 blocks of air under its north half).
 * Pure decision over piece boxes {minX, minY, minZ, maxX, maxY, maxZ} and a height function: the cheapest of "as placed", "sunk by up to maxSink",
 * "slid sideways by up to maxShift (with sinking)" whose hanging share is within bounds, or none (the caller vetoes the start).
 */
public final class TerrainFit {
    private TerrainFit() {}

    /** Top block of the terrain (WORLD_SURFACE_WG, so a structure on a lake counts as supported by the water) at a column. */
    public interface Heights { int top(int x, int z); }

    /** @param tolerance blocks of air under a column's lowest surface piece that still count as seated; maxHang most share of covered columns above it; stride sample spacing (a divisor of every shift) */
    public record Params(int tolerance, double maxHang, int maxSink, int maxShift, int stride) {
        public Params { if (stride < 1) throw new IllegalArgumentException("stride"); }
    }

    /** Move every piece by (dx, dy, dz); hang is the hanging share after the move. */
    public record Plan(int dx, int dy, int dz, double hang) {
        public boolean moves() { return dx != 0 || dy != 0 || dz != 0; }
    }

    /** Samples of one run, so shifts that are multiples of the stride reuse heights. */
    private static final class Cache {
        final Heights h; final Map<Long, Integer> m = new HashMap<>();
        Cache(Heights h) { this.h = h; }
        int top(int x, int z) { return m.computeIfAbsent(((long) x << 32) ^ (z & 0xffffffffL), k -> h.top(x, z)); }
    }

    /** Share of the covered columns whose lowest surface-reaching piece floats more than tolerance above the ground after the move; 0 when nothing is covered. */
    public static double hang(List<int[]> boxes, Heights heights, int dx, int dy, int dz, Params p) {
        return hang(boxes, new Cache(heights), dx, dy, dz, p);
    }

    private static double hang(List<int[]> boxes, Cache c, int dx, int dy, int dz, Params p) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int[] b : boxes) { x0 = Math.min(x0, b[0]); z0 = Math.min(z0, b[2]); x1 = Math.max(x1, b[3]); z1 = Math.max(z1, b[5]); }
        int s = p.stride();
        int covered = 0, hanging = 0;
        for (int x = Math.floorDiv(x0, s) * s; x <= x1; x += s) for (int z = Math.floorDiv(z0, s) * s; z <= z1; z += s) {
            int ground = c.top(x + dx, z + dz);
            int lowest = Integer.MAX_VALUE;
            for (int[] b : boxes) {
                if (x < b[0] || x > b[3] || z < b[2] || z > b[5]) continue;
                if (b[4] + dy < ground - 1) continue;   // a buried piece does not hang
                lowest = Math.min(lowest, b[1] + dy);
            }
            if (lowest == Integer.MAX_VALUE) continue;
            covered++;
            if (lowest - ground > p.tolerance()) hanging++;
        }
        return covered == 0 ? 0 : hanging / (double) covered;
    }

    /** The cheapest fitting move, (0,0,0) when the structure already fits, or null when none within the limits fits. Cost = horizontal blocks + 3 x blocks sunk. */
    public static Plan plan(List<int[]> boxes, Heights heights, Params p) {
        Cache c = new Cache(heights);
        Plan best = null; double bestCost = Double.MAX_VALUE;
        int step = Math.max(p.stride(), 8);
        for (int ring = 0; ring * step <= p.maxShift(); ring++) {
            int d = ring * step;
            if (best != null && d >= bestCost) break;   // a farther slide cannot be cheaper
            for (int[] dir : ring == 0 ? new int[][]{{0, 0}} : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                int dx = dir[0] * d, dz = dir[1] * d;
                for (int sink = 0; sink <= p.maxSink(); sink++) {
                    double cost = Math.max(Math.abs(dx), Math.abs(dz)) + 3.0 * sink;
                    if (cost >= bestCost) break;
                    double hg = hang(boxes, c, dx, -sink, dz, p);
                    if (hg <= p.maxHang()) { best = new Plan(dx, -sink, dz, hg); bestCost = cost; break; }
                }
            }
        }
        return best;
    }
}
