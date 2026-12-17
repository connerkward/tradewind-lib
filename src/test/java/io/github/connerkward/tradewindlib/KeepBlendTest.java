// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** MM-D561: the keep-blend height model mirrors vanilla Blender's height blending. */
class KeepBlendTest {
    static short[] fill(int v) { short[] a = new short[256]; java.util.Arrays.fill(a, (short) v); return a; }

    /** A kept sea: chunks x 0..3, z 0..3 with floor top 40 (floor 41), water to 63. */
    static KeepGround sea() {
        KeepGround g = new KeepGround();
        for (int cx = 0; cx < 4; cx++) for (int cz = 0; cz < 4; cz++) g.put(cx, cz, fill(64), fill(41), fill(63));
        return g;
    }

    @Test void weightFollowsBlenderSmoothstep() {
        assertEquals(40, KeepBlend.mix(80, 40, 0), 1e-9, "at the old chunk: the old height");
        assertEquals(80, KeepBlend.mix(80, 40, 28), 1e-9, "28 cells out: the generator's");
        assertEquals(60, KeepBlend.mix(80, 40, 14), 1e-9, "half way: smoothstep 0.5");
        assertTrue(KeepBlend.mix(80, 40, 4) < 45, "a chunk out: still mostly the old height");
    }

    @Test void newLandBesideAKeptSeaIsPulledDown() {
        KeepGround g = sea();
        double near = KeepBlend.ground(g, 64 + 8, 30, 70);    // 8 blocks east of the kept sea, generator says land at 70
        double far = KeepBlend.ground(g, 64 + 100, 30, 70);
        double out = KeepBlend.ground(g, 64 + 200, 30, 70);
        assertTrue(near < 50, "8 blocks off the kept sea: under water (" + near + ")");
        assertTrue(far > near && far < 70, "100 blocks off: partly pulled (" + far + ")");
        assertEquals(70, out, 1e-9, "beyond 7 chunks: the generator's");
        assertEquals(40, KeepBlend.ground(g, 20, 20, 70), 1e-9, "inside a kept chunk: its own ground");
    }

    @Test void samplesOnlyOnSidesFacingNewChunks() {
        KeepGround g = sea();
        assertEquals(0, KeepBlend.compute(g, 1, 1).length, "an inner kept chunk has no new neighbour");
        assertTrue(KeepBlend.compute(g, 3, 1).length > 0, "the east edge chunk faces new chunks");
    }

    @Test void tectonicNoiseGainFollowsItsSpline() {
        assertEquals(0, KeepBlend.noiseGain(0), 1e-9);
        assertEquals(0.7, KeepBlend.noiseGain(0.5), 1e-9, "the spline peaks at 0.7 half way");
        assertEquals(0, KeepBlend.noiseGain(1), 1e-9);
        assertTrue(KeepBlend.noiseGain(0.25) > 0.2 && KeepBlend.noiseGain(0.25) < 0.7 && KeepBlend.noiseGain(0.75) > 0.2, "rises then falls");
        assertEquals(KeepBlend.noiseGain(0.3), KeepBlend.noiseGain(0.3), 0);
    }

    @Test void noiseOnlyMovesTheAlphaAndStaysInZeroOne() {
        var n = KeepBlend.noise(291);
        assertEquals(0.4, KeepBlend.alpha(0.4, null, 10, 10), 1e-12, "no noise: Blender's alpha");
        boolean moved = false;
        for (int x = -400; x < 400; x += 20) {
            double a = KeepBlend.alpha(0.5, n, x, 77);
            assertTrue(a >= 0 && a <= 1);
            moved |= Math.abs(a - 0.5) > 0.05;
            assertEquals(0, KeepBlend.alpha(0, n, x, 77), 1e-12, "at the old chunk the noise has no say");
            assertEquals(1, KeepBlend.alpha(1, n, x, 77), 1e-12, "beyond 7 chunks neither");
        }
        assertTrue(moved, "mid-blend the noise shifts alpha");
    }

    @Test void cornerInterpolationIsContinuousAcrossCells() {
        KeepGround g = sea();
        var n = KeepBlend.noise(291);
        double prev = KeepBlend.ground(g, n, 64 + 40, 30, 70);
        for (int x = 64 + 41; x < 64 + 80; x++) {
            double v = KeepBlend.ground(g, n, x, 30, 70);
            assertTrue(Math.abs(v - prev) < 4, "no jumps at cell borders: " + (x - 1) + "->" + x + " " + prev + " " + v);
            prev = v;
        }
    }

    @Test void marginMakesShoreColumnsUnsure() {
        assertEquals(50, KeepBlend.withMargin(50, 63), "clear water passes");
        assertEquals(59, KeepBlend.withMargin(59, 63), "water 2 clear of the line passes");
        assertEquals(63 + KeepBlend.UNSURE_RISE, KeepBlend.withMargin(60, 63));
        assertEquals(63 + KeepBlend.UNSURE_RISE, KeepBlend.withMargin(61, 63), "just under the line: unsure");
        assertEquals(63 + KeepBlend.UNSURE_RISE, KeepBlend.withMargin(62, 63), "just over: unsure");
        assertEquals(63 + KeepBlend.UNSURE_RISE, KeepBlend.withMargin(63, 63));
        assertEquals(64, KeepBlend.withMargin(64, 63), "land 2 clear passes");
        assertEquals(70, KeepBlend.withMargin(70, 63));
    }
}
