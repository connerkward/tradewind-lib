// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/**
 * Keep-blend height model (MM-D561 Q276 B): the ground a NEW chunk next to kept (older-world) chunks really gets. Vanilla's
 * {@code net.minecraft.world.level.levelgen.blending.Blender} pulls new terrain toward the old chunks' heights within 7 chunks of them, and
 * {@code ChunkGenerator.getBaseHeight} does not see it: a port town planned from the generator's heights beside a kept sea stood in that sea
 * (port-sites test town 1416,119). This mirrors {@code Blender.blendOffsetAndFactor} in height space:
 * <ul>
 * <li>old heights: Blender's {@code BlendingData} samples, every 4 blocks along each kept chunk's sides that face new chunks (corners as Blender adds
 *     them), ground height there (here: the keep table's ocean floor top, {@link KeepGround#floor} - 1; Blender takes the topmost of its
 *     SURFACE_BLOCKS, the same block under water for sand, gravel, dirt, stone);</li>
 * <li>old = inverse-distance^4 mean of the samples within {@link #RANGE_CELLS} quart cells (4-block cells) of the column's cell;</li>
 * <li>alpha = smoothstep(nearest sample distance / (RANGE_CELLS + 1)); predicted = alpha * generator + (1 - alpha) * old.</li>
 * </ul>
 * Blender interpolates the terrain's offset, not its height; at these heights the offset is close to linear in the height, so the lerp is done on
 * heights (calibration against gen8: docs/experiments/2026-12-17-keep-blend.md, tools/world-keep/blend_calibrate.py). Pure apart from the cache.
 */
public final class KeepBlend {
    private KeepBlend() {}

    /** Blender.HEIGHT_BLENDING_RANGE_CELLS (QuartPos.fromSection(7) - 1). */
    public static final int RANGE_CELLS = 27;
    /** Chunks round a column searched for kept chunks (Blender.HEIGHT_BLENDING_RANGE_CHUNKS). */
    public static final int RANGE_CHUNKS = 7;

    private static final Map<KeepGround, Map<Long, double[]>> CELLS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final Map<KeepGround, Map<Long, int[]>> SAMPLES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Predicted ground top (y of the topmost solid block) of block column (x, z) of a NEW chunk whose generator ground top is {@code generator}.
     * Inside a kept chunk: the kept ground. With no kept chunk within {@link #RANGE_CHUNKS}: {@code generator}. No Tectonic noise.
     */
    public static double ground(KeepGround g, int x, int z, int generator) { return ground(g, null, x, z, generator); }

    /**
     * As {@link #ground(KeepGround, int, int, int)} with Tectonic's blend-alpha noise ({@link #noise}; null = plain Blender alpha). The router works
     * on 4-block cells: the offset is evaluated at each cell corner and the terrain interpolated between the four corners, so the prediction is the
     * bilinear mix of the four corners' (alpha, old height) pairs.
     */
    public static double ground(KeepGround g, NormalNoise noise, int x, int z, int generator) {
        if (g == null || g.size() == 0) return generator;
        int cx = x >> 4, cz = z >> 4;
        if (g.isKept(cx, cz)) return g.floor(x, z) - 1;
        int qx = x >> 2, qz = z >> 2;
        double tx = (x & 3) / 4.0, tz = (z & 3) / 4.0, out = 0;
        for (int ia = 0; ia <= 1; ia++)
            for (int ib = 0; ib <= 1; ib++) {
                double w = (ia == 1 ? tx : 1 - tx) * (ib == 1 ? tz : 1 - tz);
                if (w == 0) continue;
                out += w * corner(g, noise, qx + ia, qz + ib, generator);
            }
        return out;
    }

    /** Predicted ground at the origin of quart cell (qx, qz), from the old samples within range. */
    static double corner(KeepGround g, NormalNoise noise, int qx, int qz, int generator) {
        double[] od = oldAndDistance(g, qx, qz);
        if (od[1] == Double.POSITIVE_INFINITY) return generator;
        if (od[1] == 0) return od[0];
        double a = alpha(blenderAlpha(od[1]), noise, qx * 4, qz * 4);
        return a * generator + (1 - a) * od[0];
    }

    /** Inverse-distance^4 mean of the old samples within {@link #RANGE_CELLS} of quart cell (qx, qz), and the nearest sample's distance (cells); cached. */
    static double[] oldAndDistance(KeepGround g, int qx, int qz) {
        Map<Long, double[]> cache = CELLS.computeIfAbsent(g, k -> new ConcurrentHashMap<>());
        if (cache.size() > 400_000) cache.clear();
        return cache.computeIfAbsent(((long) qx << 32) ^ (qz & 0xFFFFFFFFL), k -> {
            int cx = qx >> 2, cz = qz >> 2;
            double num = 0, den = 0, dmin = Double.POSITIVE_INFINITY;
            for (int kx = cx - RANGE_CHUNKS; kx <= cx + RANGE_CHUNKS; kx++)
                for (int kz = cz - RANGE_CHUNKS; kz <= cz + RANGE_CHUNKS; kz++) {
                    if (!g.isKept(kx, kz)) continue;
                    int[] s = samples(g, kx, kz);
                    for (int i = 0; i + 2 < s.length; i += 3) {
                        double d = Math.hypot(qx - s[i], qz - s[i + 1]);
                        if (d > RANGE_CELLS) continue;
                        if (d == 0) return new double[]{s[i + 2], 0};
                        dmin = Math.min(dmin, d);
                        double wt = 1.0 / (d * d * d * d);
                        num += s[i + 2] * wt; den += wt;
                    }
                }
            return dmin == Double.POSITIVE_INFINITY ? new double[]{0, dmin} : new double[]{num / den, dmin};
        });
    }

    /** MM-D585: blocks a predicted ground must clear sea level by before a town may count on it (the model's residual is 1-2 blocks near the shore). */
    public static final int MARGIN = 2;
    /** Height the planner reads for a column the prediction cannot call: a wall, so neither land pads nor water berths are planned on it. */
    public static final int UNSURE_RISE = 11;

    /**
     * MM-D585: the ground a planner may act on for a BLENDED column. Ground below {@code sea - 1} is water. A prediction must be {@link #MARGIN}
     * blocks clear of that line (water: at most sea - 1 - MARGIN - 1; land: at least sea - 1 + MARGIN) or the column is unsure and reads as a cliff
     * ({@code sea + UNSURE_RISE}), so neither land pads nor water berths are planned on it. Sea 63: water 59 and below, land 64 and above.
     */
    public static int withMargin(int predicted, int sea) {
        if (predicted <= sea - 2 - MARGIN || predicted >= sea - 1 + MARGIN) return predicted;
        return sea + UNSURE_RISE;
    }

    /** Pure: Blender's weight without Tectonic's noise. {@code dmin} = nearest old sample in quart cells. */
    public static double mix(double generator, double old, double dmin) {
        double alpha = blenderAlpha(dmin);
        return alpha * generator + (1 - alpha) * old;
    }

    /** Vanilla Blender's alpha: smoothstep(nearest old sample in quart cells / (RANGE_CELLS + 1)). */
    public static double blenderAlpha(double dmin) {
        double t = Math.max(0, Math.min(1, dmin / (RANGE_CELLS + 1)));
        return 3 * t * t - 2 * t * t * t;
    }

    /** Tectonic's {@code tectonic:blend_alpha} noise as the world generates it: the router's own noise when it has one (null when Tectonic is absent). */
    public static final String NOISE_NAME = "tectonic:blend_alpha";

    /** The same noise from the world seed alone (RandomState: Xoroshiro forkPositional, fromHashOf the noise name): firstOctave -6, amplitudes 1, 2, 1.4, 0. */
    public static NormalNoise noise(long seed) {
        return NormalNoise.create(new XoroshiroRandomSource(seed).forkPositional().fromHashOf(NOISE_NAME), -6, 1.0, 2.0, 1.4, 0.0);
    }

    /** Tectonic's spline of the blend alpha (data tectonic:density_function/blend_alpha): 0 at 0 and 1, 0.7 at 0.5, Hermite slopes 0 / 1 / -1 / 0. */
    static double noiseGain(double a) {
        double x0, x1, v0, v1, m0, m1;
        if (a < 0.5) { x0 = 0; x1 = 0.5; v0 = 0; v1 = 0.7; m0 = 0; m1 = 1; } else { x0 = 0.5; x1 = 1; v0 = 0.7; v1 = 0; m0 = -1; m1 = 0; }
        double dx = x1 - x0, t = (a - x0) / dx;
        double b0 = m0 * dx - (v1 - v0), b1 = -m1 * dx + (v1 - v0);
        double lerp = v0 + t * (v1 - v0);
        return lerp + t * (1 - t) * (b0 + t * (b1 - b0));
    }

    /**
     * The alpha Tectonic really uses at block column (x, z): clamp(alpha + spline(alpha) * noise(x * 0.4, z * 0.4), 0, 1), sampled at the 4-block
     * cell's origin (the router flat-caches it per quart). {@code noise} null: the plain Blender alpha.
     */
    public static double alpha(double blenderAlpha, NormalNoise noise, int x, int z) {
        if (noise == null) return blenderAlpha;
        double n = noise.getValue((x >> 2 << 2) * 0.4, 0, (z >> 2 << 2) * 0.4);
        return Math.max(0, Math.min(1, blenderAlpha + noiseGain(blenderAlpha) * n));
    }

    /** Predicted ground with Tectonic's noisy alpha. */
    public static double mix(double generator, double old, double dmin, NormalNoise noise, int x, int z) {
        double a = alpha(blenderAlpha(dmin), noise, x, z);
        return a * generator + (1 - a) * old;
    }

    /** Blender's BlendingData height samples of kept chunk (cx, cz): quart x, quart z, ground top triples. */
    static int[] samples(KeepGround g, int cx, int cz) {
        return SAMPLES.computeIfAbsent(g, k -> new ConcurrentHashMap<>()).computeIfAbsent(KeepGround.key(cx, cz), k -> compute(g, cx, cz));
    }

    /** Pure (reads only the table): BlendingData.calculateData's columns for the sides of (cx, cz) that face new (not kept) chunks. */
    static int[] compute(KeepGround g, int cx, int cz) {
        java.util.function.BiPredicate<Integer, Integer> fresh = (dx, dz) -> !g.isKept(cx + dx, cz + dz);
        List<int[]> pts = new ArrayList<>();   // quart offset a, b and block offset bx, bz
        if (fresh.test(0, -1) || fresh.test(-1, 0) || fresh.test(-1, -1)) pts.add(new int[]{0, 0, 0, 0});
        if (fresh.test(0, -1)) for (int i = 1; i < 4; i++) pts.add(new int[]{i, 0, 4 * i, 0});
        if (fresh.test(-1, 0)) for (int j = 1; j < 4; j++) pts.add(new int[]{0, j, 0, 4 * j});
        if (fresh.test(1, 0)) for (int k = 1; k < 4; k++) pts.add(new int[]{4, k, 15, 4 * k});
        if (fresh.test(0, 1)) for (int l = 0; l < 4; l++) pts.add(new int[]{l, 4, 4 * l, 15});
        if (fresh.test(1, 0) && fresh.test(1, -1)) pts.add(new int[]{4, 0, 15, 0});
        if (fresh.test(1, 0) && fresh.test(0, 1) && fresh.test(1, 1)) pts.add(new int[]{4, 4, 15, 15});
        int[] out = new int[pts.size() * 3];
        for (int i = 0; i < pts.size(); i++) {
            int[] p = pts.get(i);
            out[i * 3] = cx * 4 + p[0];
            out[i * 3 + 1] = cz * 4 + p[1];
            out[i * 3 + 2] = g.floor(cx * 16 + p[2], cz * 16 + p[3]) - 1;
        }
        return out;
    }
}
