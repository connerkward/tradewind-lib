package io.github.connerkward.tradewindlib;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** MM-401: where the illagers' camp beside a dead town may stand. */
class IllagerHoldTest {
    static final BoundingBox TOWN = new BoundingBox(-30, 60, -20, 30, 80, 20);
    static final ChunkPos START = new ChunkPos(0, 0);

    @Test void theRowStandsOutsideTheTownAndItsTentsDoNotOverlap() {
        for (int side = 0; side < 4; side++) {
            int[][] row = IllagerHold.row(TOWN, side);
            for (int i = 0; i < row.length; i++) {
                assertFalse(TOWN.intersects(row[i][0] - 4, row[i][1] - 4, row[i][0] + IllagerHold.TENT + 1, row[i][1] + IllagerHold.TENT + 1), "side " + side);
                for (int j = 0; j < i; j++) assertTrue(Math.max(Math.abs(row[i][0] - row[j][0]), Math.abs(row[i][1] - row[j][1])) > IllagerHold.TENT);
            }
            assertTrue(IllagerHold.fits(row, (x, z) -> 70, (x, z) -> 70, List.of(TOWN), START));
        }
    }

    @Test void noCampInWaterOnASlopeInTheWayOrOutOfReach() {
        int[][] row = IllagerHold.row(TOWN, 0);
        assertFalse(IllagerHold.fits(row, (x, z) -> 63, (x, z) -> 58, List.of(), START), "water");
        assertFalse(IllagerHold.fits(row, (x, z) -> x, (x, z) -> x, List.of(), START), "slope");
        assertFalse(IllagerHold.fits(row, (x, z) -> 70, (x, z) -> 70, List.of(new BoundingBox(row[1][0], 60, row[1][1], row[1][0] + 3, 70, row[1][1] + 3)), START), "building");
        assertFalse(IllagerHold.fits(row, (x, z) -> 70, (x, z) -> 70, List.of(), new ChunkPos(-7, 0)), "past the reach of the start chunk");
    }
}
