package io.github.connerkward.tradewindlib;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Would a rival structure really generate a start at a chunk its structure set placed it in? Decided without generating: the
 * structure's own biome gate (its {@code biomes} set at the chunk middle) and, for canal-towns' structures, their cheap
 * {@link CoarseExistence} (roll + biome-only site test). Third-party structures get the biome gate only. Deterministic, never
 * recursive (nothing here calls the veto), and memoised per (structure, seed, random state, chunk) in a bounded cache.
 */
public final class RivalExistence {
    private RivalExistence() {}

    record Key(Structure structure, long seed, int rs, long chunk) {}

    static final int MAX = 40_000;
    private static final Map<Key, Boolean> MEMO = new ConcurrentHashMap<>();

    /** Memoised decision: computes at most once per key; clears wholesale when the bound is hit (cheap, still correct). */
    static boolean memo(Key key, BooleanSupplier compute) {
        Boolean v = MEMO.get(key);
        if (v != null) return v;
        boolean r = compute.getAsBoolean();
        if (MEMO.size() >= MAX) MEMO.clear();
        MEMO.put(key, r);
        return r;
    }

    static int size() { return MEMO.size(); }
    static void clear() { MEMO.clear(); }

    /** True when the structure would generate at chunk pc (errors count as existing: never hide a real rival on a bug). */
    public static boolean exists(RegistryAccess access, ChunkGenerator gen, RandomState rs, long seed, ChunkPos pc, Structure s, LevelHeightAccessor lha) {
        return memo(new Key(s, seed, System.identityHashCode(rs), pc.toLong()), () -> {
            try {
                BiomeSource bs = gen.getBiomeSource();
                if (!biomeOk(bs, rs, gen, pc, s)) return false;
                if (s instanceof CoarseExistence c) {
                    var ctx = new Structure.GenerationContext(access, gen, bs, rs, null, seed, pc, lha, b -> true);
                    return c.coarseExists(ctx);
                }
                return true;
            } catch (RuntimeException e) {
                TradewindLib.LOGGER.debug("rival existence test failed for {}: {}", s, e.toString());
                return true;
            }
        });
    }

    /** The structure's own biome set at the chunk middle, at sea level (and 64 / -32 for the underground, where the biome differs). */
    static boolean biomeOk(BiomeSource bs, RandomState rs, ChunkGenerator gen, ChunkPos pc, Structure s) {
        int x = pc.getMiddleBlockX(), z = pc.getMiddleBlockZ();
        for (int y : new int[]{gen.getSeaLevel(), 64, -32}) {
            Holder<Biome> b = bs.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), rs.sampler());
            if (s.biomes().contains(b)) return true;
        }
        return false;
    }
}
