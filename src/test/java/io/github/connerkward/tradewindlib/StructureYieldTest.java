// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

/** MM-D636: a fort, lair or dungeon wins a physical conflict with a town (gen11: pack:wide/illager_fort x -992..-967, z 1296..1323 inside rugged_mine x -1084..-977). */
class StructureYieldTest {
    @Test void fortsLairsAndDungeonsWinTownsAndOwnStructuresDoNot() {
        assertTrue(StructureYield.wins(false, "pack:wide/illager_fort"));
        assertTrue(StructureYield.wins(false, "legendary_monsters:cloudy_temple"));
        assertTrue(StructureYield.wins(false, "betterdungeons:zombie_dungeon"));
        assertFalse(StructureYield.wins(true, "minecraft:village_plains"), "a village yields to nothing but is not a winner");
        assertFalse(StructureYield.wins(true, "tradewind_cliff_villages:rugged_mine"));
        assertFalse(StructureYield.wins(false, "tradewind_canal_villages:abridged_bridge"), "our own sited structures are not winners");
    }

    @Test void townBlocksInsideAFortPieceAreSkipped() {
        var fort = List.of(new BoundingBox(-993, 100, 1295, -966, 118, 1324));   // the fort piece + margin 1
        assertTrue(StructureYield.inside(fort, new BlockPos(-980, 110, 1310)));
        assertFalse(StructureYield.inside(fort, new BlockPos(-1000, 110, 1310)), "beside the fort the town builds as planned");
        assertFalse(StructureYield.inside(fort, new BlockPos(-980, 140, 1310)), "above it too");
    }
}
