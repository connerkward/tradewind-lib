package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.TradewindLib;
import io.github.connerkward.tradewindlib.VillageBiome;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MM-D587: a village that spans two biomes is built in the darker one ({@link StructureValidBiomeMixin}); when none of the darker biome's village types
 * fits the site (swamps are wet: the footprint water rules refuse most of them), the cell must not lose its village. After the set loop, if the rule fired
 * for this chunk and no village start was stored, the loop runs once more with the rule off: the village the start biome would have given. Deterministic,
 * and a chunk where the rule did not fire costs one hash lookup.
 */
@Mixin(value = ChunkGenerator.class, remap = false)
public abstract class CreateStructuresFallbackMixin {
    @Inject(method = "createStructures", at = @At("RETURN"), remap = false, require = 0)
    private void ct$fallback(RegistryAccess access, ChunkGeneratorStructureState state, StructureManager sm, ChunkAccess chunk, StructureTemplateManager tm, CallbackInfo ci) {
        try {
            if (!VillageBiome.takeFired(chunk.getPos())) return;
            for (StructureStart st : chunk.getAllStarts().values()) if (st.isValid() && VillageBiome.isVillage(access, st.getStructure())) return;
            TradewindLib.LOGGER.info("two-biome village at chunk {}: no village fits the darker biome here, trying the start biome's", chunk.getPos());
            try (var off = VillageBiome.ruleOff()) { ((ChunkGenerator) (Object) this).createStructures(access, state, sm, chunk, tm); }
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("two-biome village fallback skipped at {}: {}", chunk.getPos(), e.toString());
        }
    }
}
