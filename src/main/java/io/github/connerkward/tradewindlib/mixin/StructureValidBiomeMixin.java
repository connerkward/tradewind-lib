package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.TradewindLib;
import io.github.connerkward.tradewindlib.VillageBiome;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Predicate;

/**
 * MM-D587: a village that spans two biomes is built in the darker one. {@code Structure.findValidGenerationPoint} judges the structure type by the biome at
 * its start point; for a village (#minecraft:village) whose footprint holds a darker biome of the same ground family, the judged biome is that darker one
 * instead. The village type is then drawn the usual way from the structure set (a type that does not take the darker biome is rejected and the next is
 * tried), so no piece is rewritten and nothing is cleaned up afterwards. {@code StructureCheck} (locate, references) goes through the same method, so it agrees.
 */
@Mixin(value = Structure.class, remap = false)
public abstract class StructureValidBiomeMixin {
    @ModifyVariable(method = "findValidGenerationPoint", at = @At("HEAD"), argsOnly = true, remap = false, require = 0)
    private Structure.GenerationContext ct$darkerBiome(Structure.GenerationContext ctx) {
        try {
            Structure self = (Structure) (Object) this;
            ChunkPos cp = ctx.chunkPos();
            VillageBiome.Decision dec = VillageBiome.decide(ctx.registryAccess(), ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor(), self, cp,
                    cp.getMiddleBlockX(), cp.getMiddleBlockZ());
            if (dec == null || !dec.changesStart()) return ctx;
            Holder<Biome> d = dec.biome();
            Predicate<Holder<Biome>> orig = ctx.validBiome();
            return new Structure.GenerationContext(ctx.registryAccess(), ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(),
                    ctx.structureTemplateManager(), ctx.random(), ctx.seed(), cp, ctx.heightAccessor(), b -> orig.test(d));
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("two-biome village rule skipped: {}", e.toString());
            return ctx;
        }
    }
}
