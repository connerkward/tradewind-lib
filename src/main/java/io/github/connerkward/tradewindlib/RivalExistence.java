package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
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

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

/**
 * Would a rival structure really generate a start at a chunk its structure set placed it in? Decided without generating: the
 * structure's own biome gate (its {@code biomes} set at the chunk middle), its {@link CoarseExistence} test when it has one
 * (canal-towns, windmill hill, cliff villages) and, when Lithostitched has given it a spawn condition (a {@code DelegatingStructure},
 * e.g. island-pois' {@code joshie:village_ocean}), that condition at the chunk middle. Other third-party structures get the biome gate
 * only. Deterministic, never recursive (nothing here calls the veto), and memoised per (structure, seed, random state, chunk) in a
 * bounded cache. gen8 (docs/experiments/2026-12-16-gen8-few-towns.md): biome-only rivals vetoed 47 real towns for starts that never generated.
 */
public final class RivalExistence {
    private RivalExistence() {}

    record Key(Structure structure, long seed, int rs, long chunk) {}

    static final int MAX = 40_000;
    private static final Map<Key, FutureTask<Boolean>> MEMO = new ConcurrentHashMap<>();

    /**
     * Memoised decision: computes exactly once per key even when several Country Roads scan threads ask at once (the first caller runs it, the others
     * wait for its answer; the map only ever holds the cheap task, never a bin lock around the compute, so a compute may itself touch the map).
     * Clears wholesale when the bound is hit (cheap, still correct: pure function of the key).
     */
    static boolean memo(Key key, BooleanSupplier compute) {
        FutureTask<Boolean> task = MEMO.get(key);
        if (task == null) {
            if (MEMO.size() >= MAX) MEMO.clear();
            FutureTask<Boolean> mine = new FutureTask<>(compute::getAsBoolean);
            task = MEMO.putIfAbsent(key, mine);
            if (task == null) {
                task = mine;
                mine.run();
            }
        }
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            MEMO.remove(key, task);
            return compute.getAsBoolean();
        } catch (ExecutionException e) {
            MEMO.remove(key, task);   // a failed compute is not remembered
            if (e.getCause() instanceof RuntimeException re) throw re;
            if (e.getCause() instanceof Error er) throw er;
            throw new IllegalStateException(e.getCause());
        }
    }

    static int size() { return MEMO.size(); }
    static void clear() { MEMO.clear(); }

    /** True when the structure would generate at chunk pc (errors count as existing: never hide a real rival on a bug). */
    public static boolean exists(RegistryAccess access, ChunkGenerator gen, RandomState rs, long seed, ChunkPos pc, Structure s, LevelHeightAccessor lha) {
        return memo(new Key(s, seed, System.identityHashCode(rs), pc.toLong()), () -> {
            var id = PredictedGround.on() ? null : access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(s);
            LongInts known = id == null ? null : WorldFacts.of(rs).table("starts " + id);
            int before = known == null ? LongInts.NONE : known.get(pc.toLong());
            if (before != LongInts.NONE) return before == 1;
            try {
                BiomeSource bs = gen.getBiomeSource();
                if (!biomeOk(bs, rs, gen, pc, s)) { if (known != null) known.put(pc.toLong(), 0); return false; }
                var ctx = new Structure.GenerationContext(access, gen, bs, rs, null, seed, pc, lha, b -> true);
                Structure inner = Litho.wraps(s) ? Litho.delegate(s) : s;
                boolean settled = !(inner instanceof CoarseExistence c) || c.settled(ctx);   // asked first: an answer begun before the streams were known is not final
                boolean yes = beyondBiome(s, ctx, new BlockPos(pc.getMiddleBlockX(), gen.getSeaLevel(), pc.getMiddleBlockZ()));
                if (known != null && settled) known.put(pc.toLong(), yes ? 1 : 0);
                return yes;
            } catch (RuntimeException e) {
                TradewindLib.LOGGER.debug("rival existence test failed for {}: {}", s, e.toString());
                return true;
            }
        });
    }

    /**
     * The tests past the biome gate: a Lithostitched spawn condition, then the (unwrapped) structure's own coarse test. The spawn condition is
     * tested at the start's position; a jigsaw start sits within its start piece of the chunk corner, so the chunk middle {@code at} stands in for
     * it (the island-pois conditions read heights 48+ blocks apart, coarser than that offset).
     */
    static boolean beyondBiome(Structure s, Structure.GenerationContext ctx, BlockPos at) {
        Structure inner = s;
        if (Litho.wraps(s)) {
            if (!Litho.conditionOk(s, ctx, at)) return false;
            inner = Litho.delegate(s);
        }
        return !(inner instanceof CoarseExistence c) || c.coarseExists(ctx);
    }

    /**
     * Lithostitched's {@code set_structure_spawn_condition} swaps the registered structure for a {@code DelegatingStructure} whose
     * findValidGenerationPoint keeps a start only when its {@code PlacementCondition} holds at the start. Reflection: the library has no
     * compile dependency on Lithostitched (1.8.1 API: DelegatingStructure#config()#spawnCondition(), #delegate(), PlacementCondition#test(GenerationContext, BlockPos)).
     */
    static final class Litho {
        static final String DELEGATING = "dev.worldgen.lithostitched.worldgen.structure.DelegatingStructure";
        private static volatile Method config, delegate, spawnCondition, test;

        static boolean wraps(Structure s) { return s != null && s.getClass().getName().equals(DELEGATING); }

        private static void bind(Structure s) throws ReflectiveOperationException {
            if (test != null) return;
            Class<?> c = s.getClass();
            config = c.getMethod("config");
            delegate = c.getMethod("delegate");
            spawnCondition = config.getReturnType().getMethod("spawnCondition");
            Class<?> pc = Class.forName("dev.worldgen.lithostitched.api.worldgen.placementcondition.PlacementCondition", false, c.getClassLoader());
            test = pc.getMethod("test", Structure.GenerationContext.class, BlockPos.class);
        }

        static Structure delegate(Structure s) {
            try { bind(s); return (Structure) delegate.invoke(s); }
            catch (ReflectiveOperationException e) { throw new IllegalStateException("lithostitched delegate", e); }
        }

        /** True when the structure has no spawn condition or it holds at pos. */
        static boolean conditionOk(Structure s, Structure.GenerationContext ctx, BlockPos pos) {
            try {
                bind(s);
                Optional<?> cond = (Optional<?>) spawnCondition.invoke(config.invoke(s));
                return cond.isEmpty() || (Boolean) test.invoke(cond.get(), ctx, pos);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("lithostitched spawn condition", e); }
        }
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
