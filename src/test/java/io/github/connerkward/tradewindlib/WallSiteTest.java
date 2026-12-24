package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A wall built chunk by chunk, as a generated village does it, is block for block the wall built in one go. */
class WallSiteTest {
    @BeforeAll static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    /** A hillside in memory; one pass writes in {@code chunk} only and reads one chunk further, null = everywhere. */
    private static final class Hill implements WallSite {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        final double slope;
        int[] chunk;
        Hill(double slope) { this.slope = slope; }
        int ground(int z) { return 64 + (int) Math.floor(z * slope); }
        @Override public BlockState getBlockState(BlockPos p) {
            if (!has(p.getX(), p.getZ())) return Blocks.STONE.defaultBlockState();
            BlockState s = blocks.get(p);
            return s != null ? s : p.getY() <= ground(p.getZ()) ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        @Override public void set(BlockPos p, BlockState s) { if (chunk == null || p.getX() >> 4 == chunk[0] && p.getZ() >> 4 == chunk[1]) blocks.put(p.immutable(), s); }
        @Override public int height(int x, int z) { assertTrue(has(x, z), "read too far away"); int y = 200; while (getBlockState(new BlockPos(x, y - 1, z)).isAir()) y--; return y; }
        @Override public int minY() { return 0; }
        @Override public boolean has(int x, int z) { return chunk == null || Math.abs((x >> 4) - chunk[0]) <= 1 && Math.abs((z >> 4) - chunk[1]) <= 1; }
    }

    @Test void chunkByChunkIsTheSameWall() {
        Curtain.Mat m = Curtain.Mat.of("minecraft:village_plains");
        for (double slope : new double[] {0, 0.25, 0.5}) {
            Hill whole = new Hill(slope), parts = new Hill(slope);
            CurtainPlan p = CurtainPlan.of(List.of(new int[] {0, 0, 79, 79}), List.of(new int[] {40, 70, 42, 120}), (x, z) -> whole.ground(z));
            Curtain.build(whole, p, m, (cx, F, cz, nx, nz) -> { });
            assertTrue(p.towers.size() >= 4 && whole.blocks.size() > 3000, "a wall with towers");
            assertTrue(whole.blocks.values().stream().anyMatch(s -> s.is(Blocks.LADDER)), "a way up");
            Set<Long> chunks = new TreeSet<>();
            for (int x = -4; x <= 9; x++) for (int z = -4; z <= 9; z++) { parts.chunk = new int[] {x, z}; Curtain.build(parts, p, m, (cx, F, cz, nx, nz) -> { }); }
            for (BlockPos q : whole.blocks.keySet()) { chunks.add(net.minecraft.world.level.ChunkPos.asLong(q)); assertEquals(whole.blocks.get(q), parts.blocks.get(q), "slope " + slope + " at " + q); }
            assertEquals(whole.blocks.size(), parts.blocks.size(), "nothing more");
            assertTrue(chunks.size() > 12, "over many chunks");
        }
    }

    /** A generated village saves its wall between chunks and with the world: the wall read back is the same, block for block. */
    @Test void aSavedPlanBuildsTheSameWall() {
        Curtain.Mat m = Curtain.Mat.of("minecraft:village_plains");
        for (double slope : new double[] {0, 0.3, 0.6}) {
            Hill a = new Hill(slope), b = new Hill(slope);
            CurtainPlan p = CurtainPlan.of(List.of(new int[] {0, 0, 79, 40}, new int[] {30, 40, 79, 90}), List.of(new int[] {40, 70, 42, 140}), (x, z) -> x > 60 && z < -2 ? Integer.MIN_VALUE : a.ground(z)), q = CurtainPlan.load(p.save());
            assertEquals(p.cells, q.cells); assertEquals(p.gates, q.gates); assertArrayEquals(p.box, q.box);
            assertTrue(p.cells.stream().filter(CurtainPlan.Cell::corner).count() > 4 && p.walled() < 1, "a line with a cut corner, open at the water");
            Curtain.build(a, p, m, (cx, F, cz, nx, nz) -> { });
            Curtain.build(b, q, m, (cx, F, cz, nx, nz) -> { });
            assertEquals(a.blocks, b.blocks, "slope " + slope);
        }
    }

    /** The wall of a razed village on a hillside (MM-637): broken, with no gate left, and nothing in the air. */
    @Test void aRuinHasBreachesAndNothingHangs() {
        Curtain.Mat m = Curtain.Mat.of("minecraft:village_plains");
        for (double slope : new double[] {0, 0.25, 0.5}) for (long seed = 1; seed <= 12; seed++) {
            Hill h = new Hill(slope), full = new Hill(slope);
            CurtainPlan p = CurtainPlan.of(List.of(new int[] {0, 0, 79, 79}), List.of(new int[] {40, 70, 42, 120}), (x, z) -> h.ground(z));
            Curtain.build(full, p, m, (cx, F, cz, nx, nz) -> { });
            WallSite bare = new WallSite() {
                @Override public BlockState getBlockState(BlockPos q) { return h.getBlockState(q); }
                @Override public void set(BlockPos q, BlockState s) { if (!s.is(Blocks.LADDER) && !s.is(Blocks.LANTERN)) h.set(q, s); }
                @Override public int height(int x, int z) { return h.height(x, z); }
                @Override public int minY() { return 0; }
                @Override public boolean has(int x, int z) { return true; }
            };
            Curtain.build(bare, p, m, null);
            boolean[] way = new boolean[p.cells.size()];
            for (int i = 0; i < way.length; i++) way[i] = Curtain.ways(p)[i] != Integer.MIN_VALUE;
            assertFalse(p.gates.isEmpty());
            double[] share = WallRuin.shares(seed, p.cells.size(), true, way);
            int built = 0, stands = 0;
            for (int[] c : Curtain.left(p, share, seed)) for (int y = c[3]; y >= c[2]; y--) {
                BlockPos q = new BlockPos(c[0], y, c[1]);
                if (h.getBlockState(q).isAir()) continue;
                built++;
                if (y >= c[2] + c[4]) h.set(q, Blocks.AIR.defaultBlockState()); else stands++;
            }
            double part = stands / (double) built;
            assertTrue(part > 0.3 && part < 0.85, "stands: " + part);
            StringBuilder loose = new StringBuilder();
            for (Map.Entry<BlockPos, BlockState> e : h.blocks.entrySet()) {
                if (e.getValue().isAir()) continue;
                BlockPos q = e.getKey();
                if (h.getBlockState(q.below()).isAir() && h.getBlockState(q.north()).isAir() && h.getBlockState(q.south()).isAir() && h.getBlockState(q.east()).isAir() && h.getBlockState(q.west()).isAir()) loose.append(q.toShortString()).append(' ').append(e.getValue()).append("; ");
            }
            assertEquals("", loose.toString(), "blocks in the air, slope " + slope + " seed " + seed);
            for (CurtainPlan.Gate g : p.gates) for (int d = 0; d < 3; d++) {
                CurtainPlan.Cell c = p.cells.get(g.at());
                for (int y = 1; y <= 3; y++) assertTrue(h.getBlockState(new BlockPos(c.x() - c.nx() * d, p.ground[g.at()] + y, c.z() - c.nz() * d)).isAir(), "the way through is shut, slope " + slope + " gate " + g + " depth " + d + " height " + y);
            }
        }
    }
}
