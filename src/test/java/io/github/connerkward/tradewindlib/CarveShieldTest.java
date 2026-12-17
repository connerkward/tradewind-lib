// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class CarveShieldTest {
    // a waterfront building: x 1460..1470, y 59..73, z 1118..1126 (river-port town 87,72)
    static final List<int[]> BOX = List.of(new int[]{1460, 59, 1118, 1470, 73, 1126});

    @Test void insideAndMargin() {
        assertTrue(CarveShield.shielded(BOX, 1465, 1120, 60, 3));
        assertTrue(CarveShield.shielded(BOX, 1473, 1129, 60, 3), "corner + 3 is shielded");
        assertFalse(CarveShield.shielded(BOX, 1474, 1120, 60, 3), "4 out is carved");
        assertFalse(CarveShield.shielded(BOX, 1465, 1114, 60, 3));
    }

    @Test void buriedPieceDoesNotStopTheBed() {
        List<int[]> mine = List.of(new int[]{0, 20, 0, 40, 40, 40});
        assertFalse(CarveShield.shielded(mine, 10, 10, 56, 3), "a piece topping out at 40 does not shield a band from 56");
        assertTrue(CarveShield.shielded(mine, 10, 10, 38, 3));
    }

    @Test void noBoxesNoShield() { assertFalse(CarveShield.shielded(List.of(), 0, 0, 60, 3)); }
}
