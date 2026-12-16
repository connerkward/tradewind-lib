package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.StartVeto;
import io.github.connerkward.tradewindlib.TradewindLib;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

/**
 * Generic structure-start veto (Conner 2026-12-15): a valid start is turned into INVALID_START when
 * (a) the structure is listed in oceanAdjacentStructures and no #minecraft:is_ocean biome lies within 16 blocks at sea level, or
 * (b) noFloatOnWater: a surface_structures structure with terrain_adaptation none (not matching the allow regex) would sit over water.
 */
@Mixin(value = Structure.class, remap = false)
public abstract class StructureGenerateMixin {
    @Inject(method = "generate", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void ct$veto(RegistryAccess access, ChunkGenerator gen, BiomeSource biomes, RandomState rs, StructureTemplateManager tm,
                         long seed, ChunkPos cp, int refs, LevelHeightAccessor lha, Predicate<Holder<Biome>> ok,
                         CallbackInfoReturnable<StructureStart> cir) {
        StructureStart start = cir.getReturnValue();
        if (start == null || !start.isValid()) return;
        try {
            Structure self = (Structure) (Object) this;
            String why = StartVeto.check(access, gen, biomes, rs, seed, cp, self, start::getBoundingBox, lha);
            if (why != null) {
                var key = access.registryOrThrow(Registries.STRUCTURE).getKey(self);
                TradewindLib.LOGGER.info("start veto: {} at {} {}", key, start.getBoundingBox().getCenter(), why);   // why ends with [rule=...; blocker=<structure id@chunks | kept-area | ->]
                cir.setReturnValue(StructureStart.INVALID_START);
            }
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("start veto skipped: {}", e.toString());
        }
    }
}
