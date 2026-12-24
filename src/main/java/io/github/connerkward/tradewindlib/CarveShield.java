// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.configurations.DiskConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.tags.FluidTags;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Carve shield (river port fix 2026-12-16): a disk feature that turns terrain into AIR or WATER (Navigable Rivers' {@code wythers:terrain/carver/river}
 * and {@code river_water}, inside WWOO; any other "carve" disk) yields to structure pieces, the way Streams Reflowing's carver already does: no column
 * within {@link #MARGIN} blocks (x/z) of a piece's bounding box is carved, unless the piece tops out below the disk's band (a buried structure under a
 * river bed is not shielded). Those disks run at feature step 0 from real blocks, after every structure start was fixed from noise heights, and they
 * do not look at structures: a river port planned on a bank flush with the river (noise top = sea - 1) had the bank eaten 22 blocks wide and its
 * waterfront row stood in the river (river-port world, town 87,72). Ordinary disks (sand, clay, gravel) are untouched.
 */
public final class CarveShield {
    private CarveShield() {}

    /** Blocks around a piece box that stay uncarved (Streams Reflowing uses the same 3). */
    public static final int MARGIN = 3;
    /** Kill switch for experiments only: -Dtradewind.carveShield=false. */
    static final boolean ON = !"false".equals(System.getProperty("tradewind.carveShield"));

    /** Pure: is column (x, z) of a disk band whose lowest carved y is {@code bandMin} inside one of the boxes {minX,minY,minZ,maxX,maxY,maxZ} + margin? */
    public static boolean shielded(List<int[]> boxes, int x, int z, int bandMin, int margin) {
        for (int[] b : boxes) {
            if (b[4] < bandMin) continue;   // the structure tops out below the band: a buried piece does not stop a river bed
            if (x >= b[0] - margin && x <= b[3] + margin && z >= b[2] - margin && z <= b[5] + margin) return true;
        }
        return false;
    }

    /** By identity: hashing a disk's whole rule tree for every column took longer than carving it (MM-383). */
    private static final Map<DiskConfiguration, Boolean> CARVES = new com.google.common.collect.MapMaker().weakKeys().makeMap();

    /** A disk whose output (fallback or any rule) is a fixed air or water state. Weighted / random providers are never carves. */
    public static boolean carves(DiskConfiguration cfg) {
        return CARVES.computeIfAbsent(cfg, c -> {
            if (carveState(c.stateProvider().fallback())) return true;
            for (var r : c.stateProvider().rules()) if (carveState(r.then())) return true;
            return false;
        });
    }

    private static boolean carveState(BlockStateProvider p) {
        if (!(p instanceof SimpleStateProvider s)) return false;
        BlockState st = s.getState(null, net.minecraft.core.BlockPos.ZERO);
        return st.isAir() || st.getFluidState().is(FluidTags.WATER);
    }

    /** Per-thread piece boxes of the chunks the current region has looked up (the region object changes per generated chunk). */
    private static final ThreadLocal<Object[]> CACHE = ThreadLocal.withInitial(() -> new Object[2]);

    /** Piece boxes touching chunk (cx, cz) and its 8 neighbours' references (enough for MARGIN <= 16). Never throws. */
    @SuppressWarnings("unchecked")
    static List<int[]> boxes(WorldGenRegion region, int cx, int cz) {
        Object[] c = CACHE.get();
        if (c[0] != region) { c[0] = region; c[1] = new java.util.HashMap<Long, List<int[]>>(); }
        Map<Long, List<int[]>> m = (Map<Long, List<int[]>>) c[1];
        return m.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> collect(region, cx, cz));
    }

    private static List<int[]> collect(WorldGenRegion region, int cx, int cz) {
        List<int[]> out = new ArrayList<>();
        ChunkPos centre = region.getCenter();
        java.util.Set<StructureStart> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int x = cx + dx, z = cz + dz;
            // references are readable only in the region's 3x3 (status CARVERS); further out the region holds STRUCTURE_STARTS only
            if (Math.max(Math.abs(x - centre.x), Math.abs(z - centre.z)) > 1) continue;
            ChunkAccess ref;
            try { ref = region.getChunk(x, z, ChunkStatus.STRUCTURE_REFERENCES, false); } catch (RuntimeException e) { continue; }
            if (ref == null) continue;
            for (var en : ref.getAllReferences().entrySet()) {
                for (long l : en.getValue()) {
                    int sx = ChunkPos.getX(l), sz = ChunkPos.getZ(l);
                    if (Math.max(Math.abs(sx - centre.x), Math.abs(sz - centre.z)) > 8) continue;   // outside the region's start radius
                    StructureStart ss;
                    try {
                        ChunkAccess sc = region.getChunk(sx, sz, ChunkStatus.STRUCTURE_STARTS, false);
                        ss = sc == null ? null : sc.getStartForStructure(en.getKey());
                    } catch (RuntimeException e) { continue; }
                    if (ss == null || !ss.isValid() || !seen.add(ss)) continue;
                    for (StructurePiece p : ss.getPieces()) {
                        var b = p.getBoundingBox();
                        out.add(new int[]{b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()});
                    }
                }
            }
        }
        return out;
    }

    /** True when the disk column at (x, z), band [bandMin, ...], must not be carved. */
    public static boolean blocks(net.minecraft.world.level.WorldGenLevel level, DiskConfiguration cfg, int x, int z, int bandMin) {
        if (!ON || !(level instanceof WorldGenRegion region) || !carves(cfg)) return false;
        try {
            return shielded(boxes(region, x >> 4, z >> 4), x, z, bandMin, MARGIN);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
