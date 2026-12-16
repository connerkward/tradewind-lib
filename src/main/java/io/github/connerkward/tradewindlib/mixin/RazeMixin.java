package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.RazedGen;
import io.github.connerkward.tradewindlib.TradewindLib;
import net.minecraft.core.BlockPos;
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

/** Razed-village overlay. Runs after the Tradewind Lib start veto (higher priority value = later), as it did when both lived in one class. */
@Mixin(value = Structure.class, remap = false, priority = 1100)
public abstract class RazeMixin {
    /** Razed-village overlay (MM-D507 Q198 = B): see {@link RazedGen}. */
    @Inject(method = "generate", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void ct$raze(RegistryAccess access, ChunkGenerator gen, BiomeSource biomes, RandomState rs, StructureTemplateManager tm,
                         long seed, ChunkPos cp, int refs, LevelHeightAccessor lha, Predicate<Holder<Biome>> ok,
                         CallbackInfoReturnable<StructureStart> cir) {
        StructureStart start = cir.getReturnValue();
        if (start == null || !start.isValid()) return;
        try {
            StructureStart n = RazedGen.maybe((Structure) (Object) this, start, access, gen, rs, tm, seed, cp, refs, lha);
            if (n != null) cir.setReturnValue(n);
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("razed village overlay skipped: {}", e.toString());
        }
    }
}
