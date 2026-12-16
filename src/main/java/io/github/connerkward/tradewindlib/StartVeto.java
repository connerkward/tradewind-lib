package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.IntBinaryOperator;
import java.util.regex.Pattern;

/**
 * The structure-start veto: pure decision helpers plus {@link #check}, the single entry point both
 * {@link io.github.connerkward.tradewindlib.mixin.StructureGenerateMixin} (real generation) and caravan-roads' Country Roads
 * village oracle (road planning, MM-D511 Q207) call, so a village that is not generated is not a road destination either.
 *
 * <p>{@code check} is deterministic and thread-safe (reads config values, the immutable keep table, and the synchronised
 * major-structure state cache; no world access). Razed villages are NOT vetoed: razing happens after the veto and a razed village
 * stays a village for roads. Known differences between the oracle and real generation: (1) the oracle builds pieces under Country
 * Roads' FastHeights, whose {@code getBaseHeight} is a predicted terrain sample, so the noFloatOnWater depth test can differ on
 * columns where the prediction is off by the 2-block water tolerance (the sample is exact when TerrainSampler.exact()); (2) the
 * oracle skips starts it cannot build a bounding box for, which are then simply not vetoed.
 */
public final class StartVeto {
    private StartVeto() {}

    public static final int RING = 16;
    public static final int MAX_WATER = 2;

    /** Sample points: the centre and 8 compass points on rings at radius/2 and radius. */
    public static List<int[]> ringPoints(int x, int z, int radius) {
        List<int[]> out = new ArrayList<>();
        out.add(new int[]{x, z});
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int r : new int[]{radius / 2, radius}) {
            for (int[] d : dirs) {
                double k = (d[0] != 0 && d[1] != 0) ? 0.7071 : 1.0;
                out.add(new int[]{x + (int) Math.round(d[0] * r * k), z + (int) Math.round(d[1] * r * k)});
            }
        }
        return out;
    }

    /** True when any ring point is ocean. */
    public static boolean oceanNearby(int x, int z, int radius, BiPredicate<Integer, Integer> isOcean) {
        for (int[] p : ringPoints(x, z, radius)) if (isOcean.test(p[0], p[1])) return true;
        return false;
    }

    /** Water depth at a column = surface (incl. water) minus ocean floor; never negative. */
    public static int depth(int surfaceWg, int oceanFloorWg) { return Math.max(0, surfaceWg - oceanFloorWg); }

    /**
     * Floats on water: centre deeper than MAX_WATER, or at least 2 of the 4 corners (+-half around the start) deeper.
     * @param surface (x,z) -> WORLD_SURFACE_WG height; @param floor (x,z) -> OCEAN_FLOOR_WG height
     */
    public static boolean floatsOnWater(int x, int z, int half, IntBinaryOperator surface, IntBinaryOperator floor) {
        if (depth(surface.applyAsInt(x, z), floor.applyAsInt(x, z)) > MAX_WATER) return true;
        int deep = 0;
        int[][] c = {{-half, -half}, {half, -half}, {-half, half}, {half, half}};
        for (int[] d : c) {
            int cx = x + d[0], cz = z + d[1];
            if (depth(surface.applyAsInt(cx, cz), floor.applyAsInt(cx, cz)) > MAX_WATER) deep++;
        }
        return deep >= 2;
    }

    public static boolean matches(Pattern p, String id) { return p != null && p.matcher(id).find(); }

    /**
     * Returns the reason this start must be vetoed, or null to keep it. Checks, in order: keep-area buffer (overworld only),
     * major-structure spacing, ocean-adjacent rule (then stops), noFloatOnWater.
     *
     * @param bb the start's bounding box (supplied lazily: the oracle must build pieces to know it)
     */
    public static String check(RegistryAccess access, ChunkGenerator gen, BiomeSource biomes, RandomState rs, long seed, ChunkPos cp,
                               Structure self, java.util.function.Supplier<BoundingBox> bb, LevelHeightAccessor lha) {
        try {
            var key = access.registryOrThrow(Registries.STRUCTURE).getKey(self);
            if (key == null) return null;
            VetoSettings cfg = TradewindLib.settings();
            if (cfg == null) return null;
            String id = key.toString();
            String cityWhy = lostCity(access, gen, rs, self, id, bb, lha);   // MM-D525: the city wins
            if (cityWhy != null) return cityWhy + " [rule=lost-city; blocker=lost-city]";
            int sea = gen.getSeaLevel();
            int kb = cfg.keepAreaBuffer();
            java.util.function.Supplier<BlockPos> centre = () -> bb.get().getCenter();
            String[] by = {"-"};
            String why = decide(
                    () -> kb >= 0 && KeepGround.current() != null && overworld(biomes) && KeepBuffer.veto(KeepGround.current(),
                            bb.get().minX(), bb.get().minZ(), bb.get().maxX(), bb.get().maxZ(), kb, cfg.keepExceptPattern(), id)
                            && !(by[0] = "kept-area").isEmpty(),
                    () -> {
                        if (!cfg.majorSpacingEnabled()) return false;
                        String b = MajorSpacingScan.blocker(access, gen, rs, seed, cp, self, id, lha);
                        if (b != null) by[0] = b;
                        return b != null;
                    },
                    cfg.oceanAdjacentIds().contains(id),
                    () -> oceanNearby(centre.get().getX(), centre.get().getZ(), RING, (x, z) ->
                            biomes.getNoiseBiome(x >> 2, sea >> 2, z >> 2, rs.sampler()).is(BiomeTags.IS_OCEAN)),
                    () -> {
                        if (!(cfg.noFloatOnWater()
                                && self.step() == GenerationStep.Decoration.SURFACE_STRUCTURES
                                && self.terrainAdaptation() == TerrainAdjustment.NONE
                                && !matches(cfg.floatAllowPattern(), id))) return false;
                        BoundingBox b = bb.get();
                        BlockPos c = b.getCenter();
                        int half = Math.max(4, Math.min(16, Math.min(b.getXSpan(), b.getZSpan()) / 2));
                        return floatsOnWater(c.getX(), c.getZ(), half,
                                (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs),
                                (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs));
                    }, kb, RING);
            if (why == null && self.step() == GenerationStep.Decoration.SURFACE_STRUCTURES 
                    && (matches(cfg.siteCheckPattern(), id) || matches(cfg.siteFlatPattern(), id))
                    && !matches(cfg.floatAllowPattern(), id)) {
                int maxRelief = matches(cfg.siteFlatPattern(), id) ? cfg.siteFlatMaxRelief() : cfg.siteMaxRelief();
                BoundingBox b = bb.get();
                BlockPos c = b.getCenter();
                int half = Math.max(16, Math.min(64, Math.min(b.getXSpan(), b.getZSpan()) / 2));
                why = siteProblem(c.getX(), c.getZ(), half, sea, maxRelief, cfg.siteMaxWetShare(),
                        (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs),
                        (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs));
            }
            return why == null ? null : why + " [rule=" + rule(why) + "; blocker=" + by[0] + "]";
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("start veto skipped: {}", e.toString());
        }
        return null;
    }

    // ---- MM-D525: "the city wins": a structure whose footprint touches a Lost Cities city chunk does not generate ----

    /** Pure: true when any chunk of the inclusive chunk box is a city chunk (early exit). */
    public static boolean touchesCity(int minCx, int minCz, int maxCx, int maxCz, BiPredicate<Integer, Integer> isCity) {
        for (int x = minCx; x <= maxCx; x++) for (int z = minCz; z <= maxCz; z++) if (isCity.test(x, z)) return true;
        return false;
    }

    /** Pure: a start lies underground when its step is an underground one, or its whole box sits below the surface minus a margin. */
    public static boolean undergroundOnly(GenerationStep.Decoration step, int boxMaxY, java.util.function.IntSupplier surfaceY) {
        if (step == GenerationStep.Decoration.UNDERGROUND_STRUCTURES || step == GenerationStep.Decoration.STRONGHOLDS
                || step == GenerationStep.Decoration.UNDERGROUND_DECORATION || step == GenerationStep.Decoration.UNDERGROUND_ORES) return true;
        return boxMaxY < surfaceY.getAsInt() - 4;
    }

    /**
     * Pure ordering of the lost-city rule (unit-tested): disabled/absent first, then the cities' avoid list (those already push the
     * city away), then underground-only structures, then the footprint test. Lazy suppliers: the footprint (which may build pieces in the
     * oracle), the surface height and the city lookups cost nothing when an earlier test decides. Returns the reason or null.
     */
    public static String decideLostCity(boolean on, boolean exemptId, java.util.function.BooleanSupplier underground,
                                        java.util.function.BooleanSupplier touches) {
        if (!on || exemptId) return null;
        if (underground.getAsBoolean()) return null;
        return touches.getAsBoolean() ? "overlaps a Lost Cities city chunk (the city wins)" : null;
    }

    private static boolean lostCityOn() { VetoSettings c = TradewindLib.settings(); return c != null && c.lostCityVeto(); }

    private static String lostCity(RegistryAccess access, ChunkGenerator gen, RandomState rs, Structure self, String id,
                                   java.util.function.Supplier<BoundingBox> bb, LevelHeightAccessor lha) {
        if (!lostCityOn() || !LostCityLink.enabled()) return null;
        try {
            var holder = access.registryOrThrow(Registries.STRUCTURE).wrapAsHolder(self);
            boolean exempt = LostCityLink.exemptId(id) || holder.is(net.minecraft.tags.StructureTags.VILLAGE);
            return decideLostCity(true, exempt,
                    () -> undergroundOnly(self.step(), bb.get().maxY(), () -> {
                        BlockPos c = bb.get().getCenter();
                        return gen.getBaseHeight(c.getX(), c.getZ(), Heightmap.Types.WORLD_SURFACE_WG, lha, rs);
                    }),
                    () -> {
                        BoundingBox b = bb.get();
                        return touchesCity(b.minX() >> 4, b.minZ() >> 4, b.maxX() >> 4, b.maxZ() >> 4,
                                (x, z) -> LostCityLink.isCityChunk(gen, x, z));
                    });
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Site test for rigid jigsaw villages: 5 x 5 grid over +-half around (x,z). Returns a reason when the ocean-floor heights span more than
     * maxRelief, or more than maxWet of the columns hold water deeper than MAX_WATER; else null. Surface heights are only sampled for
     * columns whose floor is below sea level.
     */
    public static String siteProblem(int x, int z, int half, int sea, int maxRelief, double maxWet, IntBinaryOperator floor, IntBinaryOperator surface) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, wet = 0, n = 0;
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
            int px = x + i * half / 2, pz = z + j * half / 2;
            int f = floor.applyAsInt(px, pz);
            lo = Math.min(lo, f); hi = Math.max(hi, f); n++;
            if (f < sea && depth(surface.applyAsInt(px, pz), f) > MAX_WATER) wet++;
        }
        if (hi - lo > maxRelief) return "has " + (hi - lo) + " blocks of relief over its footprint (max " + maxRelief + ")";
        if (wet > maxWet * n) return "stands over deep water on " + wet + " of " + n + " sampled columns";
        return null;
    }

    /** The rule name of a {@link #decide} reason: keep buffer, major spacing, ocean-adjacent, noFloat. */
    static String rule(String why) {
        if (why.contains("Lost Cities")) return "lost-city";
        if (why.contains("kept")) return "keep buffer";
        if (why.contains("spacing")) return "major spacing";
        if (why.contains("no ocean")) return "ocean-adjacent";
        if (why.contains("float")) return "noFloat";
        if (why.contains("relief")) return "site relief";
        if (why.contains("water")) return "site wet";
        return "other";
    }

    /**
     * Pure ordering of the veto rules (unit-tested): keep-area buffer, major spacing, then the ocean-adjacent rule (which ends the
     * decision: a listed structure is vetoed exactly when no ocean is near), else the float test. Returns the reason or null.
     * Suppliers are lazy: later rules cost nothing when an earlier one already vetoed.
     */
    public static String decide(java.util.function.BooleanSupplier keep, java.util.function.BooleanSupplier major, boolean oceanAdjacentListed,
                                java.util.function.BooleanSupplier oceanNear, java.util.function.BooleanSupplier floats, int keepChunks, int ring) {
        if (keep.getAsBoolean()) return "lies within " + keepChunks + " chunks of the kept (older-world) area";
        if (major.getAsBoolean()) return "is within the major-structure spacing of a higher-priority structure";
        if (oceanAdjacentListed) return oceanNear.getAsBoolean() ? null : "has no ocean within " + ring + " blocks";
        if (floats.getAsBoolean()) return "would float on water";
        return null;
    }

    private static final java.util.Map<BiomeSource, Boolean> OVERWORLD = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The keep table describes the overworld only: skip Nether/End/other-dimension biome sources. */
    private static boolean overworld(BiomeSource bs) {
        return OVERWORLD.computeIfAbsent(bs, b -> b.possibleBiomes().stream().anyMatch(h ->
                h.is(Biomes.PLAINS) || h.is(Biomes.OCEAN)));
    }
}
