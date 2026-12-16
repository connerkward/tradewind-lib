package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.mixin.StructurePlacementAccessor;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Game-side half of the major-structure spacing rule: finds the major structure sets whose placement lands within range. */
public final class MajorSpacingScan {
    private MajorSpacingScan() {}

    private static final Map<RandomState, ChunkGeneratorStructureState> STATES = new WeakHashMap<>();

    private static synchronized ChunkGeneratorStructureState state(RegistryAccess access, ChunkGenerator gen, RandomState rs, long seed) {
        return STATES.computeIfAbsent(rs, k -> gen.createState(access.lookupOrThrow(Registries.STRUCTURE_SET), rs, seed));
    }

    private static MajorSpacing.Entry entryOf(Holder<StructureSet> set, StructurePlacement pl, MajorMatcher majors, String id,
                                              java.util.function.Predicate<Structure> exists) {
        int best = -1;
        boolean allUnder = true;
        String bestId = null;
        for (var e : set.value().structures()) {
            var key = e.structure().unwrapKey();
            if (key.isEmpty()) continue;
            if (exists != null && !exists.test(e.structure().value())) continue;
            String sid = key.get().location().toString();
            int p = majors.priority(sid);
            if (p >= 0 && (best < 0 || p < best)) { best = p; bestId = sid; }
            GenerationStep.Decoration step = e.structure().value().step();
            if (step != GenerationStep.Decoration.UNDERGROUND_STRUCTURES && step != GenerationStep.Decoration.UNDERGROUND_DECORATION
                    && step != GenerationStep.Decoration.UNDERGROUND_ORES) allUnder = false;
        }
        if (best < 0) return null;
        return new MajorSpacing.Entry(best, ((StructurePlacementAccessor) pl).ct$salt(), bestId, allUnder);
    }

    /** @return true to veto the start of structure ownId at chunk cp. */
    public static boolean veto(RegistryAccess access, ChunkGenerator gen, RandomState rs, long seed, ChunkPos cp, Structure self, String ownId,
                               net.minecraft.world.level.LevelHeightAccessor lha) {
        return blocker(access, gen, rs, seed, cp, self, ownId, lha) != null;
    }

    /** @return "id@chunkDistance" of the major structure that vetoes the start of ownId at cp, or null to keep it. */
    public static String blocker(RegistryAccess access, ChunkGenerator gen, RandomState rs, long seed, ChunkPos cp, Structure self, String ownId,
                                 net.minecraft.world.level.LevelHeightAccessor lha) {
        VetoSettings cfg = TradewindLib.settings();
        if (cfg == null) return null;
        MajorMatcher majors = MajorMatcher.of(cfg.majorStructureSpacing());
        int ownPri = majors.priority(ownId);
        if (ownPri < 0) return null;
        int surf = cfg.majorSpacingChunks(), under = cfg.majorSpacingUndergroundChunks();
        ChunkGeneratorStructureState st = state(access, gen, rs, seed);
        // own set entry
        MajorSpacing.Entry own = null;
        Holder<StructureSet> ownSet = null;
        for (Holder<StructureSet> set : st.possibleStructureSets()) {
            for (var e : set.value().structures()) {
                if (e.structure().value() == self) { ownSet = set; own = entryOf(set, set.value().placement(), majors, ownId, null); }
            }
            if (own != null) break;
        }
        if (own == null) return null;
        // the generating structure itself may rank differently from the set's best; use its own priority
        own = new MajorSpacing.Entry(ownPri, own.salt(), ownId, own.underground());
        int range = Math.max(surf, under);
        List<MajorSpacing.Rival> rivals = new ArrayList<>();
        for (Holder<StructureSet> set : st.possibleStructureSets()) {
            if (set == ownSet) continue;
            StructurePlacement pl = set.value().placement();
            if (!(pl instanceof RandomSpreadStructurePlacement rsp)) continue;
            if (entryOf(set, pl, majors, null, null) == null) continue;
            int sp = rsp.spacing();
            int gx0 = Math.floorDiv(cp.x - range, sp) - 1, gx1 = Math.floorDiv(cp.x + range, sp) + 1;
            int gz0 = Math.floorDiv(cp.z - range, sp) - 1, gz1 = Math.floorDiv(cp.z + range, sp) + 1;
            for (int gx = gx0; gx <= gx1; gx++) for (int gz = gz0; gz <= gz1; gz++) {
                ChunkPos pc = rsp.getPotentialStructureChunk(seed, gx * sp, gz * sp);
                int d = Math.max(Math.abs(pc.x - cp.x), Math.abs(pc.z - cp.z));
                if (d > range || !pl.isStructureChunk(st, pc.x, pc.z)) continue;
                // a placement is only a rival when one of its major structures would really generate there (no ghosts)
                MajorSpacing.Entry en = entryOf(set, pl, majors, null, st2 -> RivalExistence.exists(access, gen, rs, seed, pc, st2, lha));
                if (en == null) continue;
                rivals.add(new MajorSpacing.Rival(en, d));
            }
        }
        MajorSpacing.Rival r = MajorSpacing.blocker(own, rivals, surf, under);
        return r == null ? null : r.entry().id() + "@" + r.chunkDistance() + "ch";
    }
}
