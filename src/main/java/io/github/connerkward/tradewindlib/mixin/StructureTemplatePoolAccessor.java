package io.github.connerkward.tradewindlib.mixin;

import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The two element lists of a jigsaw pool: the weighted one it was read from and the flat one pieces are drawn from. */
@Mixin(value = StructureTemplatePool.class, remap = false)
public interface StructureTemplatePoolAccessor {
    @Accessor("rawTemplates") List<Pair<StructurePoolElement, Integer>> tradewind$raw();
    @Mutable @Accessor("rawTemplates") void tradewind$setRaw(List<Pair<StructurePoolElement, Integer>> raw);
    @Accessor("templates") ObjectArrayList<StructurePoolElement> tradewind$flat();
}
