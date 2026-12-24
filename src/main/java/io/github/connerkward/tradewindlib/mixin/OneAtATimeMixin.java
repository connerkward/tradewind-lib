// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.connerkward.tradewindlib.OwnSites;
import io.github.connerkward.tradewindlib.RazedConfig;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Structures of other mods and the game are made one at a time, also when several chunks work out their starts at once: some keep notes in static fields (strongholds). */
@Mixin(ChunkGenerator.class)
public abstract class OneAtATimeMixin {
    @WrapOperation(method = "tryGenerateStructure", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/Structure;generate(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;JLnet/minecraft/world/level/ChunkPos;ILnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Predicate;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"))
    private StructureStart tradewindlib$oneAtATime(Structure s, RegistryAccess ra, ChunkGenerator g, BiomeSource b, RandomState r, StructureTemplateManager t, long seed, ChunkPos p, int refs,
                                                   LevelHeightAccessor h, Predicate<Holder<Biome>> ok, Operation<StructureStart> original, @Local(argsOnly = true) StructureSet.StructureSelectionEntry entry) {
        if (!RazedConfig.parallelOwnSites() || OwnSites.own(entry.structure())) return original.call(s, ra, g, b, r, t, seed, p, refs, h, ok);
        OwnSites.OTHERS.lock();
        try { return original.call(s, ra, g, b, r, t, seed, p, refs, h, ok); } finally { OwnSites.OTHERS.unlock(); }
    }
}
