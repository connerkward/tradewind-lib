// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.RazedConfig;
import io.github.connerkward.tradewindlib.streams.StreamsKeepBand;
import io.github.connerkward.tradewindlib.streams.StreamsSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@link StreamsKeepBand}: Streams Reflowing features are not placed in chunks within {@code streamKeepBand} chunks of the keep. Vanilla target only.
 *  Also marks the running feature for {@link StreamsSupport} (see {@link StreamsSupportMixin}). */
@Mixin(value = ConfiguredFeature.class, remap = false)
public abstract class StreamsKeepBandMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void tw$streamsKeepBand(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        ResourceLocation id = BuiltInRegistries.FEATURE.getKey(((ConfiguredFeature<?, ?>) (Object) this).feature());
        boolean streams = id != null && StreamsKeepBand.NAMESPACE.equals(id.getNamespace());
        StreamsSupport.enter(level, streams);   // popped at RETURN, also when cancelled here
        if (!streams) return;
        boolean overworld = level.getLevel().dimension() == Level.OVERWORLD;
        if (StreamsKeepBand.skip(id.getNamespace(), overworld, pos.getX(), pos.getZ(), RazedConfig.STREAM_KEEP_BAND.get())) cir.setReturnValue(false);
    }

    @Inject(method = "place", at = @At("RETURN"), remap = false, require = 1)
    private void tw$streamsSupportExit(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        StreamsSupport.exit();
    }
}
