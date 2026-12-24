package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * Illagers hold a dead town (MM-401): they razed it, or moved into one that was already empty. A share of razed villages and abandoned towns
 * ({@code razedVillageCampChance}) gets a tent camp beside it and a garrison: some in the camp, some posted in the ruins. The rest stay empty.
 */
public final class IllagerHold {
    private IllagerHold() {}

    private static final String[] TENTS = {"minecraft:pillager_outpost/feature_tent1", "minecraft:pillager_outpost/feature_tent2", "minecraft:pillager_outpost/feature_targets"};
    /** gap between the town's box and the camp, footprint of one camp piece, spacing of the row, most height difference over the camp */
    static final int GAP = 8, TENT = 6, STEP = 7, RELIEF = 4;
    /** posted in the ruins: spots in shares of the town's box */
    private static final double[][] POSTS = {{0.5, 0.5}, {0.3, 0.6}, {0.7, 0.35}};

    /** min corners {x, z} of the camp's pieces on this side of the town: a row along the edge */
    static int[][] row(BoundingBox town, int side) {
        int[][] out = new int[TENTS.length][];
        for (int i = 0; i < out.length; i++) {
            int along = (i - 1) * STEP - TENT / 2;
            int cx = (town.minX() + town.maxX()) / 2, cz = (town.minZ() + town.maxZ()) / 2;
            out[i] = switch (side) {
                case 0 -> new int[]{town.maxX() + GAP, cz + along};
                case 1 -> new int[]{town.minX() - GAP - TENT, cz + along};
                case 2 -> new int[]{cx + along, town.maxZ() + GAP};
                default -> new int[]{cx + along, town.minZ() - GAP - TENT};
            };
        }
        return out;
    }

    /** Dry, near level, in reach of the start chunk and clear of {@code avoid}? */
    static boolean fits(int[][] row, IntBinaryOperator surface, IntBinaryOperator floor, List<BoundingBox> avoid, ChunkPos start) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int[] t : row) {
            for (int[] c : new int[][]{{0, 0}, {TENT, 0}, {0, TENT}, {TENT, TENT}}) {
                int x = t[0] + c[0], z = t[1] + c[1];
                if (Math.abs((x >> 4) - start.x) > 7 || Math.abs((z >> 4) - start.z) > 7) return false;
                int y = surface.applyAsInt(x, z);
                if (y != floor.applyAsInt(x, z)) return false;
                lo = Math.min(lo, y); hi = Math.max(hi, y);
            }
            for (BoundingBox b : avoid) if (b.intersects(t[0] - 1, t[1] - 1, t[0] + TENT + 1, t[1] + TENT + 1)) return false;
        }
        return hi - lo <= RELIEF;
    }

    /**
     * Pieces to add to a dead town's start, after its own; empty when nobody took this one. {@code town} = the part of the town the camp stands
     * beside, {@code avoid} = boxes the camp keeps out of.
     */
    public static List<StructurePiece> pieces(BoundingBox town, List<BoundingBox> avoid, ChunkGenerator gen, RandomState rs, StructureTemplateManager tm,
                                              long seed, ChunkPos cp, LevelHeightAccessor lha) {
        List<StructurePiece> out = new ArrayList<>();
        if (!RazedVillages.camp(seed, cp.x, cp.z, RazedTowns.settings().camp())) return out;
        IntBinaryOperator surface = (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs);
        IntBinaryOperator floor = (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs);
        int first = RazedVillages.campSide(seed, cp.x, cp.z);
        for (int s = 0; s < 4; s++) {
            int[][] row = row(town, first + s & 3);
            if (!fits(row, surface, floor, avoid, cp)) continue;
            for (int i = 0; i < TENTS.length; i++) {
                int x = row[i][0], z = row[i][1], y = surface.applyAsInt(x + TENT / 2, z + TENT / 2);
                BlockPos pos = new BlockPos(x, y, z);
                try {
                    var el = SinglePoolElement.single(TENTS[i]).apply(StructureTemplatePool.Projection.RIGID);
                    out.add(new PoolElementStructurePiece(tm, el, pos, 1, Rotation.NONE, el.getBoundingBox(tm, pos, Rotation.NONE), LiquidSettings.IGNORE_WATERLOGGING));
                } catch (RuntimeException e) {
                    TradewindLib.LOGGER.warn("illager camp piece {} skipped: {}", TENTS[i], e.toString());
                }
                // in front of the tent, on the side away from its neighbours
                boolean alongZ = (first + s & 3) < 2;
                int px = alongZ ? x - 2 : x + TENT / 2, pz = alongZ ? z + TENT / 2 : z - 2;
                out.add(new GarrisonPiece(new BlockPos(px, surface.applyAsInt(px, pz), pz), i == 1 ? GarrisonPiece.VINDICATOR : GarrisonPiece.PILLAGER));
            }
            break;
        }
        for (int i = 0; i < POSTS.length; i++) {
            int x = town.minX() + (int) (town.getXSpan() * POSTS[i][0]), z = town.minZ() + (int) (town.getZSpan() * POSTS[i][1]);
            out.add(new GarrisonPiece(new BlockPos(x, surface.applyAsInt(x, z), z), i == 0 ? GarrisonPiece.VINDICATOR : GarrisonPiece.PILLAGER));
        }
        TradewindLib.LOGGER.info("illagers hold the dead town at {}: {} pieces", town.getCenter(), out.size());
        return out;
    }
}
