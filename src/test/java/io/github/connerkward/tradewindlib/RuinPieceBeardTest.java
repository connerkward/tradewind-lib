// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The razed overlay's whole-village box must not reach the Beardifier (it dug straight-edged ponds into razed beard_thin villages). */
class RuinPieceBeardTest {
    @Test void theRuinPieceOptsOutOfTheBeard() {
        StructurePiece p = new RuinPiece(null, 0, 1L, 63, List.of(), List.of(), new BoundingBox(306, 61, -1000, 415, 89, -841));
        assertInstanceOf(PieceBeardifierModifier.class, p, "without the modifier the Beardifier adds the box with the village's own adaptation");
        assertEquals(TerrainAdjustment.NONE, ((PieceBeardifierModifier) p).getTerrainAdjustment());
    }
}
