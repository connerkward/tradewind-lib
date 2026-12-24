// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.connerkward.tradewindlib.LongInts;
import io.github.connerkward.tradewindlib.NoiseCells;
import io.github.connerkward.tradewindlib.PredictedGround;
import io.github.connerkward.tradewindlib.WorldFacts;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;

/** Every ground height worked out from the seed is written down once ({@link WorldFacts}), whichever mod asks. Country Roads' predicted heights are neither read nor kept. */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class BaseHeightMixin {
    @org.spongepowered.asm.mixin.Unique private static final java.util.concurrent.atomic.AtomicLong CHECKED = new java.util.concurrent.atomic.AtomicLong();

    @WrapMethod(method = "getBaseHeight")
    private int tradewindlib$known(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState rs, Operation<Integer> original) {
        if (type != Heightmap.Types.OCEAN_FLOOR_WG && type != Heightmap.Types.WORLD_SURFACE_WG || PredictedGround.on()) return original.call(x, z, type, level, rs);
        ChunkGenerator g = (ChunkGenerator) (Object) this;   // a caller with a lower ceiling or a higher floor gets a clamped answer, which is only its own
        if (level.getMinBuildHeight() > g.getMinY() || level.getMaxBuildHeight() < g.getMinY() + g.getGenDepth()) return original.call(x, z, type, level, rs);
        WorldFacts f = WorldFacts.of(rs);
        LongInts t = type == Heightmap.Types.OCEAN_FLOOR_WG ? f.floor : f.surface;
        long k = LongInts.key(x, z);
        int v = t.get(k);
        if (v != LongInts.NONE) { WorldFacts.HITS.incrementAndGet(); return v; }
        v = original.call(x, z, type, level, rs);
        if (NoiseCells.CHECK) {
            int plain = NoiseCells.without(() -> original.call(x, z, type, level, rs));
            if (plain != v && NoiseCells.WRONG.incrementAndGet() <= 20) org.slf4j.LoggerFactory.getLogger("tradewind_lib").error("NOISE-CELL {} {} {}: {} but the game says {}", type, x, z, v, plain);
            long n = CHECKED.incrementAndGet();
            if (n % 20000 == 0) org.slf4j.LoggerFactory.getLogger("tradewind_lib").info("NOISE-CELL {} heights compared, {} differ; {} cells made, {} reused", n, NoiseCells.WRONG, NoiseCells.MADE, NoiseCells.REUSED);
        }
        WorldFacts.MISSES.incrementAndGet();
        t.put(k, v);
        return v;
    }
}
