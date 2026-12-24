// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.connerkward.tradewindlib.OwnSites;
import io.github.connerkward.tradewindlib.RazedConfig;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;

/** A chunk where one of our structures may start leaves the single lane ({@link OwnSites}); noise and biomes are made off it in the same way. */
@Mixin(ChunkStatusTasks.class)
public abstract class StructureStartsStepMixin {
    @WrapMethod(method = "generateStructureStarts")
    private static CompletableFuture<ChunkAccess> tradewindlib$offLane(WorldGenContext ctx, ChunkStep step, StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
                                                                       Operation<CompletableFuture<ChunkAccess>> original) {
        if (!RazedConfig.parallelOwnSites() || !ctx.level().getServer().getWorldData().worldGenOptions().generateStructures() || !OwnSites.here(ctx.level(), chunk.getPos())) {
            return original.call(ctx, step, cache, chunk);
        }
        OwnSites.CHUNKS.incrementAndGet();
        return CompletableFuture.supplyAsync(() -> original.call(ctx, step, cache, chunk), Util.backgroundExecutor()).thenCompose(f -> f);
    }
}
