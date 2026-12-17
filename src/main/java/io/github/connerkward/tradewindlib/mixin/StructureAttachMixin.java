package io.github.connerkward.tradewindlib.mixin;

import io.github.connerkward.tradewindlib.StartVeto;
import io.github.connerkward.tradewindlib.TradewindLib;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.chunk.StructureAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MM-D533: the start veto, run where a start is STORED, not where one particular method returns it. {@code Structure.generate} hooks miss
 * every start built by a subclass override or rescued by another mod's retry (see {@link StartVeto#guard}); this is the one call every generated
 * start passes through ({@code ChunkGenerator.tryGenerateStructure}). A vetoed start is simply not stored, as if generate had returned nothing.
 * Starts the generate hook already cleared are skipped (identity set in StartVeto).
 */
@Mixin(value = StructureManager.class, remap = false)
public abstract class StructureAttachMixin {
    @Shadow @Final private LevelAccessor level;

    @Inject(method = "setStartForStructure", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void ct$attachVeto(SectionPos pos, Structure structure, StructureStart start, StructureAccess access, CallbackInfo ci) {
        if (start == null || !start.isValid()) return;
        try {
            // during STRUCTURE_STARTS the manager is the ServerLevel's own; a WorldGenRegion's manager wraps the region
            ServerLevel sl = level instanceof ServerLevel s ? s : level instanceof WorldGenRegion r ? r.getLevel() : null;
            if (sl == null) return;
            ChunkGenerator gen = sl.getChunkSource().getGenerator();
            StructureStart out = StartVeto.guard(sl.registryAccess(), gen, gen.getBiomeSource(), sl.getChunkSource().randomState(), sl.getSeed(),
                    start.getChunkPos(), structure, start, sl);
            if (!out.isValid()) ci.cancel();
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("start veto (attach) skipped: {}", e.toString());
        }
    }
}
