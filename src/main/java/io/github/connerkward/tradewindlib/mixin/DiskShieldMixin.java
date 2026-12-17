// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.CarveShield;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.DiskFeature;
import net.minecraft.world.level.levelgen.feature.configurations.DiskConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@link CarveShield}: a carve disk (air / water output) skips columns inside a structure piece box + 3. */
@Mixin(value = DiskFeature.class, remap = false)
public abstract class DiskShieldMixin {
    @Inject(method = "placeColumn", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void tw$carveShield(DiskConfiguration cfg, WorldGenLevel level, RandomSource random, int maxY, int minY, BlockPos.MutableBlockPos pos,
                                CallbackInfoReturnable<Boolean> cir) {
        if (CarveShield.blocks(level, cfg, pos.getX(), pos.getZ(), minY + 1)) cir.setReturnValue(false);
    }
}
