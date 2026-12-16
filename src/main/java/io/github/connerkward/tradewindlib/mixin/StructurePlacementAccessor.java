package io.github.connerkward.tradewindlib.mixin;

import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = StructurePlacement.class, remap = false)
public interface StructurePlacementAccessor {
    @Invoker("salt")
    int ct$salt();
}
