package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Razed-village overlay (MM-D507 Q198 = B, shared by every village mod: MM-D538). Called from the Structure.generate mixin on every finished start: an ordinary
 * village-tagged start that wins the per-start roll is rebuilt with (1) its inhabitant pieces (villager, zombie villager, iron golem
 * templates) removed, so none are ever placed, (2) a trailing {@link RuinPiece} (the raze pass, looted chests) over
 * every remaining piece, and (3) sometimes a few vanilla pillager-outpost tents beside it.
 */
public final class RazedGen {
    private RazedGen() {}

    private static final String[] CAMP = {"minecraft:pillager_outpost/feature_tent1", "minecraft:pillager_outpost/feature_tent2", "minecraft:pillager_outpost/feature_targets"};

    public static StructureStart maybe(Structure self, StructureStart start, RegistryAccess access, ChunkGenerator gen, RandomState rs,
                                StructureTemplateManager tm, long seed, ChunkPos cp, int refs, LevelHeightAccessor lha) {
        var reg = access.registryOrThrow(Registries.STRUCTURE);
        var key = reg.getKey(self);
        if (key == null) return null;
        boolean village = reg.wrapAsHolder(self).is(StructureTags.VILLAGE);
        if (!RazedTowns.razedStart(seed, cp.x, cp.z, key.toString(), village)) return null;

        List<StructurePiece> kept = new ArrayList<>();
        List<BoundingBox> boxes = new ArrayList<>();
        int dropped = 0;
        for (StructurePiece p : start.getPieces()) {
            if (p instanceof PoolElementStructurePiece pe && RazedVillages.inhabitant(String.valueOf(pe.getElement()))) { dropped++; continue; }
            kept.add(p);
            if (!(p instanceof AddonPiece)) boxes.add(p.getBoundingBox());   // add-ons are ruins of themselves (or intact on purpose): not razed again
        }
        if (kept.isEmpty()) return null;
        if (boxes.isEmpty()) return null;
        BoundingBox all = BoundingBox.encapsulatingBoxes(boxes).orElse(start.getBoundingBox());
        int sea = gen.getSeaLevel();
        RuinPiece ruin = new RuinPiece(TradewindLib.RUIN_PIECE.get(), RuinRules.RUINED, RazedVillages.ruinSeed(seed, cp.x, cp.z), sea, boxes, List.of(), all);
        ruin.looted = true;
        // the ruin pass must run last, after the camp too (it only rewrites the village boxes, so the camp is unaffected)
        if (RazedVillages.camp(seed, cp.x, cp.z, RazedTowns.settings().camp())) camp(kept, all, gen, rs, tm, seed, cp, lha);
        kept.add(ruin);
        TradewindLib.LOGGER.info("razed village overlay: {} at {} (dropped {} inhabitant pieces)", key, all.getCenter(), dropped);
        return new StructureStart(self, cp, refs, new PiecesContainer(kept));
    }

    private static void camp(List<StructurePiece> out, BoundingBox all, ChunkGenerator gen, RandomState rs,
                             StructureTemplateManager tm, long seed, ChunkPos cp, LevelHeightAccessor lha) {
        int side = RazedVillages.campSide(seed, cp.x, cp.z);
        int step = 0;
        for (String id : CAMP) {
            var el = SinglePoolElement.single(id).apply(StructureTemplatePool.Projection.RIGID);
            int dx = side == 0 ? all.maxX() + 8 + step * 7 : side == 1 ? all.minX() - 14 - step * 7 : all.minX() + (all.getXSpan() / 2) + step * 7 - 7;
            int dz = side == 2 ? all.maxZ() + 8 : side == 3 ? all.minZ() - 14 : all.minZ() + (all.getZSpan() / 2) + step * 7 - 7;
            step++;
            int y = gen.getBaseHeight(dx, dz, Heightmap.Types.WORLD_SURFACE_WG, lha, rs);
            BlockPos pos = new BlockPos(dx, y, dz);
            try {
                BoundingBox bb = el.getBoundingBox(tm, pos, Rotation.NONE);
                out.add(new PoolElementStructurePiece(tm, el, pos, 1, Rotation.NONE, bb, LiquidSettings.IGNORE_WATERLOGGING));
            } catch (RuntimeException e) {
                TradewindLib.LOGGER.warn("razed village camp piece {} skipped: {}", id, e.toString());
            }
        }
    }
}
