// Conner Ward via Claude 2026
package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Two walled towns side by side get one wall: the stretches between them come down, and nothing else does. */
class WallJoinTest {
    @BeforeAll static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    static final Curtain.Mat M = Curtain.Mat.of("minecraft:village_plains");

    /** Land in memory, rising to the east. Coarse dirt: block tags are not loaded in a unit test. */
    static final class Land implements WallSite {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        final double slope;
        Land(double slope) { this.slope = slope; }
        int ground(int x) { return 64 + (int) Math.floor(x * slope); }
        @Override public BlockState getBlockState(BlockPos p) { BlockState s = blocks.get(p); return s != null ? s : (p.getY() == ground(p.getX()) ? Blocks.COARSE_DIRT : p.getY() < ground(p.getX()) ? Blocks.DIRT : Blocks.AIR).defaultBlockState(); }
        @Override public void set(BlockPos p, BlockState s) { blocks.put(p.immutable(), s); }
        @Override public int height(int x, int z) { int y = 200; while (getBlockState(new BlockPos(x, y - 1, z)).isAir()) y--; return y; }
        @Override public int minY() { return 0; }
        @Override public boolean has(int x, int z) { return true; }
    }

    static WallJoin.Town town(Land l, int[] houses, List<int[]> streets) {
        CurtainPlan p = CurtainPlan.of(List.of(houses), streets, (x, z) -> l.ground(x));
        Curtain.build(l, p, M, (cx, F, cz, nx, nz) -> TownGate.gatehouse(Curtain.land(l), cx, F, cz, nx, nz, M, TownGate.look(M), 0, F + CurtainPlan.GATE_WALK));
        return new WallJoin.Town(WallLines.columns(p), (houses[0] + houses[2]) / 2, (houses[1] + houses[3]) / 2);
    }

    static boolean free(Land l, int x, int z) {
        int y = l.ground(x);
        for (int k = 3; k <= 5; k++) if (!Curtain.soft(l.getBlockState(new BlockPos(x, y + k, z)))) return false;
        return true;
    }

    /** Blocks one can walk to from (x, z) with nothing head-high in the way, within the box. */
    static boolean reaches(Land l, int x, int z, int tx, int tz, int[] box) {
        LongOpenHashSet seen = new LongOpenHashSet();
        ArrayDeque<int[]> q = new ArrayDeque<>(List.of(new int[] {x, z}));
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (c[0] == tx && c[1] == tz) return true;
            if (c[0] < box[0] || c[1] < box[1] || c[0] > box[2] || c[1] > box[3] || !seen.add(WallLines.key(c[0], c[1])) || !free(l, c[0], c[1])) continue;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) q.add(new int[] {c[0] + d[0], c[1] + d[1]});
        }
        return false;
    }

    private static final int[] ALL = {-60, -60, 190, 300};

    @Test void twoWallsBecomeOne() {
        for (double slope : new double[] {0, 0.05, 0.12}) for (int shift : new int[] {0, 18}) {
            String here = "slope " + slope + " shift " + shift;
            Land l = new Land(slope);
            List<int[]> north = List.of(), south = List.of();
            WallJoin.Town a = town(l, new int[] {0, 0, 99, 99}, List.of(new int[] {-40, 49, 20, 51})), b = town(l, new int[] {shift, 130, 99 + shift, 229}, List.of(new int[] {80, 179, 160, 181}));
            Map<BlockPos, BlockState> before = new HashMap<>(l.blocks);
            assertFalse(reaches(l, 50, 60, 60, 170, new int[] {-3, -60, 101, 300}), "the towns are walled off, " + here);
            WallJoin j = WallJoin.plan(l, M, a, b, List.of(new int[] {0, 0, 99, 99}, new int[] {shift, 130, 99 + shift, 229}));
            assertNotNull(j, here);
            assertEquals(before, l.blocks, "a plan changes nothing");
            j.build(a, b);
            // from the one to the other without a gate, and no way in from the field between them
            assertTrue(reaches(l, 50, 60, 60, 170, new int[] {shift + 15, 40, 85, 190}), "still walled off, " + here);
            int uw = j.links.get(0).cells.get(0).x(), ue = j.links.get(1).cells.get(0).x();
            for (int side : new int[] {-1, 1}) {
                int x = side < 0 ? shift - 20 : 120;
                assertFalse(reaches(l, x, 115, (uw + ue) / 2, 115, new int[] {side < 0 ? -30 : uw + 4, 100, side < 0 ? ue - 4 : 150, 128}), "open to the field, " + here);
            }
            // everything outside the stretches stands as it did
            for (var e : before.entrySet()) {
                BlockPos p = e.getKey();
                if (p.getZ() > 92 && p.getZ() < 137 && p.getX() >= uw - 3 && p.getX() <= ue + 3) continue;
                assertEquals(e.getValue(), l.getBlockState(p), "changed at " + p + ", " + here);
            }
            // where it stood is land again: nothing left over it, no hole, no step
            for (long k : j.gone) {
                int x = (int) (k >> 32), z = (int) k, y = l.height(x, z) - 1;
                assertTrue(Math.abs(y - l.ground(x)) <= 1, "ground " + y + " for " + l.ground(x) + " at " + x + "," + z + ", " + here);
                assertTrue(l.getBlockState(new BlockPos(x, y, z)).is(Blocks.COARSE_DIRT), "no soil at " + x + "," + z + ", " + here);
            }
            assertTrue(j.gone.size() > 200, here);
            for (var e : l.blocks.entrySet()) if (e.getValue().is(Blocks.LADDER)) {
                BlockPos p = e.getKey();
                assertTrue(List.of(p.north(), p.south(), p.east(), p.west()).stream().anyMatch(q -> !l.getBlockState(q).isAir()), "a ladder on nothing at " + p + ", " + here);
            }
            assertEquals(0, j.stands.stream().filter(s -> s[0] > s[2] || s[1] > s[3]).count(), "a box inside out");
            LongOpenHashSet left = new LongOpenHashSet(a.wall()); left.addAll(b.wall()); left.removeAll(j.gone);
            for (CurtainPlan p : j.links) left.addAll(WallLines.columns(p));
            for (long k : left) { int x = (int) (k >> 32), z = (int) k; assertTrue(j.stands.stream().anyMatch(s -> x >= s[0] - 3 && x <= s[2] + 3 && z >= s[1] - 3 && z <= s[3] + 3), "wall not on record at " + x + "," + z + ", " + here); }
        }
    }

    /** The gate that led out towards the other town stays, with some wall beside it. */
    @Test void aGateBetweenThemStays() {
        Land l = new Land(0);
        WallJoin.Town a = town(l, new int[] {0, 0, 99, 99}, List.of(new int[] {49, 80, 51, 125})), b = town(l, new int[] {0, 130, 99, 229}, List.of());
        Map<BlockPos, BlockState> before = new HashMap<>(l.blocks);
        WallJoin j = WallJoin.plan(l, M, a, b, List.of());
        assertNotNull(j);
        j.build(a, b);
        for (var e : before.entrySet()) if (Math.abs(e.getKey().getX() - 50) <= 9 && e.getKey().getZ() < 118) assertEquals(e.getValue(), l.getBlockState(e.getKey()), "the gate lost " + e.getKey());
        assertTrue(j.gone.contains(WallLines.key(30, 104)) && j.gone.contains(WallLines.key(70, 104)), "the wall on both sides of it did not come down");
    }

    /** What a player put on the wall or in a tower stays, and the wall under it. */
    @Test void whatAPlayerBuiltStays() {
        Land l = new Land(0);
        WallJoin.Town a = town(l, new int[] {0, 0, 99, 99}, List.of()), b = town(l, new int[] {0, 130, 99, 229}, List.of());
        BlockPos chest = new BlockPos(35, l.height(35, 104), 104);
        l.set(chest, Blocks.CHEST.defaultBlockState());
        WallJoin j = WallJoin.plan(l, M, a, b, List.of());
        assertNotNull(j);
        BlockState under = l.getBlockState(chest.below());
        j.build(a, b);
        assertTrue(l.getBlockState(chest).is(Blocks.CHEST));
        assertEquals(under, l.getBlockState(chest.below()));
        assertFalse(j.gone.contains(WallLines.key(35, 104)));
        assertTrue(j.gone.contains(WallLines.key(70, 104)));
    }

    /** Land that lies a little higher under the wall than beside it is nobody's building: that stretch comes down like the rest. */
    @Test void aRiseUnderTheWallIsNoBuilding() {
        Land l = new Land(0);
        for (int x = 20; x < 80; x++) for (int z = 101; z <= 107; z++) for (int y = 65; y <= 66; y++) l.set(new BlockPos(x, y, z), Blocks.COARSE_DIRT.defaultBlockState());
        WallJoin.Town a = town(l, new int[] {0, 0, 99, 99}, List.of()), b = town(l, new int[] {0, 130, 99, 229}, List.of());
        WallJoin j = WallJoin.plan(l, M, a, b, List.of());
        assertNotNull(j);
        j.build(a, b);
        for (int x : new int[] {30, 45, 70}) {
            assertTrue(j.gone.contains(WallLines.key(x, 104)), "still wall at " + x + ": " + j.kept);
            assertTrue(l.height(x, 104) <= 67, "something stands at " + x);
        }
    }

    /** East and west of each other works as north and south does; too far apart, on top of each other, or with a building where a link must go, they stay two. */
    @Test void onlyWhereItMakesSense() {
        Land l = new Land(0);
        WallJoin.Town a = town(l, new int[] {0, 0, 99, 99}, List.of());
        assertNotNull(WallJoin.plan(l, M, a, town(l, new int[] {130, 10, 229, 109}, List.of()), List.of()));
        assertNull(WallJoin.plan(l, M, a, town(l, new int[] {0, -240, 99, -141}, List.of()), List.of()), "far apart");
        assertNull(WallJoin.plan(l, M, a, town(l, new int[] {80, 130, 179, 229}, List.of()), List.of()), "corner to corner");
        Land k = new Land(0);
        WallJoin.Town c = town(k, new int[] {0, 0, 99, 99}, List.of()), d = town(k, new int[] {0, 130, 99, 229}, List.of());
        assertNull(WallJoin.plan(k, M, c, d, List.of(new int[] {-10, 110, 40, 118})), "a house where the link must go");
    }
}
