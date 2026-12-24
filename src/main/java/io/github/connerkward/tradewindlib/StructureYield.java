// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

import java.util.ArrayList;
import java.util.List;

/**
 * "The fort / lair / dungeon wins" (Conner, MM-D636 Q325): a town may share ground with a fort, lair or dungeon; where they physically conflict
 * (pads, terraforming, cut or floating pieces) the other structure keeps its placement and the town's blocks yield around it. A town piece asks
 * {@link #winners} for the boxes of every other structure's pieces in its chunk and skips every block inside one ({@link #inside}). Winners are all
 * structures that are not villages (#minecraft:village, which holds our mining towns since MM-D624) and not one of our own sited structures
 * (ids {@code tradewind_*}: canal towns, bridges, ports). Order of generation does not matter: the town skips the box whether the fort's piece
 * has been placed yet or not.
 */
public final class StructureYield {
    private StructureYield() {}

    /** Boxes of the pieces of every winning start that references this chunk and meets {@code cb}, grown by {@code margin} blocks. */
    public static List<BoundingBox> winners(WorldGenLevel level, StructureManager sm, ChunkPos cp, BoundingBox cb, int margin) {
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<BoundingBox> out = new ArrayList<>();
        for (var start : sm.startsForStructure(cp, st -> wins(reg.wrapAsHolder(st).is(StructureTags.VILLAGE), reg.getKey(st) == null ? "" : reg.getKey(st).toString()))) {
            if (!start.isValid()) continue;
            for (StructurePiece p : start.getPieces()) {
                BoundingBox b = p.getBoundingBox();
                if (b.intersects(cb)) out.add(new BoundingBox(b.minX() - margin, b.minY() - margin, b.minZ() - margin, b.maxX() + margin, b.maxY() + margin, b.maxZ() + margin));
            }
        }
        return out;
    }

    /** Pure: does a structure with this id keep its placement against a town? */
    public static boolean wins(boolean isVillage, String id) {
        return !isVillage && !id.startsWith("tradewind_");
    }

    public static boolean inside(List<BoundingBox> boxes, BlockPos p) {
        for (BoundingBox b : boxes) if (b.isInside(p)) return true;
        return false;
    }
}
