package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.TradewindLib;
import io.github.connerkward.tradewindlib.WallGen;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

/** Village walls (MM-D628): see {@link WallGen}. Runs after the start veto and the razed-village overlay (higher priority value = later), so a vetoed or razed start is never walled. */
@Mixin(value = Structure.class, remap = false, priority = 1200)
public abstract class WallMixin {
    @Inject(method = "generate", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void ct$wall(RegistryAccess access, ChunkGenerator gen, BiomeSource biomes, RandomState rs, StructureTemplateManager tm,
                         long seed, ChunkPos cp, int refs, LevelHeightAccessor lha, Predicate<Holder<Biome>> ok,
                         CallbackInfoReturnable<StructureStart> cir) {
        StructureStart start = cir.getReturnValue();
        if (start != null && start.isValid() && String.valueOf(access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey((Structure) (Object) this)).contains("village"))
            TradewindLib.LOGGER.info("wall hook entry: {} at {} cancelled={} valid={} return={}", access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey((Structure) (Object) this), cp, cir.isCancelled(), start.isValid(), start.getClass().getSimpleName());
        if (start == null || !start.isValid()) return;
        try {
            StructureStart n = WallGen.maybe((Structure) (Object) this, start, access, gen, rs, seed, cp, refs, lha);
            if (n != null) cir.setReturnValue(n);
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("village wall skipped at {}: {}", cp, e.toString());
        }
    }
}
