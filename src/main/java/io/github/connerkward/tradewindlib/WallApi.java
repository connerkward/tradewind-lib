package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Village walls for a village that is already standing (MM-D628, MM-D629): the entry point for Growing Villages (called by reflection, so that mod needs no
 * dependency on this one). The wall is the one {@link WallGen} puts round a village at world generation, planned the same way ({@link VillageWalls}: hugging
 * the footprint as it is now, gates where the village's streets leave it, outliers outside) and built chunk by chunk through the same {@link TownWallPiece}.
 * Only simple types cross the API: a ring is {@code {ox, oz, uR, vB, kind}} (kind 1 palisade, 2 stone), a box {@code {minX, minZ, maxX, maxZ}}.
 */
public final class WallApi {
    private WallApi() {}

    /** The village start nearest the centre within 100 blocks, or null. */
    private static StructureStart villageAt(ServerLevel level, int cx, int cz) {
        var reg = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        StructureStart best = null; double bestD = Double.MAX_VALUE;
        for (int x = (cx - 100) >> 4; x <= (cx + 100) >> 4; x++) for (int z = (cz - 100) >> 4; z <= (cz + 100) >> 4; z++) {
            if (!(level.getChunkSource().getChunkNow(x, z) instanceof LevelChunk ch)) continue;
            for (var e : ch.getAllStarts().entrySet()) {
                StructureStart st = e.getValue();
                if (!st.isValid() || !reg.wrapAsHolder(e.getKey()).is(StructureTags.VILLAGE)) continue;
                BoundingBox b = st.getBoundingBox();
                double d = Math.hypot(Math.max(0, Math.max(b.minX() - cx, cx - b.maxX())), Math.max(0, Math.max(b.minZ() - cz, cz - b.maxZ())));
                if (d < bestD && d <= 40) { bestD = d; best = st; }
            }
        }
        return best;
    }

    /** Structure id of the village near this place, or null. */
    static String villageId(ServerLevel level, int cx, int cz) {
        StructureStart st = villageAt(level, cx, cz);
        var key = st == null ? null : level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(st.getStructure());
        return key == null ? null : key.toString();
    }

    /** The wall a village was generated with: {@code {ox, oz, uR, vB, kind}}, or null when it has none (or no village stands within reach of the centre). */
    public static int[] existing(ServerLevel level, int cx, int cz) {
        StructureStart st = villageAt(level, cx, cz);
        if (st == null) return null;
        for (StructurePiece p : st.getPieces()) if (p instanceof TownWallPiece w) return ringOf(w);
        return null;
    }

    private static int[] ringOf(TownWallPiece w) {
        int u = 0, v = 0;
        for (int i = 0; i + 2 < w.cells.length; i += 3) { u = Math.max(u, w.cells[i]); v = Math.max(v, w.cells[i + 1]); }
        return new int[]{w.site.ox, w.site.oz, u, v, w.palisade ? 1 : 2};
    }

    /** A standing town: its structure id, houses and streets. */
    private record Town(String id, List<int[]> houses, List<int[]> streets) {}

    private static Town town(ServerLevel level, int cx, int cz, List<int[]> extra, List<int[]> extraStreets) {
        StructureStart st = villageAt(level, cx, cz);
        List<int[]> houses = new ArrayList<>(), streets = new ArrayList<>();
        String id = "minecraft:village_plains";
        if (st != null) {
            List<StructurePiece> pieces = new ArrayList<>();
            for (StructurePiece p : st.getPieces()) if (!(p instanceof TownWallPiece) && !(p instanceof RuinPiece)) pieces.add(p);
            WallGen.collect(pieces, houses, streets, new ArrayList<>());
            var key = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(st.getStructure());
            if (key != null) id = key.toString();
        }
        houses.addAll(extra);
        return houses.isEmpty() ? null : new Town(id, houses, extraStreets.isEmpty() ? streets : extraStreets);   // the caller's street lines are exact; a street piece's box is only 16 x 16
    }

    private static CurtainPlan curtain(ServerLevel level, Town t) { return CurtainPlan.of(t.houses(), t.streets(), (x, z) -> Curtain.surface(level, x, z)); }

    /** Boxes of the village's own pieces, plus the extra buildings the caller knows (growth plots). Streets are the village's street pieces. */
    private static WallGen.Made make(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extra, List<int[]> extraStreets) {
        StructureStart st = villageAt(level, cx, cz);
        List<int[]> buildings = new ArrayList<>(), streets = new ArrayList<>();
        List<Integer> heights = new ArrayList<>();
        int count = 0;
        String id = "minecraft:village_plains";
        if (st != null) {
            List<StructurePiece> pieces = new ArrayList<>();
            for (StructurePiece p : st.getPieces()) if (!(p instanceof TownWallPiece) && !(p instanceof RuinPiece)) pieces.add(p);
            count = WallGen.collect(pieces, buildings, streets, heights);
            var key = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                    .getKey(level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).stream().filter(s -> st.getStructure() == s).findFirst().orElse(null));
            if (key != null) id = key.toString();
        }
        for (int[] s : extraStreets) streets.add(s.clone());
        for (int[] b : extra) { buildings.add(b.clone()); count++; heights.add(5); }
        if (buildings.isEmpty()) return null;
        var gen = level.getChunkSource().getGenerator();
        var rs = level.getChunkSource().randomState();
        java.util.function.IntBinaryOperator top = (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs) - 1;
        java.util.function.IntBinaryOperator surf = (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, rs) - 1;
        return WallGen.make(id, !stone, buildings, streets, heights, count, WallGen.sizeOf(count), top, surf, null, new BlockPos(cx, 0, cz).toShortString());
    }

    private static boolean loaded(ServerLevel level, BoundingBox b) {
        for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++)
            if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    /**
     * The chunks a wall round this village needs, {@code {minX, minZ, maxX, maxZ}} in blocks, or null when no wall can be planned (no footprint, ground too
     * uneven or wet). Plans only; builds nothing.
     */
    public static int[] reach(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings) { return reach(level, cx, cz, stone, extraBuildings, List.of()); }

    /**
     * As above; {@code extraStreets} = boxes of streets laid since the village was generated: the wall gets a gate where one leaves it. The stone wall's answer needs no
     * terrain and is cheap; a palisade's plans the whole ring from the generator's heights (seconds in a big pack), so never ask that one every tick.
     */
    public static int[] reach(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings, List<int[]> extraStreets) {
        if (stone) {
            Town t = town(level, cx, cz, extraBuildings, extraStreets);
            int[] b = t == null ? null : CurtainPlan.bounds(VillageWalls.core(t.houses(), CurtainPlan.MARGIN, Integer.MAX_VALUE), t.streets());
            return b == null ? null : new int[]{b[0] - 12, b[1] - 12, b[2] + 12, b[3] + 12};
        }
        WallGen.Made m = make(level, cx, cz, stone, extraBuildings, extraStreets);
        if (m == null) return null;
        BoundingBox b = m.wall().getBoundingBox();
        return new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ()};
    }

    /**
     * Plans the wall round the village as it stands and builds it now. Returns the ring {@code {ox, oz, uR, vB, kind}}, or null when nothing was built: no
     * plan (see {@link #reach}) or a chunk of the wall is not loaded (nothing is touched then; call again when it is).
     */
    public static int[] build(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings) { return build(level, cx, cz, stone, extraBuildings, List.of()); }

    /** As above, with the streets laid since the village was generated. */
    public static int[] build(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings, List<int[]> extraStreets) {
        if (stone) {
            Town t = town(level, cx, cz, extraBuildings, extraStreets);
            CurtainPlan p = t == null ? null : curtain(level, t);
            if (p == null || !loaded(level, new BoundingBox(p.box[0] - 12, 0, p.box[1] - 12, p.box[2] + 12, 1, p.box[3] + 12))) return null;
            Curtain.build(level, p, Curtain.Mat.of(t.id()).of(level, t.houses()));
            int walled = 0; for (boolean o : p.open) if (!o) walled++;
            TradewindLib.LOGGER.info("village wall: curtain round {} at {}, {}: {} of {} blocks walled, {} towers, {} gates ({} gatehouses), ground {} to {}", t.id(), cx, cz, walled, p.cells.size(), p.towers.size(), p.gates.size(),
                    p.gates.stream().filter(CurtainPlan.Gate::house).count(), java.util.Arrays.stream(p.ground).filter(y -> y != Integer.MIN_VALUE).min().orElse(0), java.util.Arrays.stream(p.ground).max().orElse(0));
            return new int[]{p.box[0], p.box[1], p.box[2] - p.box[0], p.box[3] - p.box[1], 2};
        }
        WallGen.Made m = make(level, cx, cz, stone, extraBuildings, extraStreets);
        if (m == null) return null;
        TownWallPiece wall = m.wall();
        BoundingBox bb = wall.getBoundingBox();
        if (!loaded(level, bb)) return null;
        var gen = level.getChunkSource().getGenerator();
        var rnd = level.getRandom();
        for (int x = bb.minX() >> 4; x <= bb.maxX() >> 4; x++) for (int z = bb.minZ() >> 4; z <= bb.maxZ() >> 4; z++) {
            ChunkPos cp = new ChunkPos(x, z);
            BoundingBox cb = new BoundingBox(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(), cp.getMaxBlockX(), level.getMaxBuildHeight() - 1, cp.getMaxBlockZ());
            wall.postProcess(level, level.structureManager(), gen, rnd, cb, cp, BlockPos.ZERO);
        }
        int[] ring = ringOf(wall);
        if (wall.palisade) {                                       // the piece leaves out every column of road and rough ground: no bare holes in a town's palisade
            Town t = town(level, cx, cz, extraBuildings, extraStreets);
            Curtain.Mat mat = Curtain.Mat.of(t.id()).of(level, t.houses());
            int gates = Curtain.finishPalisade(level, ring, WallRing.gateRuns(wall.cells, ring[2], ring[3]), mat);
            TradewindLib.LOGGER.info("village wall: palisade round {} at {}, {} closed, {} framed gate(s)", t.id(), cx, cz, gates);
        }
        return ring;
    }

    /**
     * Gives every street that meets this wall its gate: a gatehouse (an arch on steep ground) in stone, a log frame in a palisade. For walls and streets built after
     * the village was generated; the caller asks when it lays a street or puts up a wall. Crossings that have their gate are left alone. Returns the gates built.
     */
    public static int openStreets(ServerLevel level, int cx, int cz, int[] ring, List<int[]> streets) {
        Town t = town(level, cx, cz, List.of(new int[]{cx, cz, cx, cz}), streets);
        return Curtain.openStreets(level, ring, streets, Curtain.Mat.of(t.id()).of(level, t.houses()));
    }

    /** The log-framed gate of a palisade at (x, z), looking out along (nx, nz): for a palisade the caller builds itself. False when it stands already or the ground is unfit. */
    public static boolean palisadeGate(ServerLevel level, int cx, int cz, int x, int z, int nx, int nz) {
        Town t = town(level, cx, cz, List.of(new int[]{cx, cz, cx, cz}), List.of());
        return Curtain.palisadeGate(level, x, z, nx, nz, Curtain.Mat.of(t.id()).of(level, t.houses()), true);
    }

    /** Takes that gate down again; for a rectangular ring {@link #removePalisade} does it. */
    public static void removePalisadeGate(ServerLevel level, int x, int z, int nx, int nz) { Curtain.removePalisadeGate(level, x, z, nx, nz); }

    /** Are the chunks of this ring's columns (its two ring lines) loaded? */
    public static boolean ringLoaded(ServerLevel level, int[] ring) {
        return loaded(level, new BoundingBox(ring[0], 0, ring[1], ring[0] + ring[2], 1, ring[1] + ring[3]));
    }

    /**
     * Takes a palisade down: every post of the ring's lines (three logs and a fence cap standing on natural ground, nothing else) goes. A stone wall that
     * replaces it is planned fresh and does not follow this line (MM-D629), so the old posts are simply removed. Returns the columns cleared.
     */
    public static int removePalisade(ServerLevel level, int[] ring) {
        int cleared = 0;
        for (int side = 0; side < 4; side++) for (int t = 4; t <= (side < 2 ? ring[2] : ring[3]) - 4; t++) {   // the framed gates: a beam seven blocks up marks the middle
            int x = ring[0] + (side < 2 ? t : side == 2 ? 0 : ring[2]), z = ring[1] + (side < 2 ? (side == 0 ? 0 : ring[3]) : t);
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            BlockState beam = level.getBlockState(new BlockPos(x, y, z));
            if (beam.is(net.minecraft.tags.BlockTags.LOGS) && beam.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) && beam.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) == (side < 2 ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z)
                    && level.getBlockState(new BlockPos(x, y - 2, z)).isAir())
                Curtain.removePalisadeGate(level, side < 2 ? x + 2 : x, side < 2 ? z : z + 2, side < 2 ? 0 : 1, side < 2 ? 1 : 0);
        }
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int ox = ring[0], oz = ring[1], uR = ring[2], vB = ring[3];
        for (int u = 0; u <= uR; u++) for (int v = 0; v <= vB; v++) {
            if (u != 0 && u != uR && v != 0 && v != vB) continue;
            int x = ox + u, z = oz + v;
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            for (int dy = y; dy > y - 8 && dy > level.getMinBuildHeight(); dy--) {
                BlockState s = level.getBlockState(q.set(x, dy, z));
                if (!s.is(net.minecraft.tags.BlockTags.FENCES)) continue;
                boolean post = level.getBlockState(q.set(x, dy - 1, z)).is(net.minecraft.tags.BlockTags.LOGS)
                        && level.getBlockState(q.set(x, dy - 2, z)).is(net.minecraft.tags.BlockTags.LOGS)
                        && level.getBlockState(q.set(x, dy - 3, z)).is(net.minecraft.tags.BlockTags.LOGS);
                if (!post) break;
                for (int k = 0; k < 4; k++) level.setBlock(q.set(x, dy - k, z), Blocks.AIR.defaultBlockState(), 2);
                cleared++;
                break;
            }
        }
        return cleared;
    }
}
