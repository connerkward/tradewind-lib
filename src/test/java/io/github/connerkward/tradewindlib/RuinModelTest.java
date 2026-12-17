package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import io.github.connerkward.tradewindlib.RuinRules.Act;
import io.github.connerkward.tradewindlib.RuinRules.Family;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The ruin model on synthetic buildings (timber, stone, a span over a void): after raze + connection pass nothing is unsupported, and the ruin is not bare. */
class RuinModelTest {
    /** A grid of building blocks over flat ground at y < 0 (ground cells are not in the map). */
    static final class Grid implements RuinRules.Voxels {
        final Map<Long, Family> m = new HashMap<>();
        final java.util.function.BiPredicate<Integer, Integer> hole;   // columns where the terrain is missing (a ravine)
        Grid(java.util.function.BiPredicate<Integer, Integer> hole) { this.hole = hole; }
        static long k(int x, int y, int z) { return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512); }
        void set(int x, int y, int z, Family f) { m.put(k(x, y, z), f); }
        public boolean fabric(int x, int y, int z) { return m.containsKey(k(x, y, z)); }
        public boolean anchor(int x, int y, int z) { return y < 0 && !hole.test(x, z) && !m.containsKey(k(x, y, z)); }   // terrain top at y = -1
        public void remove(int x, int y, int z) { m.remove(k(x, y, z)); }
    }

    static void house(Grid g, int x0, int z0, int w, int d, boolean timber, boolean upper) { house(g, x0, z0, w, d, timber, upper, false); }

    /** @param mixed planks to y 2, masonry above (a stone upper course on a timber lower wall) */
    static void house(Grid g, int x0, int z0, int w, int d, boolean timber, boolean upper, boolean mixed) {
        for (int x = x0; x < x0 + w; x++) for (int z = z0; z < z0 + d; z++) {
            boolean edge = x == x0 || x == x0 + w - 1 || z == z0 || z == z0 + d - 1;
            boolean corner = (x == x0 || x == x0 + w - 1) && (z == z0 || z == z0 + d - 1);
            g.set(x, 0, z, timber ? Family.PLANKS : Family.STONE_BRICKS);   // floor / foundation
            for (int y = 1; y <= 4; y++) {
                if (!edge) { if (upper && y == 3) g.set(x, y, z, Family.PLANKS); continue; }   // upper floor on the walls' inner ring
                boolean door = x == x0 + w / 2 && z == z0 && y <= 2, window = y == 3 && (x + z) % 3 == 0 && !corner;
                if (door || window) continue;
                g.set(x, y, z, mixed ? (y <= 2 ? Family.PLANKS : Family.STONE_BRICKS) : timber ? (corner ? Family.LOG : Family.PLANKS) : Family.STONE_BRICKS);
            }
            for (int y = 5; y <= 6; y++) if (x - x0 + (y - 5) < w && x - x0 >= y - 5 && (x - x0 + (y - 5) < w - (y - 5)))   // roof, an eave over the walls
                g.set(x, y, z, Family.WOOD_STAIRS);
        }
        for (int x = x0 - 1; x <= x0 + w; x++) for (int z = z0 - 1; z <= z0 + d; z++) if (x < x0 || x >= x0 + w || z < z0 || z >= z0 + d) g.set(x, 5, z, Family.WOOD_SLAB);   // eave ring
    }

    /** Raze as the callers do: heights from each column's own base (hanging columns take their wall's), then the connection pass. Returns blocks the connection pass had to remove. */
    static int raze(Grid g, long seed, int variant) {
        final int o = 30, n = 80;   // footprint window x, z in -30..49
        int[] lowest = new int[n * n];
        boolean[] sup = new boolean[n * n];
        java.util.Arrays.fill(lowest, Integer.MIN_VALUE);
        for (int x = 0; x < n; x++) for (int z = 0; z < n; z++)
            for (int y = -5; y < 20; y++) if (g.fabric(x - o, y, z - o)) { lowest[x * n + z] = y; sup[x * n + z] = y == 0 && !g.hole.test(x - o, z - o) || g.anchor(x - o, y - 1, z - o); break; }
        int[] base = RuinRules.columnBases(n, n, lowest, sup);
        for (int x = -o; x < n - o; x++) for (int z = -o; z < n - o; z++) {
            int b = base[(x + o) * n + (z + o)];
            boolean cut = false, belowStruct = true;
            for (int y = -5; y < 20; y++) {
                Family f = g.m.get(Grid.k(x, y, z));
                if (f == null) { belowStruct = false; continue; }
                boolean hanging = !belowStruct && y > b;
                belowStruct = RuinRules.structural(f);
                Act a = cut ? Act.REMOVE : RuinRules.razeAct(seed, x, y, z, f, y - b, variant, RuinRules.Climate.TEMPERATE, false, hanging);
                if (a == Act.REMOVE && RuinRules.structural(f)) cut = true;
                if (a == Act.REMOVE) g.m.remove(Grid.k(x, y, z));
            }
        }
        return RuinRules.prune(g, -20, -5, -20, 40, 20, 40);
    }

    @Test void housesAreSupportedByConstructionAndNotBare() {
        long keptAbove = 0, houses = 0, hung = 0;
        for (int seed = 0; seed < 60; seed++) for (int kind = 0; kind < 4; kind++) {
            Grid g = new Grid((x, z) -> false);
            boolean upper = kind % 2 == 1;
            house(g, 0, 0, 7 + kind % 2, 8, kind < 2, upper);
            int pruned = raze(g, 1000 + seed * 31L, seed % 2 == 0 ? RuinRules.RUINED : RuinRules.BURNT);
            if (!upper) hung += pruned;   // an upper floor spans the interior and is judged by the connection pass; single-storey houses need no cleanup
            assertEquals(0, RuinRules.prune(g, -20, -5, -20, 40, 20, 40), "nothing unsupported is left");
            houses++;
            for (long key : g.m.keySet()) if (((key >> 20 & 0xFFFFF) - 512) >= 1) keptAbove++;
        }
        assertEquals(0, hung, "the model leaves nothing for the connection pass to remove on a single-storey house (roofs and eaves above the cap go whole)");
        assertTrue(keptAbove / (double) houses > 8, "razed houses keep walls above the floor, not just a bare terrace: " + keptAbove / (double) houses);
    }

    @Test void mixedMaterialWallsNeverLeaveALintelOrAnUpperCourseHanging() {
        long pruned = 0, kept = 0;
        for (int seed = 0; seed < 300; seed++) {
            Grid g = new Grid((x, z) -> false);
            house(g, 0, 0, 7 + seed % 3, 7 + seed % 2, true, false, true);
            pruned += raze(g, 9000 + seed * 17L, RuinRules.RUINED);
            kept += g.m.size();
        }
        assertEquals(0, pruned, "stone over removed timber, lintels over openings: handled by the model, not by cleanup");
        assertTrue(kept > 300 * 20, "and the ruins are not bare: " + kept / 300.0);
    }

    @Test void timberKeepsPostsAndLowerWalls() {
        long walls = 0, n = 0;
        for (int seed = 0; seed < 100; seed++) {
            Grid g = new Grid((x, z) -> false);
            house(g, 0, 0, 7, 7, true, false);
            raze(g, 5000 + seed, RuinRules.RUINED);
            for (var e : g.m.entrySet()) if (((e.getKey() >> 20 & 0xFFFFF) - 512) >= 1 && (e.getValue() == Family.LOG || e.getValue() == Family.PLANKS)) walls++;
            n++;
        }
        assertTrue(walls / (double) n > 5, "timber ruins keep posts and lower walls: " + walls / (double) n);
    }

    @Test void aSpanOverAVoidSurvivesWholeOrCollapsesCompletely() {
        // a cobble street along x at y 0, z = 0; ravine under x in 5..14
        for (int variant = 0; variant < 2; variant++) {
            Grid g = new Grid((x, z) -> x >= 5 && x <= 14);
            for (int x = 0; x <= 19; x++) g.set(x, 0, 0, Family.COBBLE);
            int before = g.m.size();
            int hung = raze(g, 77, variant == 0 ? RuinRules.RUINED : RuinRules.BURNT);
            assertEquals(before, g.m.size(), "a street that reaches ground at both ends stays whole over the ravine");
            assertEquals(0, hung);
        }
        Grid cut = new Grid((x, z) -> x >= -5 && x <= 25);   // no ground anywhere under or beside it: a span cut off from both ends
        for (int x = 0; x <= 19; x++) cut.set(x, 0, 0, Family.COBBLE);
        raze(cut, 77, RuinRules.RUINED);
        assertEquals(0, cut.m.size(), "a span with no ground at either end collapses completely");
        Grid half = new Grid((x, z) -> x >= 5);   // ground only at x < 5, span runs to x = 19: still one piece, reached from one end
        for (int x = 0; x <= 19; x++) half.set(x, 0, 0, Family.COBBLE);
        raze(half, 77, RuinRules.RUINED);
        assertEquals(20, half.m.size(), "a cantilever off one bank is whole, never half");
    }

    @Test void theConnectionPassCanFail() {
        Grid g = new Grid((x, z) -> false);
        g.set(0, 0, 0, Family.COBBLE);
        g.set(5, 4, 5, Family.COBBLE);   // hangs in the air, touches nothing
        g.set(5, 5, 5, Family.COBBLE);
        assertEquals(2, RuinRules.prune(g, -2, -2, -2, 8, 8, 8));
        assertTrue(g.fabric(0, 0, 0));
        assertFalse(g.fabric(5, 4, 5));
    }
}
