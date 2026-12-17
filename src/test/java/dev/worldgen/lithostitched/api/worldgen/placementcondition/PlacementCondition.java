// Conner Ward via Opus 5.5 2026
package dev.worldgen.lithostitched.api.worldgen.placementcondition;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Test stand-in for Lithostitched 1.8.1's PlacementCondition (same name and the one method RivalExistence calls). */
public interface PlacementCondition {
    boolean test(Structure.GenerationContext ctx, BlockPos pos);
}
