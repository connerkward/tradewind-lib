package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** MM-402: which villages count as standing on powder snow. */
class PowderSnowTest {
    private static final List<int[]> VILLAGE = List.of(new int[]{0, 0, 20, 20}, new int[]{30, 0, 45, 20});

    @Test void noiseWindowIsTheVanillaSurfaceRuleRange() {
        assertFalse(PowderSnow.noiseIn(0.34)); assertTrue(PowderSnow.noiseIn(0.35)); assertTrue(PowderSnow.noiseIn(0.5)); assertTrue(PowderSnow.noiseIn(0.6)); assertFalse(PowderSnow.noiseIn(0.61));
    }

    @Test void cleanTerrainIsNotAffected() { assertFalse(PowderSnow.affected(VILLAGE, (x, z) -> false)); }

    @Test void powderAcrossTheFootprintIsAffected() { assertTrue(PowderSnow.affected(VILLAGE, (x, z) -> x > 10 && x < 30)); }

    @Test void aSingleStrayColumnIsNotEnough() { assertFalse(PowderSnow.affected(VILLAGE, (x, z) -> x == 8 && z == 8)); }

    @Test void powderBeyondTheMarginDoesNotCount() {
        assertFalse(PowderSnow.affected(VILLAGE, (x, z) -> x < -7 || z > 28));
        assertTrue(PowderSnow.affected(VILLAGE, (x, z) -> x < -2));
    }

    @Test void samplingStopsEarly() {
        int[] calls = {0};
        PowderSnow.hits(VILLAGE, 6, 4, 3, (x, z) -> { calls[0]++; return true; });
        assertEquals(3, calls[0]);
    }
}
