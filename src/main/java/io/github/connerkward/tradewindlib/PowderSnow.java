package io.github.connerkward.tradewindlib;

import java.util.List;
import java.util.function.BiPredicate;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * MM-402 (Conner 2026-12-21): a village built on powdered snow should not exist, or should be ruined. Vanilla's surface rules lay powder_snow only in
 * grove and snowy_slopes where the POWDER_SNOW noise (sampled at y 0) lies in [0.35, 0.6] (SurfaceRuleData: 0.45..0.58 for the top layer, 0.35..0.6 below).
 * This evaluates that rule on the terrain's own noise, so the answer is known before any chunk is loaded or any block placed.
 */
public final class PowderSnow {
    private PowderSnow() {}

    public static final double NOISE_LO = 0.35, NOISE_HI = 0.6;
    /** Walkable margin round every piece, grid step between samples, columns that must be hit before a village counts as affected. */
    public static final int MARGIN = 6, STEP = 4, MIN_HITS = 3;

    public static boolean noiseIn(double v) { return v >= NOISE_LO && v <= NOISE_HI; }

    /** Pure: number of sampled footprint columns (pieces grown by margin, every step-th column) where powderAt holds; stops at {@code stopAt}. */
    public static int hits(List<int[]> boxes, int margin, int step, int stopAt, BiPredicate<Integer, Integer> powderAt) {
        int n = 0;
        for (int[] b : boxes) {
            for (int x = b[0] - margin; x <= b[2] + margin; x += step) for (int z = b[1] - margin; z <= b[3] + margin; z += step) {
                if (powderAt.test(x, z) && ++n >= stopAt) return n;
            }
        }
        return n;
    }

    /** Pure decision: affected once at least {@link #MIN_HITS} sampled columns would get powder snow. */
    public static boolean affected(List<int[]> boxes, BiPredicate<Integer, Integer> powderAt) {
        return hits(boxes, MARGIN, STEP, MIN_HITS, powderAt) >= MIN_HITS;
    }

    /** The real surface-rule test for a column: noise in range (cheap, first), then grove or snowy_slopes at the surface. */
    public static BiPredicate<Integer, Integer> terrain(ChunkGenerator gen, RandomState rs, LevelHeightAccessor lha) {
        var noise = rs.getOrCreateNoise(Noises.POWDER_SNOW);
        return (x, z) -> {
            if (!noiseIn(noise.getValue(x, 0.0, z))) return false;
            int y = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs);
            var biome = gen.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, rs.sampler());
            return biome.is(Biomes.GROVE) || biome.is(Biomes.SNOWY_SLOPES);
        };
    }

    public static boolean affected(List<int[]> boxes, ChunkGenerator gen, RandomState rs, LevelHeightAccessor lha) {
        return !boxes.isEmpty() && affected(boxes, terrain(gen, rs, lha));
    }
}
