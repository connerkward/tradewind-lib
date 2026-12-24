package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minecraft side of {@link VillageBiomes}: samples the biomes under a village footprint, finds the darker biome, makes
 * {@code Structure.findValidGenerationPoint} judge the village type by it (mixin {@code StructureValidBiomeMixin}), and repaints the biome under
 * the finished start during the {@code biomes} chunk status (mixin {@code BiomesStatusMixin}). Our own town generators pick their house style with
 * {@link Site#styleBiome}. Everything is a pure function of the world seed and the start chunk, so the start-time decision and the repaint agree.
 */
public final class VillageBiome {
    private VillageBiome() {}

    /** Sampling step in blocks: biomes are 4-block cells, a stride of 8 is enough to find every region that is wider than a house. */
    private static final int STRIDE = 8;
    private static final Holder<Biome> NONE = null;
    private static final Decision NONE_D = null;

    // ---- colours -> score (cached per biome id) -----------------------------------------------------------------------------------------

    private static final Map<ResourceLocation, Double> SCORES = new ConcurrentHashMap<>();

    /**
     * The vanilla grass and foliage colour maps are client textures. The server needs only their colour at a biome's (temperature, downfall), so these are
     * 9 x 9 samples of them (rows: temperature 0, 1/8 .. 1; columns: downfall x temperature 0, 1/8 .. 1), read back by bilinear interpolation (off by at most 1 per
     * channel at the vanilla biomes, VillageBiomeTest).
     */
    static final int[] GRASS_MAP = {
            0x80B497, 0x80B497, 0x80B497, 0x80B497, 0x80B497, 0x80B497, 0x80B497, 0x80B497, 0x80B497,
            0x88B58E, 0x83B68D, 0x83B68D, 0x83B68D, 0x83B68D, 0x83B68D, 0x83B68D, 0x83B68D, 0x83B68D,
            0x90B586, 0x8AB685, 0x84B883, 0x84B883, 0x84B883, 0x84B883, 0x84B883, 0x84B883, 0x84B883,
            0x97B67E, 0x90B77C, 0x89B97A, 0x81BA78, 0x81BA78, 0x81BA78, 0x81BA78, 0x81BA78, 0x81BA78,
            0x9FB676, 0x96B873, 0x8EB971, 0x85BB6F, 0x7CBD6C, 0x7CBD6C, 0x7CBD6C, 0x7CBD6C, 0x7CBD6C,
            0xA7B66E, 0x9DB96B, 0x92BA68, 0x88BC65, 0x7EBE62, 0x73C05F, 0x73C05F, 0x73C05F, 0x73C05F,
            0xAFB666, 0xA3B962, 0x97BB5F, 0x8BBD5B, 0x7FBF58, 0x73C154, 0x67C451, 0x67C451, 0x67C451,
            0xB7B75D, 0xA9BA5A, 0x9CBC55, 0x8EBF52, 0x81C14E, 0x73C44A, 0x66C646, 0x59C842, 0x59C842,
            0xBFB755, 0xB0BA51, 0xA0BD4D, 0x91BF49, 0x83C245, 0x73C540, 0x65C83C, 0x56CA37, 0x47CD33
    };
    static final int[] FOLIAGE_MAP = {
            0x60A17B, 0x60A17B, 0x60A17B, 0x60A17B, 0x60A17B, 0x60A17B, 0x60A17B, 0x60A17B, 0x60A17B,
            0x6AA272, 0x65A370, 0x65A370, 0x65A370, 0x65A370, 0x65A370, 0x65A370, 0x65A370, 0x65A370,
            0x73A267, 0x6DA366, 0x65A563, 0x65A563, 0x65A563, 0x65A563, 0x65A563, 0x65A563, 0x65A563,
            0x7DA35D, 0x74A45A, 0x6BA658, 0x62A855, 0x62A855, 0x62A855, 0x62A855, 0x62A855, 0x62A855,
            0x86A354, 0x7CA550, 0x71A74E, 0x67A94A, 0x5BAB47, 0x5BAB47, 0x5BAB47, 0x5BAB47, 0x5BAB47,
            0x91A349, 0x84A646, 0x77A841, 0x6BAA3E, 0x5DAD3A, 0x50AE36, 0x50AE36, 0x50AE36, 0x50AE36,
            0x9AA33F, 0x8CA73B, 0x7DA936, 0x6FAC32, 0x60AE2E, 0x51B12A, 0x42B426, 0x42B426, 0x42B426,
            0xA4A435, 0x94A830, 0x83AA2B, 0x72AE26, 0x62B022, 0x51B31D, 0x41B618, 0x30B913, 0x30B913,
            0xAEA42A, 0x9CA825, 0x89AB21, 0x77AE1B, 0x64B216, 0x51B511, 0x40B80C, 0x2DBB05, 0x1ABF00
    };

    static int lerpMap(int[] map, double t, double d) {
        t = Math.max(0, Math.min(1, t));
        double x = t * 8, y = Math.max(0, Math.min(1, d)) * t * 8;
        int i = Math.min((int) x, 7), j = Math.min((int) y, 7);
        double fx = x - i, fy = y - j;
        int out = 0;
        for (int sh = 16; sh >= 0; sh -= 8) {
            double v = (map[i * 9 + j] >> sh & 255) * (1 - fx) * (1 - fy) + (map[(i + 1) * 9 + j] >> sh & 255) * fx * (1 - fy)
                    + (map[i * 9 + j + 1] >> sh & 255) * (1 - fx) * fy + (map[(i + 1) * 9 + j + 1] >> sh & 255) * fx * fy;
            out |= (int) Math.round(v) << sh;
        }
        return out;
    }

    /** The colours the client draws for a biome (the colour maps are client resources, so the server derives them from the map corners). */
    public static VillageBiomes.Colours colours(Biome b) {
        BiomeSpecialEffects fx = b.getSpecialEffects();
        var cs = b.getModifiedClimateSettings();
        int grass = fx.getGrassColorOverride().orElseGet(() -> lerpMap(GRASS_MAP, cs.temperature(), cs.downfall()));
        grass = switch (fx.getGrassColorModifier()) {
            case DARK_FOREST -> (grass & 0xFEFEFE) + 0x28340A >> 1;
            case SWAMP -> mix(5011004, 6975545);   // the client picks one of the two by noise; the mean is what a swamp looks like
            default -> grass;
        };
        int foliage = fx.getFoliageColorOverride().orElseGet(() -> lerpMap(FOLIAGE_MAP, cs.temperature(), cs.downfall()));
        return new VillageBiomes.Colours(grass, foliage, fx.getWaterColor());
    }

    private static int mix(int a, int b) {
        int out = 0;
        for (int sh = 16; sh >= 0; sh -= 8) out |= ((a >> sh & 255) + (b >> sh & 255)) / 2 << sh;
        return out;
    }

    public static double score(Holder<Biome> h) {
        ResourceLocation id = h.unwrapKey().map(ResourceKey::location).orElse(null);
        if (id == null) return colours(h.value()).score();
        return SCORES.computeIfAbsent(id, k -> colours(h.value()).score());
    }

    // ---- eligibility --------------------------------------------------------------------------------------------------------------------

    /** Structure compared by identity (it has no equals): the old key held System.identityHashCode, so two structures that collided shared one answer. */
    record EKey(Structure self, String biome) {}
    private static final Map<EKey, Boolean> ELIGIBLE = new ConcurrentHashMap<>();

    private static boolean isTownMod(ResourceLocation id) {
        return id.getNamespace().equals(TradewindLib.CANAL_NAMESPACE) || id.getNamespace().equals(TradewindLib.HIGHLAND_NAMESPACE);
    }

    private static boolean lived(ResourceLocation id) {
        String all = id.toString();
        return !(all.contains("zombie") || all.contains("abandon") || all.contains("ruin") || all.contains("underground") || all.contains("razed"));
    }

    /**
     * Can {@code biome} host a village of the same structure set as {@code self}: some living village in a set that holds {@code self} accepts it.
     * The set is what the generator falls through (a rejected type is removed and another is drawn), so a biome that passes here always has a type
     * to draw. Cached per structure and biome.
     */
    static boolean eligibleFor(RegistryAccess access, Structure self, Holder<Biome> biome) {
        return ELIGIBLE.computeIfAbsent(new EKey(self, biome.unwrapKey().map(k -> k.location().toString()).orElse("?")), k -> {
            Registry<Structure> structures = access.registryOrThrow(Registries.STRUCTURE);
            boolean inSet = false;
            for (StructureSet set : access.registryOrThrow(Registries.STRUCTURE_SET)) {
                boolean has = false;
                for (var e : set.structures()) if (e.structure().value() == self) { has = true; break; }
                if (!has) continue;
                inSet = true;
                for (var e : set.structures()) {
                    ResourceLocation id = e.structure().unwrapKey().map(ResourceKey::location).orElse(null);
                    if (id != null && lived(id) && e.structure().value().biomes().contains(biome)) return true;
                }
            }
            return !inSet && self.biomes().contains(biome);
        });
    }

    // ---- the decision -------------------------------------------------------------------------------------------------------------------

    /** The biome the village takes; {@code changesStart} when it is not the biome at the start point (the village TYPE must follow it). */
    public record Decision(Holder<Biome> biome, boolean changesStart) {}

    /** rs = identity of the level's RandomState: Country Roads' scan threads work on every level at once and the same coordinates mean different terrain per level. */
    record Key(Structure s, int rs, int cx, int cz, int x, int z) {}
    private static final Map<Key, Object> MEMO = new ConcurrentHashMap<>();
    private static final Object SAME = new Object();

    private static final ThreadLocal<Boolean> RULE_OFF = ThreadLocal.withInitial(() -> false);
    private static final java.util.Set<Long> FIRED = ConcurrentHashMap.newKeySet();

    /** Turns the rule off for the calling thread until the scope closes (the fallback retry in {@code CreateStructuresFallbackMixin}). */
    public static TradewindLib.Scope ruleOff() {
        boolean was = RULE_OFF.get();
        RULE_OFF.set(true);
        return () -> RULE_OFF.set(was);
    }

    /** True once per chunk in which {@link #decide} applied the rule to a village start attempt. */
    public static boolean takeFired(ChunkPos cp) { return FIRED.remove(cp.toLong()); }

    public static void clear() { MEMO.clear(); ELIGIBLE.clear(); VILLAGE.clear(); SAMPLES.clear(); FIRED.clear(); LOGGED.clear(); }

    private static final Map<Structure, Boolean> VILLAGE = new ConcurrentHashMap<>();

    /** true for a structure in #minecraft:village (cached: this runs for every structure start attempt) */
    public static boolean isVillage(RegistryAccess access, Structure s) {
        return VILLAGE.computeIfAbsent(s, k -> access.registryOrThrow(Registries.STRUCTURE).wrapAsHolder(k).is(StructureTags.VILLAGE));
    }

    private record Sampled(Map<String, Integer> counts, Map<String, Holder<Biome>> holders, Holder<Biome> start) {}
    record SKey(int rs, int x, int z, int r) {}
    private static final Map<SKey, Sampled> SAMPLES = new ConcurrentHashMap<>();

    /**
     * Biomes under the footprint at the SURFACE, read at a fixed height near the build ceiling (MM-383). Above the terrain the climate depth is below 0,
     * which resolves to the depth-0 (surface) biome of that column and never to a cave biome, so no column height is needed: heights cost a full noise
     * column each (169 per site, for every village site Country Roads scans inside the spawn gate: 95+ min of one core on gen11). Cached per centre:
     * every structure type tried at one start shares it.
     */
    private static Sampled sample(ChunkGenerator gen, BiomeSource bs, RandomState rs, LevelHeightAccessor lha, int cx, int cz, int radius) {
        return SAMPLES.computeIfAbsent(new SKey(System.identityHashCode(rs), cx, cz, radius), k -> {
            Map<String, Holder<Biome>> holders = new HashMap<>();
            Map<String, Integer> counts = new HashMap<>();
            int qy = QuartPos.fromBlock(gen.getMinY() + gen.getGenDepth() - 8);
            for (int z = cz - radius; z <= cz + radius; z += STRIDE)
                for (int x = cx - radius; x <= cx + radius; x += STRIDE) {
                    Holder<Biome> h = bs.getNoiseBiome(QuartPos.fromBlock(x), qy, QuartPos.fromBlock(z), rs.sampler());
                    String id = h.unwrapKey().map(kk -> kk.location().toString()).orElse("?");
                    holders.putIfAbsent(id, h);
                    counts.merge(id, 1, Integer::sum);
                }
            Holder<Biome> start = bs.getNoiseBiome(QuartPos.fromBlock(cx), qy, QuartPos.fromBlock(cz), rs.sampler());
            holders.putIfAbsent(start.unwrapKey().map(kk -> kk.location().toString()).orElse("?"), start);
            return new Sampled(counts, holders, start);
        });
    }

    /**
     * The darker biome the village centred on block (x, z) takes, or null when nothing changes (one biome under it, nothing darker by the margin,
     * different ground family, nothing eligible, rule off). {@code self} is the structure type being tried: eligibility is per its structure set.
     */
    public static Decision decide(RegistryAccess access, ChunkGenerator gen, BiomeSource bs, RandomState rs, LevelHeightAccessor lha, Structure self, ChunkPos cp, int x, int z) {
        if (!VillageBiomeConfig.enabled() || RULE_OFF.get() || TradewindLib.forcedPlacement() || !isVillage(access, self)) return NONE_D;
        Key key = new Key(self, System.identityHashCode(rs), cp.x, cp.z, x, z);
        Object memo = MEMO.get(key);
        if (memo != null) { if (memo != SAME && ((Decision) memo).changesStart()) FIRED.add(cp.toLong()); return memo == SAME ? NONE_D : (Decision) memo; }
        Decision out = NONE_D;
        try {
            // our own towns pick their house style with Style.pick (Site.styleBiome), so a biome is eligible for them exactly when a style exists for it
            java.util.function.Predicate<Holder<Biome>> ok = own(access, self)
                    ? h -> Style.pick(access, h, RandomSource.create(0)) != null
                    : h -> eligibleFor(access, self, h);
            out = compute(gen, bs, rs, lha, x, z, ok);
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("two-biome village rule skipped at {}: {}", cp, e.toString());
        }
        if (out != null && out.changesStart()) FIRED.add(cp.toLong());
        if (MEMO.size() > 4096) MEMO.clear();
        if (SAMPLES.size() > 1024) SAMPLES.clear();
        Object prev = MEMO.putIfAbsent(key, out == null ? SAME : out);   // two threads may race to here; both computed the same pure answer, all return the stored one
        if (prev != null) return prev == SAME ? NONE_D : (Decision) prev;
        return out;
    }

    private static final java.util.Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    private static Decision compute(ChunkGenerator gen, BiomeSource bs, RandomState rs, LevelHeightAccessor lha, int x, int z,
                                    java.util.function.Predicate<Holder<Biome>> eligible) {
        VillageBiomes.Params p = VillageBiomeConfig.params();
        Sampled sm = sample(gen, bs, rs, lha, x, z, p.radius());
        if (sm.counts().size() < 2) return NONE_D;
        Map<String, Holder<Biome>> holders = sm.holders();
        String startId = sm.start().unwrapKey().map(k -> k.location().toString()).orElse("?");
        String pick = VillageBiomes.choose(sm.counts(), startId, id -> score(holders.get(id)), id -> eligible.test(holders.get(id)), p);
        if (pick.equals(startId)) {
            // nothing darker: the start biome stands, but a village over a second biome of the same ground still gets one colour (repaint only)
            int total = 0;
            for (int n : sm.counts().values()) total += n;
            final int tot = total;
            boolean other = sm.counts().entrySet().stream().anyMatch(e -> !e.getKey().equals(startId) && e.getValue() >= p.minShare() * tot
                    && (p.crossFamily() || VillageBiomes.family(e.getKey()).equals(VillageBiomes.family(startId))));
            return other ? new Decision(sm.start(), false) : NONE_D;
        }
        if (LOGGED.add(x + "," + z + ">" + pick))
            TradewindLib.LOGGER.info("two-biome village at {},{}: start biome {} -> {} (footprint samples {}; scores {})", x, z, startId, pick, new java.util.TreeMap<>(sm.counts()),
                    String.format("%s %.3f, %s %.3f", startId, score(sm.start()), pick, score(holders.get(pick))));
        return new Decision(holders.get(pick), true);
    }

    /**
     * The biome a town of our own (canal, bridge, windmill, ...) takes its house style from: the darker biome of its footprint around (x, z), or
     * {@code start} when the rule does not apply. Eligible = a village style exists for it ({@link Style#pick}).
     */
    public static Holder<Biome> effective(Structure.GenerationContext ctx, int x, int z, Holder<Biome> start) {
        if (!VillageBiomeConfig.enabled() || TradewindLib.forcedPlacement()) return start;
        try {
            RegistryAccess access = ctx.registryAccess();
            Decision d = compute(ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor(), x, z,
                    h -> Style.pick(access, h, RandomSource.create(0)) != null);
            if (d == null || !d.changesStart()) return start;
            TradewindLib.LOGGER.info("two-biome town at {},{}: style biome {} -> {}", x, z, start.getRegisteredName(), d.biome().getRegisteredName());
            return d.biome();
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("two-biome town rule skipped at {},{}: {}", x, z, e.toString());
            return start;
        }
    }

    // ---- the repaint --------------------------------------------------------------------------------------------------------------------

    private static boolean own(RegistryAccess access, Structure s) {
        ResourceLocation id = access.registryOrThrow(Registries.STRUCTURE).getKey(s);
        return id != null && isTownMod(id);
    }

    /**
     * During the {@code biomes} status of {@code chunk}: every valid village start that reaches it and takes a darker biome paints that biome over
     * the cells within {@code repaintFull} blocks of any of its pieces, fading out over {@code repaintMargin}. No-op for most chunks (no village start
     * references them). Never touches kept (older-world) chunks.
     */
    public static void repaint(ServerLevel level, ChunkGenerator gen, RandomState rs, StructureManager sm, ChunkAccess chunk) {
        if (!VillageBiomeConfig.enabled() || !VillageBiomeConfig.repaint() || chunk.getAllReferences().isEmpty()) return;
        RegistryAccess access = level.registryAccess();
        KeepGround kept = KeepGround.current();
        if (kept != null && kept.isKept(chunk.getPos().x, chunk.getPos().z)) return;
        List<StructureStart> starts = sm.startsForStructure(chunk.getPos(), s -> isVillage(access, s));
        if (starts.isEmpty()) return;
        VillageBiomes.Params p = VillageBiomeConfig.params();
        record Paint(Holder<Biome> biome, List<BoundingBox> boxes, long salt) {}
        List<Paint> paints = new ArrayList<>();
        for (StructureStart st : starts) {
            if (!st.isValid()) continue;
            Structure s = st.getStructure();
            int cx, cz;
            if (own(access, s)) { BlockPos c = st.getBoundingBox().getCenter(); cx = c.getX(); cz = c.getZ(); }
            else { cx = st.getChunkPos().getMiddleBlockX(); cz = st.getChunkPos().getMiddleBlockZ(); }
            Decision dec = decide(access, gen, gen.getBiomeSource(), rs, level, s, st.getChunkPos(), cx, cz);
            if (dec == null) continue;
            Holder<Biome> d = dec.biome();
            if (!s.biomes().contains(d)) continue;   // the village's own type is not D's style (a fallback village, or one generated before this rule): leave it
            List<BoundingBox> boxes = new ArrayList<>();
            for (StructurePiece pc : st.getPieces()) boxes.add(pc.getBoundingBox());
            paints.add(new Paint(d, boxes, st.getChunkPos().toLong()));
        }
        if (paints.isEmpty()) return;
        int minY = QuartPos.fromBlock(gen.getSeaLevel() - 24);
        int[] changed = {0};
        chunk.fillBiomesFromNoise((qx, qy, qz, sampler) -> {
            // read the biome straight from the section: ProtoChunk.getNoiseBiome refuses while the chunk's status is still below BIOMES
            Holder<Biome> old = chunk.getSection(chunk.getSectionIndexFromSectionY(QuartPos.toSection(qy))).getNoiseBiome(qx & 3, qy & 3, qz & 3);
            if (qy < minY) return old;
            int bx = QuartPos.toBlock(qx) + 2, bz = QuartPos.toBlock(qz) + 2;
            for (Paint pt : paints) {
                double d = Double.MAX_VALUE;
                for (BoundingBox b : pt.boxes()) {
                    int dx = Math.max(Math.max(b.minX() - bx, bx - b.maxX()), 0), dz = Math.max(Math.max(b.minZ() - bz, bz - b.maxZ()), 0);
                    d = Math.min(d, Math.max(dx, dz));
                    if (d == 0) break;
                }
                double w = VillageBiomes.repaintWeight(d, p);
                // rivers, beaches and sea inside the footprint keep their own biome (their ground and water are not the village's)
                if (w > 0 && (w >= 1 || hash(pt.salt(), qx, qz) < w) && sameGround(old, pt.biome())) {
                    if (!old.equals(pt.biome())) changed[0]++;
                    return pt.biome();
                }
            }
            return old;
        }, rs.sampler());
        if (changed[0] > 0) TradewindLib.LOGGER.debug("village biome repaint {}: {} cells -> {}", chunk.getPos(), changed[0], paints.get(0).biome().getRegisteredName());
    }

    private static boolean sameGround(Holder<Biome> a, Holder<Biome> b) {
        return VillageBiomes.family(a.unwrapKey().map(k -> k.location().toString()).orElse("?"))
                .equals(VillageBiomes.family(b.unwrapKey().map(k -> k.location().toString()).orElse("?")));
    }

    /** Stable pseudo-random in [0,1) per column, the same from every chunk that sees it. */
    static double hash(long salt, int qx, int qz) {
        long h = salt * 0x9E3779B97F4A7C15L ^ (long) qx * 0xC2B2AE3D27D4EB4FL ^ (long) qz * 0x165667B19E3779F9L;
        h ^= h >>> 33; h *= 0xFF51AFD7ED558CCDL; h ^= h >>> 33;
        return (h >>> 11) / (double) (1L << 53);
    }
}
