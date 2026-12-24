package io.github.connerkward.tradewindlib;

import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * A structure that can say, cheaply and deterministically, whether it would generate a start in a chunk: its own roll plus the
 * biome-only (or at most a few height samples) part of its site test. Used by the major-spacing rule so a rival counts only when it
 * really generates (no ghost rivals). The context is built with a null template manager; implementations must not touch it.
 */
public interface CoarseExistence {
    boolean coarseExists(Structure.GenerationContext ctx);

    /** Is that answer final? False while something it needs (the planned streams) is not known yet: the answer is then used but not saved with the world. */
    default boolean settled(Structure.GenerationContext ctx) { return true; }
}
