// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.connerkward.tradewindlib.NoiseCells;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** One ground height after another out of the same 4x4 cell works the cell out once ({@link NoiseCells}). */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseCellsMixin {
    @WrapOperation(method = "iterateNoiseColumn", require = 1, at = @At(value = "NEW", target = "(ILnet/minecraft/world/level/levelgen/RandomState;IILnet/minecraft/world/level/levelgen/NoiseSettings;Lnet/minecraft/world/level/levelgen/DensityFunctions$BeardifierOrMarker;Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;Lnet/minecraft/world/level/levelgen/blending/Blender;)Lnet/minecraft/world/level/levelgen/NoiseChunk;"))
    private NoiseChunk tradewindlib$kept(int cells, RandomState rs, int x, int z, NoiseSettings shape, DensityFunctions.BeardifierOrMarker beard, NoiseGeneratorSettings settings,
                                         Aquifer.FluidPicker fluids, Blender blender, Operation<NoiseChunk> original) {
        return NoiseCells.get(this, rs, x, z, shape, () -> original.call(cells, rs, x, z, shape, beard, settings, fluids, blender));
    }

    @WrapOperation(method = "iterateNoiseColumn", require = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;initializeForFirstCellX()V"))
    private void tradewindlib$onceA(NoiseChunk n, Operation<Void> original) { if (NoiseCells.empty(n)) original.call(n); }

    @WrapOperation(method = "iterateNoiseColumn", require = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;advanceCellX(I)V"))
    private void tradewindlib$onceB(NoiseChunk n, int i, Operation<Void> original) {
        if (!NoiseCells.empty(n)) return;
        original.call(n, i);
        NoiseCells.filled(n);
    }

    /** The cell stays open for the next block in it. */
    @WrapOperation(method = "iterateNoiseColumn", require = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;stopInterpolation()V"))
    private void tradewindlib$stop(NoiseChunk n, Operation<Void> original) { NoiseCells.close(n); }
}
