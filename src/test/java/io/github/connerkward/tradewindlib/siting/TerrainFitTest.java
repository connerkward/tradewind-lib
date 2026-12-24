// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.siting;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** MM-D633: gen11 -1438,110,380, a Cloudy Temple seated at y 138 with the ground 18-42 blocks lower under its north half. */
class TerrainFitTest {
    static final TerrainFit.Params P = new TerrainFit.Params(4, 0.15, 8, 48, 8);

    /** The temple's nine piece boxes (gen11 region file), base y 138. */
    static final List<int[]> TEMPLE = List.of(
            new int[]{-1447, 138, 400, -1408, 176, 439}, new int[]{-1407, 138, 406, -1381, 157, 432}, new int[]{-1440, 138, 373, -1415, 165, 399},
            new int[]{-1474, 138, 407, -1448, 158, 432}, new int[]{-1440, 138, 440, -1415, 165, 466}, new int[]{-1404, 139, 433, -1391, 151, 448},
            new int[]{-1401, 138, 390, -1393, 148, 405}, new int[]{-1456, 139, 382, -1441, 151, 395}, new int[]{-1462, 138, 433, -1454, 148, 448});

    @Test void flatGroundNeedsNoMove() {
        var plan = TerrainFit.plan(TEMPLE, (x, z) -> 138, P);
        assertNotNull(plan);
        assertFalse(plan.moves());
    }

    @Test void templeOverADropIsNotLeftWhereItWasPlaced() {
        // ground 100 at z 373 rising 0.8 per block: 138 at z 420, level beyond (a plateau with a cliff face north of it)
        TerrainFit.Heights slope = (x, z) -> (int) Math.min(138, 100 + Math.max(0, z - 373) * 0.8);
        double before = TerrainFit.hang(TEMPLE, slope, 0, 0, 0, P);
        assertTrue(before > 0.3, "as placed it hangs: " + before);
        var plan = TerrainFit.plan(TEMPLE, slope, P);
        if (plan != null) {   // moved: re-measure with an independent call
            assertTrue(plan.moves());
            assertTrue(TerrainFit.hang(TEMPLE, slope, plan.dx(), plan.dy(), plan.dz(), P) <= P.maxHang());
        }
    }

    @Test void aCliffNothingFitsIsVetoed() {
        // 80 blocks of air under everything but a thin south strip, nothing within 48 blocks or 8 sunk fits
        var plan = TerrainFit.plan(TEMPLE, (x, z) -> z > 600 ? 138 : 58, P);
        assertNull(plan);
    }

    @Test void sinkingFixesAShallowSlope() {
        // the downhill third of the footprint is 10 below the base: sinking by 6 brings the gap under the tolerance of 4
        TerrainFit.Heights h = (x, z) -> z < 405 ? 128 : 138;
        assertTrue(TerrainFit.hang(TEMPLE, h, 0, 0, 0, P) > P.maxHang());
        var plan = TerrainFit.plan(TEMPLE, h, P);
        assertNotNull(plan);
        assertTrue(plan.dy() < 0 || plan.dx() != 0 || plan.dz() != 0);
        assertTrue(TerrainFit.hang(TEMPLE, h, plan.dx(), plan.dy(), plan.dz(), P) <= P.maxHang());
    }

    @Test void waterSurfaceCountsAsSupport() {
        // a lake at sea level 63: the structure on the shore with its base at 64 is seated over the water, not hanging
        assertEquals(0.0, TerrainFit.hang(List.of(new int[]{0, 64, 0, 30, 80, 30}), (x, z) -> 63, 0, 0, 0, P));
    }

    @Test void aBuriedPieceDoesNotHang() {
        // an underground part (maxY well below the ground) is ignored; the surface part sits on the ground
        assertEquals(0.0, TerrainFit.hang(List.of(new int[]{0, 20, 0, 30, 40, 30}, new int[]{0, 100, 0, 30, 110, 30}), (x, z) -> 100, 0, 0, 0, P));
    }
}
