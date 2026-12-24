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
            if (!out.isValid()) { ci.cancel(); return; }
            // MM-626: the start lost its houses on water: store the shorter one instead (it is vetted, so this hook runs once more for walls and ruins only)
            if (out != start) { ((net.minecraft.world.level.StructureManager) (Object) this).setStartForStructure(pos, structure, out, access); ci.cancel(); return; }
            // MM-407: village walls run here too. A start another mod rebuilds or retries never returns through Structure.generate's RETURN handlers (1840,384:
            // site rules ran through this attach hook, the wall handler never entered), so the wall pass is attached where the start is stored. A start that
            // already has its wall (or was walled by the generate hook) is left alone by WallGen.maybe; the wall start is stored in place of this one.
            StructureStart walled = io.github.connerkward.tradewindlib.WallGen.maybe(structure, out, sl.registryAccess(), gen, sl.getChunkSource().randomState(), sl.getSeed(),
                    out.getChunkPos(), out.getReferences(), sl);
            if (walled != null) { ((net.minecraft.world.level.StructureManager) (Object) this).setStartForStructure(pos, structure, walled, access); ci.cancel(); return; }
            // MM-487: same for the razed-village overlay (RazedGen skips a start that already has its ruin pass, so the generate hook and this one never double-raze)
            StructureStart razed = io.github.connerkward.tradewindlib.RazedGen.maybe(structure, out, sl.registryAccess(), gen, sl.getChunkSource().randomState(),
                    sl.getServer().getStructureManager(), sl.getSeed(), out.getChunkPos(), out.getReferences(), sl);
            if (razed != null) { ((net.minecraft.world.level.StructureManager) (Object) this).setStartForStructure(pos, structure, razed, access); ci.cancel(); }
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.warn("start veto (attach) skipped: {}", e.toString());
        }
    }
}
