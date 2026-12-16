package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.BridgeGen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.List;

/**
 * Restores a cleared illager bridge outpost (Q114 A): rebuilds the blown span and craters as a plain timber
 * retrofit bridge ({@link BridgeGen#restoredBridge}) and clears the road-blocking stake barricades. Called
 * reflectively by civ-layer's {@code CampService} when the outpost's captain is killed and garrison is down.
 */
public final class BridgeRestore {
    private static net.minecraft.resources.ResourceLocation id(String path) { return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TradewindLib.CANAL_NAMESPACE, path); }

    private BridgeRestore() {}

    /**
     * Rebuilds the crossing for the {@code tradewind_canal_villages:illager_bridge} start at chunk {@code (chunkX, chunkZ)}.
     * Returns {@code true} when restored (or when no valid bridge start is present); {@code false} if a required
     * chunk is not currently loaded so the caller can retry later.
     */
    public static boolean restore(ServerLevel level, int chunkX, int chunkZ) {
        if (!level.hasChunk(chunkX, chunkZ)) return false;
        Structure st = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id("illager_bridge"));
        if (st == null) return true;
        StructureStart start = level.getChunk(chunkX, chunkZ).getStartForStructure(st);
        // The gorge outpost (illager_gorge_bridge) registers as a camp too, but its crossing stays the repaired timber
        // one: no river-grid restore applies, so a cleared gorge outpost just stops raiding.
        if (start == null || !start.isValid()) return true;

        List<BridgePiece> bridges = new ArrayList<>();
        List<BridgePiece> barricades = new ArrayList<>();
        for (StructurePiece p : start.getPieces()) {
            if (!(p instanceof BridgePiece bp)) continue;
            if (bp.part.equals(BridgePiece.BRIDGE)) bridges.add(bp);
            else if (bp.part.equals(BridgePiece.BARRICADE)) barricades.add(bp);
        }
        if (bridges.isEmpty()) return true;

        for (BridgePiece bp : bridges) if (!chunksLoaded(level, bp.getBoundingBox())) return false;
        for (BridgePiece bp : barricades) if (!chunksLoaded(level, bp.getBoundingBox())) return false;

        List<BlockPos> shaped = new ArrayList<>();
        for (BridgePiece bp : bridges) applyBridgeRetrofit(level, bp, shaped);
        for (BridgePiece bp : barricades) clearBarricade(level, bp);
        BridgePiece.updateNeighbourShapes(level, shaped);
        TradewindLib.LOGGER.info("[canaltowns] restored illager bridge crossing at chunk {},{}", chunkX, chunkZ);
        return true;
    }

    private static boolean chunksLoaded(ServerLevel level, BoundingBox box) {
        int x0 = box.minX() >> 4, x1 = box.maxX() >> 4;
        int z0 = box.minZ() >> 4, z1 = box.maxZ() >> 4;
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                if (!level.hasChunk(cx, cz)) return false;
            }
        }
        return true;
    }

    private static void applyBridgeRetrofit(ServerLevel level, BridgePiece bp, List<BlockPos> shaped) {
        BridgeGen.Grid g = BridgeGen.restoredBridge(bp.top, bp.D, bp.seed, bp.wood, bp.ruin);
        int[] wr = BridgeGen.waterRange(bp.top);
        int wa = wr == null ? -1 : wr[0], wb = wr == null ? -1 : wr[1];
        g.each((x, z, y, c) -> {
            if (c.id().startsWith("$")) return;
            BlockPos p = bp.world(x, z, y);
            BlockState cur = level.getBlockState(p);
            if (c.air()) {
                boolean riverWater = y <= 0 && z >= wa && z <= wb && z < bp.top.length && bp.top[z] < y;
                BlockState target = riverWater ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                if (!cur.equals(target) && !cur.is(Blocks.BEDROCK)) {
                    level.setBlock(p, target, Block.UPDATE_ALL);
                }
                return;
            }
            BlockState st = bp.state(c);
            if (!cur.equals(st)) level.setBlock(p, st, Block.UPDATE_ALL);
            if (BridgePiece.needsShapeUpdate(st)) shaped.add(p);
            if (c.fill()) {
                for (int yy = p.getY() - 1; yy >= p.getY() - 12; yy--) {
                    BlockPos q = new BlockPos(p.getX(), yy, p.getZ());
                    BlockState bs = level.getBlockState(q);
                    if (bs.isAir() || !bs.getFluidState().isEmpty() || bs.canBeReplaced()
                            || bs.is(net.minecraft.tags.BlockTags.LEAVES) || bs.is(net.minecraft.tags.BlockTags.LOGS)) {
                        level.setBlock(q, st.getBlock() instanceof net.minecraft.world.level.block.StairBlock
                                ? Blocks.COBBLESTONE.defaultBlockState() : st, Block.UPDATE_ALL);
                    } else break;
                }
            }
        });
    }

    private static void clearBarricade(ServerLevel level, BridgePiece bp) {
        BridgeGen.Grid g = bp.grid();
        g.each((x, z, y, c) -> {
            if (y < 0 || c.air() || c.id().startsWith("$")) return;
            BlockPos p = bp.world(x, z, y);
            BlockState cur = level.getBlockState(p);
            if (!cur.isAir() && !cur.is(Blocks.BEDROCK)) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        });
    }
}
