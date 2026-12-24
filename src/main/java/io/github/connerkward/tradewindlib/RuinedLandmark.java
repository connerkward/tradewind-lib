package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/**
 * A landmark building of a razed village, as a ruin (MM-640): the template already has a ruin's shape, so that its outline still says what it was, and only its
 * blocks are aged here ({@link RuinProcessor#weather}). Which template is up to the mod that registered ({@link RazedTowns#registerLandmarks}); where it stands is
 * decided here: on dry, near level ground between or beside the houses, as near the middle of the village as there is room, its door (template side x = 0) towards it.
 * Template layer 0 is the floor and lies in the ground.
 */
public final class RuinedLandmark extends TemplateStructurePiece implements AddonPiece {
    /** clear blocks to the next piece, how far outside the village it may stand, grid of the spots tried, most height difference, most spots whose ground is looked at */
    static final int GAP = 2, BESIDE = 14, STEP = 4, RELIEF = 4, TRIES = 40;

    RuinedLandmark(StructureTemplateManager tm, ResourceLocation id, Rotation rot, BlockPos origin) {
        super(TradewindLib.RUINED_LANDMARK.get(), 0, tm, id, id.toString(), settings(rot, origin), origin);
    }

    RuinedLandmark(StructurePieceSerializationContext ctx, CompoundTag t) {
        super(TradewindLib.RUINED_LANDMARK.get(), t, ctx.structureTemplateManager(),
                id -> settings(Rotation.valueOf(t.getString("Rot")), new BlockPos(t.getInt("TPX"), t.getInt("TPY"), t.getInt("TPZ"))));
    }

    private static StructurePlaceSettings settings(Rotation rot, BlockPos origin) {
        return new StructurePlaceSettings().setRotation(rot).addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK).addProcessor(RuinProcessor.weathering(origin.asLong()));
    }

    /** A place: min corner, floor layer, and the way the building is turned. */
    record Spot(int x, int y, int z, Rotation rot) {}

    /** The door's side is x = 0 of the template: turned so that it looks from (x, z) to the village's middle. */
    static Rotation facing(int dx, int dz) {
        if (Math.abs(dx) >= Math.abs(dz)) return dx <= 0 ? Rotation.NONE : Rotation.CLOCKWISE_180;
        return dz <= 0 ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90;
    }

    /** The best spot for a building of {@code sx} x {@code sz}, or null when there is no room. {@code avoid} = every piece of the village. */
    static Spot find(int sx, int sz, BoundingBox town, List<BoundingBox> avoid, IntBinaryOperator surface, IntBinaryOperator floor, ChunkPos start) {
        int cx = (town.minX() + town.maxX()) / 2, cz = (town.minZ() + town.maxZ()) / 2;
        List<int[]> spots = new ArrayList<>();
        for (int mx = town.minX() - BESIDE; mx <= town.maxX() + BESIDE; mx += STEP) for (int mz = town.minZ() - BESIDE; mz <= town.maxZ() + BESIDE; mz += STEP) {
            Rotation r = facing(cx - mx, cz - mz);
            boolean turned = r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90;
            int w = turned ? sz : sx, d = turned ? sx : sz, x = mx - w / 2, z = mz - d / 2;
            boolean free = true;
            for (int px : new int[]{x, x + w - 1}) if (Math.abs((px >> 4) - start.x) > 7) free = false;
            for (int pz : new int[]{z, z + d - 1}) if (Math.abs((pz >> 4) - start.z) > 7) free = false;
            for (BoundingBox b : avoid) if (free && b.intersects(x - GAP, z - GAP, x + w - 1 + GAP, z + d - 1 + GAP)) free = false;
            if (free) spots.add(new int[]{x, z, w, d, r.ordinal(), (mx - cx) * (mx - cx) + (mz - cz) * (mz - cz)});
        }
        spots.sort(Comparator.comparingInt(s -> s[5]));
        for (int i = 0; i < Math.min(TRIES, spots.size()); i++) {
            int[] s = spots.get(i);
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, sum = 0, n = 0;
            for (int a = 0; a <= 2 && n >= 0; a++) for (int b = 0; b <= 2; b++) {
                int x = s[0] + (s[2] - 1) * a / 2, z = s[1] + (s[3] - 1) * b / 2, y = surface.applyAsInt(x, z);
                lo = Math.min(lo, y); hi = Math.max(hi, y); sum += y; n++;
                if (hi - lo > RELIEF || y != floor.applyAsInt(x, z)) { n = -1; break; }
            }
            if (n > 0) return new Spot(s[0], Math.round((float) sum / n) - 1, s[1], Rotation.values()[s[4]]);
        }
        return null;
    }

    /** The landmark of this razed village, or null: no mod has one for it, or there is no room. */
    static RuinedLandmark of(String structure, BoundingBox town, List<BoundingBox> avoid, ChunkGenerator gen, RandomState rs, StructureTemplateManager tm,
                             long seed, ChunkPos cp, LevelHeightAccessor lha) {
        try {
            String style = Palettes.styleId(structure, null);
            String names = style == null ? null : RazedTowns.landmark(style, RazedVillages.ruinSeed(seed, cp.x, cp.z));
            if (names == null) return null;
            long began = System.nanoTime();
            Map<Long, int[]> seen = new HashMap<>();   // a column's two heights: the same for every building tried
            IntBinaryOperator surface = (x, z) -> seen.computeIfAbsent((long) x << 32 | z & 0xFFFFFFFFL, k -> new int[]{gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs),
                    gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs)})[0];
            for (String name : names.split(",")) {
                ResourceLocation id = ResourceLocation.tryParse(name);
                StructureTemplate t = id == null ? null : tm.get(id).orElse(null);
                Spot s = t == null ? null : find(t.getSize().getX(), t.getSize().getZ(), town, avoid, surface, (x, z) -> { surface.applyAsInt(x, z); return seen.get((long) x << 32 | z & 0xFFFFFFFFL)[1]; }, cp);
                if (s == null) continue;
                BoundingBox at0 = t.getBoundingBox(new StructurePlaceSettings().setRotation(s.rot()), BlockPos.ZERO);
                BlockPos origin = new BlockPos(s.x() - at0.minX(), s.y() - at0.minY(), s.z() - at0.minZ());
                TradewindLib.LOGGER.info("ruined landmark {} at {} {} {} ({} ms)", id, s.x(), s.y(), s.z(), (System.nanoTime() - began) / 1000000);
                return new RuinedLandmark(tm, id, s.rot(), origin);
            }
            TradewindLib.LOGGER.info("no room for {} in the razed village at {} ({} ms)", names, town.getCenter(), (System.nanoTime() - began) / 1000000);
            return null;
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("ruined landmark skipped: {}", e.toString());
            return null;
        }
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        super.addAdditionalSaveData(ctx, t);
        t.putString("Rot", placeSettings.getRotation().name());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox chunkBox, ChunkPos cp, BlockPos pivot) {
        super.postProcess(level, sm, gen, random, chunkBox, cp, pivot);
        // earth under the floor where the ground falls away
        BoundingBox b = getBoundingBox();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = Math.max(b.minX(), chunkBox.minX()); x <= Math.min(b.maxX(), chunkBox.maxX()); x++) for (int z = Math.max(b.minZ(), chunkBox.minZ()); z <= Math.min(b.maxZ(), chunkBox.maxZ()); z++) {
            if (!RuinGrowth.bearing(level.getBlockState(m.set(x, b.minY(), z)))) continue;
            for (int y = b.minY() - 1; y > b.minY() - 9 && y > level.getMinBuildHeight(); y--) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (RuinGrowth.bearing(s)) break;
                level.setBlock(m, Blocks.DIRT.defaultBlockState(), 2);
            }
        }
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox box) {}
}
