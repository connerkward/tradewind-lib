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
import io.github.connerkward.tradewindlib.siting.*;
import io.github.connerkward.tradewindlib.streams.StreamsPlans;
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
    public static final int MAX_WATER = TerrainView.MAX_WATER;
    /** most height samples the footprint grid may take per start (x2 heightmaps) */
    static final int FOOTPRINT_POINTS = 169;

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
        return check(access, gen, biomes, rs, seed, cp, self, bb, null, lha);
    }

    /** @param pieces the start's piece boxes (lazy; null = only the whole box is known, as in the road oracle): W1 tests the pieces that reach the surface */
    public static String check(RegistryAccess access, ChunkGenerator gen, BiomeSource biomes, RandomState rs, long seed, ChunkPos cp,
                               Structure self, java.util.function.Supplier<BoundingBox> bb, java.util.function.Supplier<List<BoundingBox>> pieces, LevelHeightAccessor lha) {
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
            String[] ruleId = {null};
            boolean facing = matches(cfg.keepFacingPattern(), id) || TradewindLib.keepFacing(id);   // MM-D556 Q273 A: may face kept water, pieces stay out of kept chunks
            String why = decide(
                    () -> kb >= 0 && KeepGround.current() != null && overworld(biomes) && (facing
                            ? KeepBuffer.facingVeto(KeepGround.current(), bb.get().minX(), bb.get().minZ(), bb.get().maxX(), bb.get().maxZ())
                            : KeepBuffer.veto(KeepGround.current(), bb.get().minX(), bb.get().minZ(), bb.get().maxX(), bb.get().maxZ(), kb, cfg.keepExceptPattern(), id))
                            && !(by[0] = facing ? "kept-area (facing: piece box " + bb.get().minX() + "," + bb.get().minZ() + ".." + bb.get().maxX() + "," + bb.get().maxZ()
                                    + ", centre in a kept chunk)" : "kept-area").isEmpty(),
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
            if (why == null && id.contains("village"))
                TradewindLib.LOGGER.info("site {} {}: footprint rules {} (step {}, siteCheck {}, siteFlat {}, floatAllow {})", id, cp,
                        self.step() == GenerationStep.Decoration.SURFACE_STRUCTURES && (matches(cfg.siteCheckPattern(), id) || matches(cfg.siteFlatPattern(), id)) && !matches(cfg.floatAllowPattern(), id) ? "run" : "NOT run",
                        self.step(), matches(cfg.siteCheckPattern(), id), matches(cfg.siteFlatPattern(), id), matches(cfg.floatAllowPattern(), id));
            if (why == null && self.step() == GenerationStep.Decoration.SURFACE_STRUCTURES
                    && (matches(cfg.siteCheckPattern(), id) || matches(cfg.siteFlatPattern(), id))
                    && !matches(cfg.floatAllowPattern(), id)) {
                // the footprint rules (doc 2026-12-16-village-placement-pass s2): the FULL footprint on a stride-8 grid (capped), not a 5 x 5 grid over a centre
                boolean flat = matches(cfg.siteFlatPattern(), id);
                BoundingBox b = bb.get();
                Footprint fp = Footprint.of(b.minX(), b.minZ(), b.maxX(), b.maxZ(), Footprint.DEFAULT_STRIDE, FOOTPRINT_POINTS);
                SiteSpec spec = new SiteSpec(flat ? cfg.siteFlatMaxRelief() : cfg.siteMaxRelief(), Math.min(cfg.siteMaxWetShare(), cfg.footprintMaxWetShare()), 0,
                        b.minY(), cfg.footprintMaxHangShare(), 0.05, 10, cfg.footprintMaxShallowShare());
                TerrainView tv = new TerrainView() {
                    @Override public int ground(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs) - 1; }
                    @Override public int surface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs) - 1; }
                    @Override public int sea() { return gen.getSeaLevel(); }
                };
                Grid grid = Grid.sample(tv, fp);
                TradewindLib.LOGGER.info("site {} {}: shares {}", id, cp, PlacementRules.shares(grid, spec));
                boolean jigsaw = self instanceof net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
                java.util.function.BiFunction<Integer, Integer, Double> continents = io.github.connerkward.tradewindlib.siting.TectonicDensity.continents(access, rs);
                Verdict v = SitePipeline.run(id, cp.toString(), List.of(
                        SitePipeline.Rule.of("G1 relief", () -> PlacementRules.g1Relief(grid, spec)),
                        SitePipeline.Rule.of("D1 continent-dry", () -> {
                            double c = continents.apply((fp.minX() + fp.maxX()) / 2, (fp.minZ() + fp.maxZ()) / 2);
                            if (!Double.isNaN(c)) TradewindLib.LOGGER.info("site {} {}: D1 centre continents {}", id, cp, String.format("%.3f", c));
                            return PlacementRules.d1ContinentDry(fp, continents);
                        }),
                        SitePipeline.Rule.of("G3 dry-pad", () -> PlacementRules.g3DryPad(grid, spec)),
                        SitePipeline.Rule.of("G3s shallow-water", () -> PlacementRules.g3sShallowWater(grid, spec)),
                        SitePipeline.Rule.of("G4 no-water-under-pad", () -> PlacementRules.g4NoWaterUnderPad(grid, spec)),
                        SitePipeline.Rule.of("G6 pad-support", () -> PlacementRules.g6PadSupport(grid, spec)),
                        SitePipeline.Rule.of("S2 stream-veto", () -> PlacementRules.s2StreamVetoMirror(StreamsPlans.current(), fp, b.maxY(), jigsaw, false))),
                        m -> TradewindLib.LOGGER.info(m));
                if (v instanceof Verdict.Fail f) { why = f.why(); ruleId[0] = f.rule(); }
            }
            if (why == null && self.step() == GenerationStep.Decoration.SURFACE_STRUCTURES && matches(cfg.surfaceWaterPattern(), id)
                    && !matches(cfg.floatAllowPattern(), id) && !matches(cfg.siteCheckPattern(), id) && !matches(cfg.siteFlatPattern(), id)) {
                TerrainView tv = new TerrainView() {
                    @Override public int ground(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs) - 1; }
                    @Override public int surface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs) - 1; }
                    @Override public int sea() { return gen.getSeaLevel(); }
                };
                List<BoundingBox> all = pieces != null ? pieces.get() : List.of(bb.get());
                List<int[]> surf = surfaceBoxes(all, (x, z) -> tv.surface(x, z));
                int bottom = Integer.MAX_VALUE;
                for (BoundingBox p : all) if (p.maxY() >= sea - 8) bottom = Math.min(bottom, p.minY());
                int bottomY = bottom == Integer.MAX_VALUE ? sea : bottom;
                Verdict v = SitePipeline.run(id, cp.toString(), List.of(SitePipeline.Rule.of("W1 surface-water", () -> PlacementRules.w1SurfaceWater(surf, tv,
                                (x, z) -> biomes.getNoiseBiome(x >> 2, sea >> 2, z >> 2, rs.sampler()).is(BiomeTags.IS_RIVER),
                                StreamsPlans.current(), bottomY, cfg.surfaceWaterMaxShare()))),
                        m -> TradewindLib.LOGGER.info(m));
                if (v instanceof Verdict.Fail f) { why = f.why(); ruleId[0] = f.rule(); }
            }
            if (why == null) {
                BoundingBox b = bb.get();
                why = keepWaterProblem(KeepGround.current(), overworld(biomes), kb, cfg.keepWaterBuffer(), self.step() == GenerationStep.Decoration.SURFACE_STRUCTURES,
                        (self.terrainAdaptation() == TerrainAdjustment.NONE && cfg.noFloatOnWater())
                                || matches(cfg.siteCheckPattern(), id) || matches(cfg.siteFlatPattern(), id),
                        facing || matches(cfg.floatAllowPattern(), id) || (cfg.keepExceptPattern() != null && matches(cfg.keepExceptPattern(), id)),
                        b.minX() >> 4, b.minZ() >> 4, b.maxX() >> 4, b.maxZ() >> 4);
                if (why != null) by[0] = "kept-water";
            }
            return why == null ? null : why + " [rule=" + (ruleId[0] != null ? ruleId[0] : rule(why)) + "; blocker=" + by[0] + "]";
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("start veto skipped: {}", e.toString());
        }
        return null;
    }

    /**
     * MM-D533 pure rule: a float-checked surface structure within {@code waterBuffer} chunks of a kept chunk that holds water is vetoed, because
     * new chunks beside kept ocean are blended toward its floor, which the veto's {@code getBaseHeight} sampling (no Blender) cannot see.
     * Returns the reason or null. Off when waterBuffer is 0 or the keep area is off (keepBuffer &lt; 0).
     */
    public static String keepWaterProblem(KeepGround g, boolean overworld, int keepBuffer, int waterBuffer, boolean surfaceStep, boolean floatChecked,
                                          boolean exempt, int minCx, int minCz, int maxCx, int maxCz) {
        if (g == null || g.size() == 0 || !overworld || keepBuffer < 0 || waterBuffer <= 0 || !surfaceStep || !floatChecked || exempt) return null;
        return g.keptWaterNear(minCx, minCz, maxCx, maxCz, waterBuffer)
                ? "lies within " + waterBuffer + " chunks of kept (older-world) water, where blended terrain hides the water from the check" : null;
    }

    /**
     * Pure: the piece boxes that reach the ground surface, as {minX, minZ, maxX, maxZ}: top at or above the surface at the box centre - 2 and bottom at or
     * below it + 4. A labyrinth's buried halls (y 24-32 under a surface at 62) are left out, its tower (y 22-83) is in.
     */
    public static List<int[]> surfaceBoxes(List<BoundingBox> pieces, IntBinaryOperator surface) {
        List<int[]> out = new ArrayList<>();
        for (BoundingBox p : pieces) {
            int s = surface.applyAsInt((p.minX() + p.maxX()) >> 1, (p.minZ() + p.maxZ()) >> 1);
            if (p.maxY() >= s - 2 && p.minY() <= s + 4) out.add(new int[]{p.minX(), p.minZ(), p.maxX(), p.maxZ()});
        }
        return out;
    }

    /** Starts the generate hook has already passed (identity): the attach hook skips them, so the common path is checked once. */
    private static final java.util.Set<net.minecraft.world.level.levelgen.structure.StructureStart> VETTED =
            java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

    /** The start with our wall or ruin added is as good as the one it was made from: it is not judged again (MM-638). */
    static net.minecraft.world.level.levelgen.structure.StructureStart derived(net.minecraft.world.level.levelgen.structure.StructureStart from, net.minecraft.world.level.levelgen.structure.StructureStart to) {
        if (VETTED.contains(from)) VETTED.add(to);
        return to;
    }

    /**
     * What the site rules look at: the village without the wall, ruin and guards this mod added. A wall goes round the houses and reaches down into the
     * ground, so with it in the footprint a village that had passed was thrown away for the water or the slope outside it (MM-638).
     */
    static List<net.minecraft.world.level.levelgen.structure.StructurePiece> judged(List<net.minecraft.world.level.levelgen.structure.StructurePiece> pieces) {
        return pieces.stream().filter(p -> !(p instanceof TownWallPiece || p instanceof RuinPiece || p instanceof GarrisonPiece)).toList();
    }

    /**
     * Run the veto on a start and return it, or INVALID_START when vetoed. Used by the generate hook ({@code StructureGenerateMixin}) and
     * by the attach hook ({@code StructureAttachMixin}): the generate hook sees only what {@code Structure.generate} of the BASE class
     * returns, so a start built by an override that replaces it (canal town, windmill hill, sea illager camp) or rescued after it
     * (Lithostitched's jigsaw retries with its expansion hack and returns a new valid start, which is how the ctov fortified village leaked
     * the keep buffer in gen6) never reached it (MM-D533). The attach hook runs the same check on the start that is actually stored.
     */
    public static net.minecraft.world.level.levelgen.structure.StructureStart guard(RegistryAccess access, ChunkGenerator gen, BiomeSource biomes,
            RandomState rs, long seed, ChunkPos cp, Structure self, net.minecraft.world.level.levelgen.structure.StructureStart start, LevelHeightAccessor lha) {
        if (start == null || !start.isValid() || VETTED.contains(start)) return start;
        try {
            List<net.minecraft.world.level.levelgen.structure.StructurePiece> own = judged(start.getPieces());
            net.minecraft.world.level.levelgen.structure.StructureStart bare = own.isEmpty() || own.size() == start.getPieces().size() ? start
                    : new net.minecraft.world.level.levelgen.structure.StructureStart(self, cp, start.getReferences(), new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(own));
            String fitWhy = terrainFit(access, gen, rs, self, bare, lha);
            if (fitWhy != null) {
                var key = access.registryOrThrow(Registries.STRUCTURE).getKey(self);
                TradewindLib.LOGGER.info("start veto: {} at {} {}", key, start.getBoundingBox().getCenter(), fitWhy);
                return net.minecraft.world.level.levelgen.structure.StructureStart.INVALID_START;
            }
            String why = check(access, gen, biomes, rs, seed, cp, self, bare::getBoundingBox,
                    () -> bare.getPieces().stream().map(net.minecraft.world.level.levelgen.structure.StructurePiece::getBoundingBox).toList(), lha);
            if (why != null) {
                var key = access.registryOrThrow(Registries.STRUCTURE).getKey(self);
                TradewindLib.LOGGER.info("start veto: {} at {} {}", key, start.getBoundingBox().getCenter(), why);
                return net.minecraft.world.level.levelgen.structure.StructureStart.INVALID_START;
            }
            var dry = dryHouses(access, gen, biomes, rs, self, cp, start, lha);
            VETTED.add(dry);
            return dry;
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("start veto skipped: {}", e.toString());
        }
        return start;
    }

    /**
     * MM-626: the start without the houses that would stand on water ({@link io.github.connerkward.tradewindlib.siting.DryHouses}), or the start itself when
     * none would. Land villages only: those the site check covers and that do not own their water front ({@link VillageBank#bankable}).
     */
    private static net.minecraft.world.level.levelgen.structure.StructureStart dryHouses(RegistryAccess access, ChunkGenerator gen, BiomeSource biomes, RandomState rs, Structure self,
            ChunkPos cp, net.minecraft.world.level.levelgen.structure.StructureStart start, LevelHeightAccessor lha) {
        VetoSettings cfg = TradewindLib.settings();
        if (cfg == null || cfg.houseMaxWetShare() >= 1.0 || self.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) return start;
        var key = access.registryOrThrow(Registries.STRUCTURE).getKey(self);
        if (key == null) return start;
        String id = key.toString();
        if (!matches(cfg.siteCheckPattern(), id) || matches(cfg.floatAllowPattern(), id) || !VillageBank.bankable(id)) return start;
        List<net.minecraft.world.level.levelgen.structure.StructurePiece> pool = new ArrayList<>();
        List<io.github.connerkward.tradewindlib.siting.DryHouses.Piece> plots = new ArrayList<>();
        for (var pc : start.getPieces()) {
            if (!(pc instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pe)) continue;   // walls, ruins and add-ons judge their own ground
            BoundingBox b = pc.getBoundingBox();
            pool.add(pc);
            plots.add(new io.github.connerkward.tradewindlib.siting.DryHouses.Piece(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                    String.valueOf(pe.getElement()).toLowerCase(java.util.Locale.ROOT),
                    pe.getElement().getProjection() == net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection.TERRAIN_MATCHING));
        }
        if (plots.size() < 2) return start;
        boolean[] out = io.github.connerkward.tradewindlib.siting.DryHouses.leaveOut(plots, new TerrainView() {
            @Override public int ground(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs) - 1; }
            @Override public int surface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs) - 1; }
            @Override public int sea() { return gen.getSeaLevel(); }
            /** vanilla's surface rule: swamp ground whose top block is y 62 (mangrove swamp: 60 to 62) becomes water where the swamp noise is not negative */
            @Override public boolean puddle(int x, int z) {
                int top = surface(x, z);
                if (top > 62 || top < 60) return false;
                var biome = biomes.getNoiseBiome(x >> 2, top >> 2, z >> 2, rs.sampler());
                return (top == 62 && biome.is(net.minecraft.world.level.biome.Biomes.SWAMP) || biome.is(net.minecraft.world.level.biome.Biomes.MANGROVE_SWAMP))
                        && rs.getOrCreateNoise(net.minecraft.world.level.levelgen.Noises.SWAMP).getValue(x, 0, z) >= 0;
            }
        }, cfg.houseMaxWetShare());
        java.util.Set<net.minecraft.world.level.levelgen.structure.StructurePiece> gone = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        java.util.StringJoiner names = new java.util.StringJoiner(", ");
        for (int i = 0; i < out.length; i++) if (out[i]) { gone.add(pool.get(i)); names.add(plots.get(i).name().replaceAll(".*\\[|\\].*", "") + " " + plots.get(i).minX() + "," + plots.get(i).minY() + "," + plots.get(i).minZ()); }
        if (gone.isEmpty()) return start;
        List<net.minecraft.world.level.levelgen.structure.StructurePiece> kept = new ArrayList<>(start.getPieces());
        kept.removeIf(gone::contains);
        TradewindLib.LOGGER.info("dry houses: {} at {} left out {} of {} pieces that would stand on water: {}", id, cp, gone.size(), plots.size(), names);
        return new net.minecraft.world.level.levelgen.structure.StructureStart(self, cp, start.getReferences(),
                new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(kept));
    }

    // ---- MM-D633: terrain fit: no surface structure on a pedestal or over a drop ----

    private static volatile java.lang.reflect.Field projectField;

    /**
     * False only for a vanilla-style jigsaw structure with a fixed y (no project_start_to_heightmap: an arena), which is placed by design. Any other
     * structure (a custom jigsaw type such as YUNG's, or a non-jigsaw one) is ground-seeking.
     */
    static boolean projectsToHeightmap(Structure s) {
        try {
            if (RivalExistence.Litho.wraps(s)) s = RivalExistence.Litho.delegate(s);
            if (!(s instanceof net.minecraft.world.level.levelgen.structure.structures.JigsawStructure)) return true;
            java.lang.reflect.Field f = projectField;
            if (f == null) { f = net.minecraft.world.level.levelgen.structure.structures.JigsawStructure.class.getDeclaredField("projectStartToHeightmap"); f.setAccessible(true); projectField = f; }
            return ((java.util.Optional<?>) f.get(s)).isPresent();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return true;
        }
    }

    /**
     * Terrain fit (MM-D633). A surface structure is seated from one height, so on a slope its downhill part hangs in the air over a pedestal or a drop. Reads the
     * generator's heights under every piece; when more than {@code terrainFitMaxHang} of the covered columns hang, a jigsaw start is MOVED (sunk into the slope,
     * then slid sideways, the cheapest fit) and any other start, or one nothing within the limits fits, is vetoed. Returns the veto reason or null.
     */
    static String terrainFit(RegistryAccess access, ChunkGenerator gen, RandomState rs, Structure self,
                             net.minecraft.world.level.levelgen.structure.StructureStart start, LevelHeightAccessor lha) {
        VetoSettings cfg = TradewindLib.settings();
        if (cfg == null || !cfg.terrainFitEnabled() || self.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) return null;
        var key = access.registryOrThrow(Registries.STRUCTURE).getKey(self);
        if (key == null) return null;
        String id = key.toString();
        if (matches(cfg.floatAllowPattern(), id) || matches(cfg.terrainFitExemptPattern(), id)) return null;
        if (matches(cfg.siteCheckPattern(), id) || matches(cfg.siteFlatPattern(), id)) return null;   // villages: their own footprint rules (G1, G6)
        if (!projectsToHeightmap(self)) return null;
        var pieces = start.getPieces();
        boolean jigsaw = !pieces.isEmpty();   // movable: every piece is a jigsaw-pool piece (position + box move together)
        for (var pc : pieces) if (!(pc instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece)) { jigsaw = false; break; }
        List<int[]> boxes = new java.util.ArrayList<>();
        for (var pc : pieces) { BoundingBox b = pc.getBoundingBox(); boxes.add(new int[]{b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()}); }
        if (boxes.isEmpty()) return null;
        var p = new io.github.connerkward.tradewindlib.siting.TerrainFit.Params(cfg.terrainFitTolerance(), cfg.terrainFitMaxHang(), cfg.terrainFitMaxSink(),
                jigsaw ? cfg.terrainFitMaxShift() : 0, 8);
        var plan = io.github.connerkward.tradewindlib.siting.TerrainFit.plan(boxes,
                (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs) - 1, p);
        if (plan == null) {
            double hg = io.github.connerkward.tradewindlib.siting.TerrainFit.hang(boxes, (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs) - 1, 0, 0, 0, p);
            return "hangs over lower ground on " + Math.round(hg * 100) + "% of its columns (more than " + cfg.terrainFitTolerance() + " blocks of air; max "
                    + Math.round(cfg.terrainFitMaxHang() * 100) + "%) and no sink of " + cfg.terrainFitMaxSink() + " or slide of " + p.maxShift() + " fits [rule=terrain fit; blocker=terrain]";
        }
        if (!plan.moves()) return null;
        if (!jigsaw) return "hangs over lower ground and cannot be moved (its pieces are not jigsaw-pool pieces) [rule=terrain fit; blocker=terrain]";
        for (var pc : pieces) pc.move(plan.dx(), plan.dy(), plan.dz());
        TradewindLib.LOGGER.info("terrain fit: {} moved by {},{},{} to hang {}% (was over a drop)", id, plan.dx(), plan.dy(), plan.dz(), Math.round(plan.hang() * 100));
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

    /** The rule name of a {@link #decide} reason: keep buffer, major spacing, ocean-adjacent, noFloat. */
    static String rule(String why) {
        if (why.contains("Lost Cities")) return "lost-city";
        if (why.contains("kept (older-world) water")) return "keep water";
        if (why.contains("kept")) return "keep buffer";
        if (why.contains("spacing")) return "major spacing";
        if (why.contains("no ocean")) return "ocean-adjacent";
        if (why.contains("float")) return "noFloat";
        if (why.contains("relief")) return "site relief";
        if (why.contains("surface pieces")) return "W1 surface-water";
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
