package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;

/**
 * Player headroom (DECISIONS 2026-12-09 clearance; check: tools/rugged-villages/headroom.py): every walkable bottom stair and
 * dirt-path block inside a piece box needs 2 clear blocks above it (3 above a stair, the step it climbs onto needs 2 more).
 * Terrain the beard, the platform blend or a neighbouring feature left over a step (dirt, grass, stone, sand, gravel, leaves,
 * plants) is cut away in the step's own column. Builder blocks (planks, fences, panes, masonry) and tree logs are never touched:
 * those are the template's. Works on one chunk's columns; reads neighbours inside the worldgen region.
 */
public final class Headroom {
    private Headroom() {}

    public static boolean terrain(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.LEAVES)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CLAY) || s.is(Blocks.MUD)
                || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.COARSE_DIRT) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.SANDSTONE)
                || (s.canBeReplaced() && s.getFluidState().isEmpty() && !s.isAir());
    }

    /** @return blocks removed in chunk cp */
    public static int pass(WorldGenLevel level, ChunkPos cp, List<BoundingBox> boxes) {
        int removed = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(), n = new BlockPos.MutableBlockPos();
        for (BoundingBox b : boxes) {
            int x0 = Math.max(cp.getMinBlockX(), b.minX()), x1 = Math.min(cp.getMaxBlockX(), b.maxX());
            int z0 = Math.max(cp.getMinBlockZ(), b.minZ()), z1 = Math.min(cp.getMaxBlockZ(), b.maxZ());
            if (x0 > x1 || z0 > z1) continue;
            int y0 = Math.max(b.minY(), level.getMinBuildHeight() + 1), y1 = Math.min(b.maxY(), level.getMaxBuildHeight() - 4);
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                int need;
                if (s.is(Blocks.DIRT_PATH)) need = 2;
                else if (s.getBlock() instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM) {
                    need = 3;
                    boolean open = false;   // a buried stair (all four sides solid) is not a step
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        BlockState o = level.getBlockState(n.set(x + d.getStepX(), y, z + d.getStepZ()));
                        if (!o.isSolid()) { open = true; break; }
                    }
                    if (!open) continue;
                } else continue;
                for (int k = 1; k <= need; k++) {
                    BlockState a = level.getBlockState(m.set(x, y + k, z));
                    if (a.isAir() || !terrain(a)) continue;
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
                    removed++;
                }
            }
        }
        return removed;
    }
}
