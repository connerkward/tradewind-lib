package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** One illager posted at a spot of a dead town ({@link IllagerHold}). It places no block; it stays (persistent) until someone kills it. */
public final class GarrisonPiece extends StructurePiece implements net.neoforged.neoforge.common.world.PieceBeardifierModifier, AddonPiece {
    static final int PILLAGER = 0, VINDICATOR = 1;
    /** how far from its spot it may be put to stand in the open rather than on a roof, and how far off the natural ground that may be */
    static final int SEARCH = 5, OFF_GROUND = 2;
    final int kind;

    GarrisonPiece(BlockPos at, int kind) { super(TradewindLib.GARRISON_PIECE.get(), 0, new BoundingBox(at)); this.kind = kind; }
    GarrisonPiece(CompoundTag t) { super(TradewindLib.GARRISON_PIECE.get(), t); this.kind = t.getInt("kind"); }

    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) { t.putInt("kind", kind); }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox cb, ChunkPos cp, BlockPos pivot) {
        BlockPos at = new BlockPos(boundingBox.minX(), boundingBox.minY(), boundingBox.minZ());
        if (!cb.isInside(at)) return;
        BlockPos spot = stand(level, at, cb);
        if (spot == null) return;
        Mob m = (kind == VINDICATOR ? EntityType.VINDICATOR : EntityType.PILLAGER).create(level.getLevel());
        if (m == null) return;
        m.setPersistenceRequired();
        m.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360f, 0f);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.STRUCTURE, null);
        level.addFreshEntityWithPassengers(m);
    }

    /** the nearest open spot near the natural ground, in this chunk; null = none (all water or roofs) */
    private static BlockPos stand(WorldGenLevel level, BlockPos at, BoundingBox cb) {
        BlockPos best = null;
        for (int dx = -SEARCH; dx <= SEARCH; dx++) for (int dz = -SEARCH; dz <= SEARCH; dz++) {
            int x = at.getX() + dx, z = at.getZ() + dz;
            if (x < cb.minX() || x > cb.maxX() || z < cb.minZ() || z > cb.maxZ()) continue;
            BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(p.getY() - at.getY()) > OFF_GROUND || best != null && p.distSqr(at) >= best.distSqr(at)) continue;
            if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP) && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                    && level.getFluidState(p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) best = p;
        }
        return best;
    }

    @Override public BoundingBox getBeardifierBox() { return getBoundingBox(); }
    @Override public TerrainAdjustment getTerrainAdjustment() { return TerrainAdjustment.NONE; }
    @Override public int getGroundLevelDelta() { return 0; }
}
