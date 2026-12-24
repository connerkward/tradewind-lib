package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** MM-652: no canal town's wall could be breached, because the wall was looked for unturned: on the wrong side of the town. */
class WallLinesTest {
    @Test void aTurnedOrMirroredWallIsWhereItWasBuilt() {
        int[] cells = {48, 10, 0, 48, 11, TownWallPiece.GATE, 48, 12, 0};
        for (boolean alongX : new boolean[] {true, false}) for (int sign : new int[] {1, -1}) {
            Site s = new Site(alongX, sign, 3100, -452, 62, 30, false);
            var c = WallLines.ring(s, cells, 0);
            assertEquals(2, c.size());
            assertTrue(c.contains(WallLines.key(s.x(48, 10), s.z(48, 10))) && c.contains(WallLines.key(s.x(48, 12), s.z(48, 12))), alongX + " " + sign);
        }
        assertTrue(WallLines.ring(new Site(true, -1, 3100, -452, 62, 30, false), cells, 3).contains(WallLines.key(3148, -462)));
    }

    @Test void theGateIsNoWallAlsoInAThickOne() {
        Site s = new Site(true, 1, 0, 0, 62, 0, false);
        assertFalse(WallLines.ring(s, new int[] {0, 0, 0, 1, 0, TownWallPiece.GATE, 2, 0, 0}, 3).contains(WallLines.key(1, 0)));
    }

    /** MM-686: the ring other mods ask for, to put gates where a road meets the wall, has to lie where the wall lies. */
    @Test void theRingLiesRoundTheWallHoweverItIsTurned() {
        int[] cells = {-40, 4, 0, -40, 50, 0, 36, 50, 0, 36, 4, 0};
        assertArrayEquals(new int[] {3060, -448, 76, 46, 2}, WallApi.ring(new Site(true, 1, 3100, -452, 62, 30, false), cells, 2));
        assertArrayEquals(new int[] {3060, -502, 76, 46, 2}, WallApi.ring(new Site(true, -1, 3100, -452, 62, 30, false), cells, 2));
        assertArrayEquals(new int[] {3104, -492, 46, 76, 1}, WallApi.ring(new Site(false, 1, 3100, -452, 62, 30, false), cells, 1));
        assertArrayEquals(new int[] {3050, -492, 46, 76, 1}, WallApi.ring(new Site(false, -1, 3100, -452, 62, 30, false), cells, 1));
    }
}
