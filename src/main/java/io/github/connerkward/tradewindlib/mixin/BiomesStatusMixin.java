package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.TradewindLib;
import io.github.connerkward.tradewindlib.VillageBiome;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * MM-D587: right after a chunk's {@code biomes} status, before noise, surface and features read them, the biome under every village that takes a darker
 * biome is set to it ({@link VillageBiome#repaint}). The chunk is still generating: terrain, surface rules and decoration all see the final biome, so
 * there is no pass over finished chunks.
 */
@Mixin(value = ChunkStatusTasks.class, remap = false)
public abstract class BiomesStatusMixin {
    @Inject(method = "generateBiomes", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void ct$repaint(WorldGenContext ctx, ChunkStep step, StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
                                   CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        ServerLevel level = ctx.level();
        cir.setReturnValue(cir.getReturnValue().thenApply(c -> {
            try {
                // the same region the vanilla task builds: starts of neighbouring chunks are read through it, never through the ServerLevel (which would wait on the main thread)
                net.minecraft.server.level.WorldGenRegion region = new net.minecraft.server.level.WorldGenRegion(level, cache, step, chunk);
                VillageBiome.repaint(level, ctx.generator(), level.getChunkSource().randomState(), level.structureManager().forWorldGenRegion(region), c);
            } catch (RuntimeException e) {
                TradewindLib.LOGGER.warn("village biome repaint skipped at {}: {}", c.getPos(), e.toString());
            }
            return c;
        }));
    }
}
