package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Roads that reach a village wall (MM-407, Conner: a road that ends at a wall with no gate is wrong). Roads are painted after the structures, so the wall
 * stands before the road arrives. Every {@link #PERIOD} ticks, for the walls near a player, a column of the wall line with road surface just inside it
 * AND just outside it is a crossing; a run of at least {@link #MIN_RUN} such columns that is still closed gets a gate carved: the wall columns of the run
 * (palisade posts, or the 3-thick stone wall) are cleared from the road's level up to the wagon height, keeping the top. Wall and jambs stay as built;
 * nothing else is touched. Idempotent: an open crossing is left alone, so it also does nothing for a gate the wall was built with.
 */
public final class WallRoads {
    private WallRoads() {}

    static final int PERIOD = 600, MIN_RUN = 2, RANGE = 128;
    private static int ticks;

    public static void onTick(ServerTickEvent.Post e) {
        if (++ticks % PERIOD != 0 || !WallConfig.MASTER.get()) return;
        for (ServerLevel level : e.getServer().getAllLevels()) {
            java.util.Set<Long> done = new java.util.HashSet<>(), seen = new java.util.HashSet<>();
            for (ServerPlayer p : level.players()) {
                int pc = p.blockPosition().getX() >> 4, pz = p.blockPosition().getZ() >> 4, r = RANGE >> 4;
                for (int x = pc - r; x <= pc + r; x++) for (int z = pz - r; z <= pz + r; z++) seen.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
            }
            level.getForcedChunks().forEach(c -> seen.add(c));        // chunks a mod or an operator keeps loaded are tended too
            for (long cl : seen) {
                int x = net.minecraft.world.level.ChunkPos.getX(cl), z = net.minecraft.world.level.ChunkPos.getZ(cl);
                if (!(level.getChunkSource().getChunkNow(x, z) instanceof LevelChunk ch)) continue;
                for (StructureStart st : ch.getAllStarts().values()) {
                    if (!st.isValid() || st.getChunkPos().x != x || st.getChunkPos().z != z) continue;
                    for (StructurePiece sp : st.getPieces()) if (sp instanceof TownWallPiece w && done.add(st.getChunkPos().toLong())) {
                        try { int n = reconcile(level, w); if (n > 0) TradewindLib.LOGGER.info("village wall: {} gate(s) opened for roads at {}", n, st.getChunkPos()); }
                        catch (RuntimeException ex) { TradewindLib.LOGGER.warn("village wall road gates skipped at {}: {}", st.getChunkPos(), ex.toString()); }
                    }
                }
            }
        }
    }

    /** Runs of true of at least {@code min}: {@code {start, length}}. Pure. */
    static List<int[]> runs(boolean[] on, int min) {
        List<int[]> out = new ArrayList<>();
        int i = 0;
        while (i < on.length) {
            if (!on[i]) { i++; continue; }
            int j = i;
            while (j + 1 < on.length && on[j + 1]) j++;
            if (j - i + 1 >= min) out.add(new int[]{i, j - i + 1});
            i = j + 1;
        }
        return out;
    }

    static boolean road(BlockState s) {
        return s.is(Blocks.DIRT_PATH) || s.is(Blocks.GRAVEL) || s.is(Blocks.PACKED_MUD) || s.is(Blocks.MUD_BRICKS) || s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.SMOOTH_RED_SANDSTONE)
                || s.is(Blocks.MUD_BRICK_SLAB) || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.SMOOTH_SANDSTONE_SLAB) || s.is(Blocks.SMOOTH_RED_SANDSTONE_SLAB) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICK_SLAB);
    }

    private static boolean loaded(ServerLevel l, int x, int z) { return l.getChunkSource().getChunkNow(x >> 4, z >> 4) != null; }

    /** y of the surface block of a free column (not the wall's): the top block that is not leaves, snow layer or plant. */
    private static int top(ServerLevel l, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = l.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > l.getMinBuildHeight(); y--) {
            BlockState s = l.getBlockState(m.set(x, y, z));
            if (s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty() || s.is(BlockTags.LEAVES)) continue;
            return y;
        }
        return l.getMinBuildHeight();
    }

    /** Opens the crossings of this wall. Returns the number of gates opened. */
    static int reconcile(ServerLevel level, TownWallPiece w) {
        int uR = 0, vB = 0;
        for (int i = 0; i + 2 < w.cells.length; i += 3) { uR = Math.max(uR, w.cells[i]); vB = Math.max(vB, w.cells[i + 1]); }
        return reconcile(level, w.site.ox, w.site.oz, uR, vB, w.palisade ? 1 : 3);
    }

    /** The same for a wall given by its ring (one {@link WallApi} built: no structure start holds it). */
    static int reconcile(ServerLevel level, int ox, int oz, int uR, int vB, int thick) {
        int opened = 0;
        for (int side = 0; side < 4; side++) {
            int len = side < 2 ? uR : vB, nx = side == 2 ? -1 : side == 3 ? 1 : 0, nz = side == 0 ? -1 : side == 1 ? 1 : 0;
            boolean[] cross = new boolean[len + 1];
            int[] floor = new int[len + 1];
            BlockState[] surf = new BlockState[len + 1];
            for (int t = 3; t <= len - 3; t++) {
                int lx = side < 2 ? ox + t : ox + (side == 2 ? 0 : uR), lz = side < 2 ? oz + (side == 0 ? 0 : vB) : oz + t;
                int ix = lx - nx * 2, iz = lz - nz * 2, ex = lx + nx * (thick + 1), ez = lz + nz * (thick + 1);
                if (!loaded(level, ix, iz) || !loaded(level, ex, ez)) continue;
                int yi = top(level, ix, iz), ye = top(level, ex, ez);
                BlockState bi = level.getBlockState(new BlockPos(ix, yi, iz)), be = level.getBlockState(new BlockPos(ex, ye, ez));
                if (road(bi) && road(be) && Math.abs(yi - ye) <= 3) { cross[t] = true; floor[t] = yi; surf[t] = bi; }
            }
            for (int[] run : runs(cross, MIN_RUN)) {
                int a = run[0], n = Math.min(run[1], WagonGate.MAIN_W), a2 = a + (run[1] - n) / 2;
                boolean closed = false;
                for (int t = a2; t < a2 + n && !closed; t++) {
                    int lx = side < 2 ? ox + t : ox + (side == 2 ? 0 : uR), lz = side < 2 ? oz + (side == 0 ? 0 : vB) : oz + t;
                    BlockState s = level.getBlockState(new BlockPos(lx, floor[t] + 1, lz));
                    if (!s.isAir() && !s.canBeReplaced()) closed = true;
                }
                if (!closed) continue;
                for (int t = a2; t < a2 + n; t++) for (int d = 0; d < thick; d++) {
                    int lx = (side < 2 ? ox + t : ox + (side == 2 ? 0 : uR)) + nx * d, lz = (side < 2 ? oz + (side == 0 ? 0 : vB) : oz + t) + nz * d;
                    if (!loaded(level, lx, lz)) continue;
                    BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
                    int top = floor[t];
                    for (int y = floor[t] + 1; y <= floor[t] + 12; y++) { BlockState s = level.getBlockState(m.set(lx, y, lz)); if (s.isAir()) break; top = y; }
                    int clear = Math.min(WagonGate.MAIN_H, Math.max(2, top - floor[t] - 1));
                    for (int y = floor[t] + 1; y <= floor[t] + clear; y++) level.setBlock(m.set(lx, y, lz), Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(m.set(lx, floor[t], lz), surf[t], 3);
                }
                opened++;
            }
        }
        return opened;
    }
}
