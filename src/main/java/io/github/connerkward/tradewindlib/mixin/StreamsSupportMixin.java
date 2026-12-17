// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.streams.StreamsSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@link StreamsSupport}: a Streams feature's water write is dropped when the block under it is air. */
@Mixin(value = WorldGenRegion.class, remap = false)
public abstract class StreamsSupportMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"),
            cancellable = true, remap = false, require = 1)
    private void tw$streamsSupport(BlockPos pos, BlockState state, int flags, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        WorldGenRegion self = (WorldGenRegion) (Object) this;
        if (!StreamsSupport.active(self) || !state.getFluidState().is(FluidTags.WATER)) return;
        try {
            BlockPos below = pos.below();
            if (!self.hasChunk(below.getX() >> 4, below.getZ() >> 4)) return;
            if (StreamsSupport.drop(true, true, self.getBlockState(below).isAir())) {
                StreamsSupport.dropped(pos.getX(), pos.getY(), pos.getZ(), self.getBlockState(pos));
                cir.setReturnValue(false);
            }
        } catch (RuntimeException e) {
            // unreadable neighbour: leave the write to Streams
        }
    }
}
