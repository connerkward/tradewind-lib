// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * {@code parallelOwnSites} (MM-383). The game decides one chunk after another where structures start. Our gorge bridges and rugged mines read thousands of ground
 * heights to find a site, up to 18 s each: on a new full-pack world 32 such searches held that lane for 163 of its first 290 seconds while eight of nine workers
 * had nothing to do. A chunk where one of ours may start is worked out on any free worker instead. Ours are asked from several threads already (road planning);
 * every other mod's structure is still made one at a time ({@link #OTHERS}), as in the plain game.
 */
public final class OwnSites {
    private OwnSites() {}

    public static final ReentrantLock OTHERS = new ReentrantLock();
    public static final AtomicLong CHUNKS = new AtomicLong();
    private static final Map<StructureSet, Boolean> SETS = new WeakHashMap<>();

    public static boolean own(String namespace) { return namespace.startsWith("tradewind_") || namespace.equals("ports") || namespace.equals("canaltowns"); }

    public static boolean own(Holder<Structure> h) { return h.unwrapKey().map(k -> own(k.location().getNamespace())).orElse(false); }

    private static synchronized boolean own(StructureSet s) {
        return SETS.computeIfAbsent(s, k -> k.structures().stream().anyMatch(e -> own(e.structure())));
    }

    /** May one of our structures start in this chunk? */
    public static boolean here(ServerLevel level, ChunkPos p) {
        ChunkGeneratorStructureState st = level.getChunkSource().getGeneratorState();
        for (Holder<StructureSet> h : st.possibleStructureSets()) {
            if (own(h.value()) && h.value().placement().isStructureChunk(st, p.x, p.z)) return true;
        }
        return false;
    }
}
