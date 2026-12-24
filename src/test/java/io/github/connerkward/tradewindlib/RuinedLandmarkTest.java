package io.github.connerkward.tradewindlib;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** MM-640: where a razed village's ruined landmark stands. */
class RuinedLandmarkTest {
    static final BoundingBox TOWN = new BoundingBox(-40, 60, -40, 40, 80, 40);
    static final ChunkPos START = new ChunkPos(0, 0);

    /** Two streets that cross, a house on each side of every 14 blocks. */
    static List<BoundingBox> village() {
        List<BoundingBox> l = new ArrayList<>(List.of(new BoundingBox(-40, 63, -1, 40, 63, 1), new BoundingBox(-1, 63, -40, 1, 63, 40)));
        for (int a = -36; a <= 30; a += 14) if (Math.abs(a) > 5) for (int s : new int[]{-10, 3}) l.add(new BoundingBox(a, 60, s, a + 7, 72, s + 7));
        return l;
    }

    static BoundingBox box(RuinedLandmark.Spot s, int sx, int sz) {
        boolean t = s.rot() == Rotation.CLOCKWISE_90 || s.rot() == Rotation.COUNTERCLOCKWISE_90;
        return new BoundingBox(s.x(), s.y(), s.z(), s.x() + (t ? sz : sx) - 1, s.y() + 20, s.z() + (t ? sx : sz) - 1);
    }

    @Test void itStandsClearOfEveryHouseAndStreet() {
        for (int[] size : new int[][]{{24, 13}, {11, 11}, {19, 17}}) {
            var s = RuinedLandmark.find(size[0], size[1], TOWN, village(), (x, z) -> 64, (x, z) -> 64, START);
            assertNotNull(s);
            BoundingBox b = box(s, size[0], size[1]);
            for (BoundingBox h : village()) assertFalse(h.intersects(b.minX() - 1, b.minZ() - 1, b.maxX() + 1, b.maxZ() + 1), b + " in " + h);
            assertEquals(63, s.y(), "the floor lies in the ground");
            assertTrue(Math.abs(b.getCenter().getX()) < 40 && Math.abs(b.getCenter().getZ()) < 40, "among the houses: " + b);
        }
    }

    @Test void notInWaterOnASlopeOrOutOfReach() {
        assertNull(RuinedLandmark.find(11, 11, TOWN, List.of(), (x, z) -> 63, (x, z) -> 58, START), "water");
        assertNull(RuinedLandmark.find(11, 11, TOWN, List.of(), (x, z) -> x, (x, z) -> x, START), "slope");
        assertNull(RuinedLandmark.find(11, 11, TOWN, List.of(), (x, z) -> 64, (x, z) -> 64, new ChunkPos(30, 0)), "past the reach of the start chunk");
        assertNull(RuinedLandmark.find(11, 11, TOWN, List.of(TOWN.inflatedBy(40)), (x, z) -> 64, (x, z) -> 64, START), "no room");
    }

    @Test void theDoorLooksToTheMiddle() {
        for (int[] d : new int[][]{{-9, 2}, {9, 2}, {2, 9}, {2, -9}}) {
            // the door is on the west side of the template: where does west point after the turn?
            var w = RuinedLandmark.facing(d[0], d[1]).rotate(net.minecraft.core.Direction.WEST);
            assertTrue(w.getStepX() * d[0] + w.getStepZ() * d[1] > 0, d[0] + "," + d[1] + " -> " + w);
        }
    }

    @Test void theModThatHasTheBuildingsPicksOne() {
        assertNull(RazedTowns.landmark("plains", 1));
        try {
            RazedTowns.registerLandmarks((style, seed) -> style + seed);
            assertEquals("plains1", RazedTowns.landmark("plains", 1));
        } finally { RazedTowns.registerLandmarks(null); }
    }
}
