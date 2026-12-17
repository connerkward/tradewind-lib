package io.github.connerkward.tradewindlib;

import dev.worldgen.lithostitched.api.worldgen.placementcondition.PlacementCondition;
import dev.worldgen.lithostitched.worldgen.structure.DelegatingConfig;
import dev.worldgen.lithostitched.worldgen.structure.DelegatingStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RivalExistenceTest {
    @Test void memoComputesOncePerKey() {
        RivalExistence.clear();
        AtomicInteger n = new AtomicInteger();
        var k = new RivalExistence.Key(null, 1L, 2, 3L);
        assertFalse(RivalExistence.memo(k, () -> { n.incrementAndGet(); return false; }));
        assertFalse(RivalExistence.memo(k, () -> { n.incrementAndGet(); return true; }));
        assertEquals(1, n.get());
        assertTrue(RivalExistence.memo(new RivalExistence.Key(null, 1L, 2, 4L), () -> true));
    }

    @Test void memoIsBounded() {
        RivalExistence.clear();
        for (int i = 0; i < RivalExistence.MAX * 2 + 5; i++) RivalExistence.memo(new RivalExistence.Key(null, 0L, 0, i), () -> true);
        assertTrue(RivalExistence.size() <= RivalExistence.MAX);
    }

    @Test void ghostRivalDoesNotVeto() {
        // a rival that does not exist is simply left out of the list handed to MajorSpacing: no veto
        var own = new MajorSpacing.Entry(0, 5, "a:town", false);
        var ghost = new MajorSpacing.Entry(0, 1, "a:bridge", false);
        assertTrue(MajorSpacing.veto(own, java.util.List.of(new MajorSpacing.Rival(ghost, 2)), 8, 8));
        assertFalse(MajorSpacing.veto(own, java.util.List.of(), 8, 8));
    }

    /** A plain third-party structure (biome gate only), or one with a coarse test answering {@code coarse}. */
    static Structure plain() {
        return new Structure(new Structure.StructureSettings(HolderSet.direct(), Map.of(), GenerationStep.Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE)) {
            @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) { return Optional.empty(); }
            @Override public StructureType<?> type() { return null; }
        };
    }

    static final class Coarse extends Structure implements CoarseExistence {
        final boolean answer;
        Coarse(boolean answer) { super(new StructureSettings(HolderSet.direct(), Map.of(), GenerationStep.Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE)); this.answer = answer; }
        @Override public boolean coarseExists(GenerationContext ctx) { return answer; }
        @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) { return Optional.empty(); }
        @Override public StructureType<?> type() { return null; }
    }

    static Structure litho(Structure inner, PlacementCondition c) { return new DelegatingStructure(inner, new DelegatingConfig(Optional.ofNullable(c))); }

    @Test void lithostitchedSpawnConditionDecides() {
        // gen8: joshie:village_ocean (island-pois puts a Lithostitched condition on it) vetoed village_plains at -225,1648 from 5 chunks, and never
        // generated. Before 0.7.9 a rival past its biome gate always existed; now its spawn condition must hold too.
        BlockPos at = new BlockPos(8, 63, 8);
        BlockPos[] seen = new BlockPos[1];
        assertFalse(RivalExistence.beyondBiome(litho(plain(), (ctx, p) -> { seen[0] = p; return false; }), null, at), "condition fails: a ghost, not a rival");
        assertEquals(at, seen[0], "tested at the start chunk's middle");
        assertTrue(RivalExistence.beyondBiome(litho(plain(), (ctx, p) -> true), null, at), "condition holds: a rival");
        assertTrue(RivalExistence.beyondBiome(litho(plain(), null), null, at), "no condition: the biome gate alone");
        assertTrue(RivalExistence.beyondBiome(plain(), null, at), "unwrapped third-party structure: biome gate alone, as before");
    }

    @Test void wrappedCoarseStructureStillAsksItsCoarseTest() {
        BlockPos at = new BlockPos(8, 63, 8);
        assertFalse(RivalExistence.beyondBiome(litho(new Coarse(false), (ctx, p) -> true), null, at));
        assertTrue(RivalExistence.beyondBiome(litho(new Coarse(true), (ctx, p) -> true), null, at));
        assertFalse(RivalExistence.beyondBiome(new Coarse(false), null, at));
    }
}
