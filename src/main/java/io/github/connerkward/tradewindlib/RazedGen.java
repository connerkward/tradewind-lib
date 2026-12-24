package io.github.connerkward.tradewindlib;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Razed-village overlay (MM-D507 Q198 = B, shared by every village mod: MM-D538). Called from the Structure.generate mixin on every finished start: an ordinary
 * village-tagged start that wins the per-start roll is rebuilt with (1) its inhabitant pieces (villager, zombie villager, iron golem
 * templates) removed, so none are ever placed, (2) a trailing {@link RuinPiece} (the raze pass, looted chests) over
 * every remaining piece, and (3) sometimes the illagers who hold it now ({@link IllagerHold}).
 */
public final class RazedGen {
    private RazedGen() {}

    public static StructureStart maybe(Structure self, StructureStart start, RegistryAccess access, ChunkGenerator gen, RandomState rs,
                                StructureTemplateManager tm, long seed, ChunkPos cp, int refs, LevelHeightAccessor lha) {
        var reg = access.registryOrThrow(Registries.STRUCTURE);
        var key = reg.getKey(self);
        if (key == null) return null;
        boolean village = reg.wrapAsHolder(self).is(StructureTags.VILLAGE);
        // idempotent (MM-487): the raze runs at Structure.generate RETURN and again where the start is stored; a start that already has its ruin pass is left alone
        for (StructurePiece p : start.getPieces()) if (p instanceof RuinPiece) return null;
        // MM-402: a village whose footprint would get powder snow is always ruined (no roll), unless its owner mod handles that itself (flag off: cliff-villages picks mine_abandoned)
        if (!(village && powderForced(key.toString(), start, gen, rs, lha)) && !RazedTowns.razedStart(seed, cp.x, cp.z, key.toString(), village)) return null;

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
        kept.add(ruin);
        // a ruin already: after the ruin pass, which leaves it alone (MM-640)
        List<BoundingBox> taken = new ArrayList<>(), camp = new ArrayList<>(boxes);
        for (StructurePiece p : kept) if (p instanceof TownWallPiece w) taken.addAll(w.takes()); else if (p != ruin) taken.add(p.getBoundingBox());
        RuinedLandmark mark = RuinedLandmark.of(key.toString(), all, taken, gen, rs, tm, seed, cp, lha);
        if (mark != null) { kept.add(mark); camp.add(mark.getBoundingBox()); }
        // after the ruin pass, so nobody is posted inside a wall that is about to fall (MM-401)
        kept.addAll(IllagerHold.pieces(all, camp, gen, rs, tm, seed, cp, lha));
        TradewindLib.LOGGER.info("razed village overlay: {} at {} (dropped {} inhabitant pieces)", key, all.getCenter(), dropped);
        return StartVeto.derived(start, new StructureStart(self, cp, refs, new PiecesContainer(kept)));
    }

    private static boolean powderForced(String id, StructureStart start, ChunkGenerator gen, RandomState rs, LevelHeightAccessor lha) {
        Boolean owner = RazedTowns.ownerFlag(id);
        if (owner != null && !owner) return false;
        List<int[]> boxes = new ArrayList<>();
        for (StructurePiece p : start.getPieces()) {
            if (p instanceof PoolElementStructurePiece pe && RazedVillages.inhabitant(String.valueOf(pe.getElement()))) continue;
            BoundingBox b = p.getBoundingBox();
            boxes.add(new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ()});
        }
        boolean hit = PowderSnow.affected(boxes, gen, rs, lha);
        if (hit) TradewindLib.LOGGER.info("powder snow: {} at {} would stand on powder_snow, razed (MM-402)", id, start.getBoundingBox().getCenter());
        return hit;
    }
}
