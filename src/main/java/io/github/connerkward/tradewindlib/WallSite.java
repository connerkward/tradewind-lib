package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Where {@link Curtain} puts a wall: a running world, or a village piece that is generated chunk by chunk. A piece calls {@link Curtain#build} once per chunk with a site that
 * writes only inside that chunk; every block of the wall is decided from its own column and the plan, so the passes add up to the same wall ({@code WallSiteTest}).
 */
interface WallSite {
    /** The block there. Where {@link #has} is false a site must not look (world generation crashes on it) but answer any solid block: nothing is written there in this pass. */
    BlockState getBlockState(BlockPos p);
    /** Writes the block, or nothing where this pass must not write. */
    void set(BlockPos p, BlockState s);
    /** The first free height over the top block of a column. */
    int height(int x, int z);
    int minY();
    /** May this column be read? */
    boolean has(int x, int z);

    /** A gatehouse, middle of the wall at (cx, cz), road at height F, outwards (nx, nz). */
    interface Gatehouse { void build(int cx, int F, int cz, int nx, int nz); }

    static WallSite of(ServerLevel level) {
        return new WallSite() {
            @Override public BlockState getBlockState(BlockPos p) { return level.getBlockState(p); }
            @Override public void set(BlockPos p, BlockState s) { level.setBlock(p, s, 2); }
            @Override public int height(int x, int z) { return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); }
            @Override public int minY() { return level.getMinBuildHeight(); }
            @Override public boolean has(int x, int z) { return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null; }
        };
    }
}
