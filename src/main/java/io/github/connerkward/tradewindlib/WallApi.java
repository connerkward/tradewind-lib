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

    /** Is the village with this centre walled? 0 no (or its wall is a ruin), 1 by a palisade, 2 by a stone wall. Walls built before 0.7.70 after the village was generated are not known. */
    public static int walled(ServerLevel level, int cx, int cz) { return WallLines.around(level, villageAt(level, cx, cz), cx, cz); }

    /** Does the wall of the village with this centre stand in this column (x, z)? 0 no, 1 a palisade, 2 a stone wall. Its gates and openings are not wall. For sieges: break this and nothing beside it. */
    public static int wallAt(ServerLevel level, int cx, int cz, int x, int z) { return WallLines.at(level, villageAt(level, cx, cz), x, z); }

    private static int[] ringOf(TownWallPiece w) { return ring(w.site, w.cells, w.palisade ? 1 : 2); }

    /** The box round a wall's cells {u, v, kind} as they lie in the world, {x, z, width, depth, kind}. A canal town's wall lies turned or mirrored, and may start on the far side of its site's middle: only the site knows where a cell is. */
    static int[] ring(Site site, int[] cells, int kind) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int i = 0; i + 2 < cells.length; i += 3) {
            int x = site.x(cells[i], cells[i + 1]), z = site.z(cells[i], cells[i + 1]);
            x0 = Math.min(x0, x); z0 = Math.min(z0, z); x1 = Math.max(x1, x); z1 = Math.max(z1, z);
        }
        return x0 > x1 ? new int[] {site.ox, site.oz, 0, 0, kind} : new int[] {x0, z0, x1 - x0, z1 - z0, kind};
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
        return houses.isEmpty() ? null : new Town(id, houses, extraStreets.isEmpty() ? CurtainPlan.lines(streets) : extraStreets);   // the caller's street lines are exact; a street piece's box is only 16 x 16
    }

    private static CurtainPlan curtain(ServerLevel level, Town t, List<int[]> roads) { return CurtainPlan.of(t.houses(), t.streets(), roads, (x, z) -> Curtain.surface(level, x, z)); }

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
    public static int[] reach(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings, List<int[]> extraStreets) { return reach(level, cx, cz, stone, extraBuildings, extraStreets, List.of()); }

    /** As above; {@code roads} = the middle lines of country roads near by, a point {x, z} for every block, in order: the stone wall keeps its corners and towers off them. */
    public static int[] reach(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings, List<int[]> extraStreets, List<int[]> roads) {
        if (stone) {
            Town t = town(level, cx, cz, extraBuildings, extraStreets);
            int[] b = t == null ? null : CurtainPlan.bounds(VillageWalls.core(t.houses(), CurtainPlan.MARGIN, Integer.MAX_VALUE), t.streets(), roads);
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
    public static int[] build(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings, List<int[]> extraStreets) { return build(level, cx, cz, stone, extraBuildings, extraStreets, List.of()); }

    /** As above, with the country roads that are there already (see {@link #reach}): the wall lets them through. */
    public static int[] build(ServerLevel level, int cx, int cz, boolean stone, List<int[]> extraBuildings, List<int[]> extraStreets, List<int[]> roads) {
        if (stone) {
            Town t = town(level, cx, cz, extraBuildings, extraStreets);
            CurtainPlan p = t == null ? null : curtain(level, t, roads);
            if (p == null || !loaded(level, new BoundingBox(p.box[0] - 12, 0, p.box[1] - 12, p.box[2] + 12, 1, p.box[3] + 12))) return null;
            Curtain.Mat mat = Curtain.Mat.of(t.id()).of(level, t.houses());
            Curtain.build(level, p, mat);
            WallLines.of(level).add(WallLines.STONE, WallLines.columns(p));
            int[] ring = {p.box[0], p.box[1], p.box[2] - p.box[0], p.box[3] - p.box[1], 2};
            int through = Curtain.openRoads(level, ring, roads, mat);
            if (through > 0) TradewindLib.LOGGER.info("village wall: {} country road crossing(s) left open at {}, {}", through, cx, cz);
            int walled = 0; for (boolean o : p.open) if (!o) walled++;
            TradewindLib.LOGGER.info("village wall: curtain round {} at {}, {}: {} of {} blocks walled, {} towers, {} gates ({} gatehouses), ground {} to {}", t.id(), cx, cz, walled, p.cells.size(), p.towers.size(), p.gates.size(),
                    p.gates.stream().filter(CurtainPlan.Gate::house).count(), java.util.Arrays.stream(p.ground).filter(y -> y != Integer.MIN_VALUE).min().orElse(0), java.util.Arrays.stream(p.ground).max().orElse(0));
            return ring;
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
        WallLines.of(level).add(wall.palisade ? WallLines.PALISADE : WallLines.STONE, WallLines.columns(wall));
        if (wall.palisade) {                                       // the piece leaves out every column of road and rough ground: no bare holes in a town's palisade
            Town t = town(level, cx, cz, extraBuildings, extraStreets);
            Curtain.Mat mat = Curtain.Mat.of(t.id()).of(level, t.houses());
            int gates = Curtain.finishPalisade(level, ring, WallRing.gateRuns(wall.cells, ring[2], ring[3]), mat) + Curtain.openRoads(level, ring, roads, mat);
            TradewindLib.LOGGER.info("village wall: palisade round {} at {}, {} closed, {} framed gate(s)", t.id(), cx, cz, gates);
        }
        return ring;
    }

    /**
     * Makes one wall of the stone walls of two neighbouring villages ({@link WallJoin}): the stretches that face each other come down, but for their gates and anything a player
     * made of them, and two short walls close the gap. {@code keep}: the buildings of both and of their neighbours. Returns null, with nothing touched, when it makes no sense
     * there or a chunk is not loaded; else the box round both, {@code {ox, oz, uR, vB, 2}}, and after it boxes {x0, z0, x1, z1} of everything that stands of the wall now.
     */
    public static List<int[]> joinWalls(ServerLevel level, int ax, int az, int bx, int bz, List<int[]> keep) {
        WallLines lines = WallLines.of(level);
        WallJoin.Town a = new WallJoin.Town(lines.stone(villageAt(level, ax, az), ax, az), ax, az), b = new WallJoin.Town(lines.stone(villageAt(level, bx, bz), bx, bz), bx, bz);
        if (a.wall().isEmpty() || b.wall().isEmpty()) return null;
        int[] r = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (WallJoin.Town t : List.of(a, b)) for (long k : t.wall()) { int x = (int) (k >> 32), z = (int) k; r[0] = Math.min(r[0], x); r[1] = Math.min(r[1], z); r[2] = Math.max(r[2], x); r[3] = Math.max(r[3], z); }
        if (!loaded(level, new BoundingBox(r[0] - 4, 0, r[1] - 4, r[2] + 4, 1, r[3] + 4))) return null;
        Town t = town(level, ax, az, keep.isEmpty() ? List.of(new int[] {ax, az, ax, az}) : keep, List.of());
        Curtain.Mat mat = Curtain.Mat.of(t.id()).of(level, t.houses());
        WallJoin j = WallJoin.plan(WallSite.of(level), mat, a, b, keep);
        if (j == null) return null;
        j.build(a, b);
        lines.takeDown(j.gone);
        for (CurtainPlan p : j.links) lines.add(WallLines.STONE, WallLines.columns(p));
        TradewindLib.LOGGER.info("village wall: those at {}, {} and {}, {} are one now: {} columns taken down, links of {} and {} blocks; left alone for {}", ax, az, bx, bz, j.gone.size(), j.links.get(0).cells.size() - 1, j.links.get(1).cells.size() - 1, j.kept);
        List<int[]> out = new ArrayList<>(List.of(j.ring));
        out.addAll(j.stands);
        return out;
    }

    /** Stage of the round palisade this village has: 1 posts, 2 a tower or two, 3 walkway, 4 stronghold (MM-620); 0 when it has none. */
    public static int palisadeStage(ServerLevel level, int cx, int cz) {
        TownWallPiece w = roundOf(villageAt(level, cx, cz));
        return w == null ? 0 : w.fort.stage;
    }

    private static TownWallPiece roundOf(StructureStart st) {
        if (st != null) for (StructurePiece p : st.getPieces()) if (p instanceof TownWallPiece w && w.fort != null) return w;
        return null;
    }

    /**
     * Gives this village a round palisade of the given stage (1 to 4) round its houses as they stand now, in place of the round one it has (MM-636). The new one is planned
     * first; when there is no plan, or a chunk of either is not loaded, nothing is touched and the answer is null. What anyone built is left alone: the wall has a gap there.
     * The village remembers it, so {@link #existing}, {@link #openStreets}, {@link #openRoads} and {@link #removePalisade} know it like one it was generated with. A palisade
     * the caller put up itself, or one on a rectangle, must be taken down by the caller first. Returns the ring, as {@link #build}. Takes up to a few seconds: once per step.
     */
    public static int[] raisePalisade(ServerLevel level, int cx, int cz, int stage, List<int[]> extraBuildings, List<int[]> extraStreets) {
        StructureStart st = villageAt(level, cx, cz);
        TownWallPiece old = roundOf(st), w = planRaised(level, st, cx, cz, stage, extraBuildings, extraStreets);
        if (w == null) return null;
        List<StructurePiece> pieces = new ArrayList<>();
        for (StructurePiece p : st.getPieces()) if (p != old) pieces.add(p);
        int gone = old == null ? 0 : old.remove(level), put = w.raise(level);
        pieces.add(w);
        remember(level, st, pieces);
        int gates = WallRoads.reconcile(level, w);
        TradewindLib.LOGGER.info("village wall: palisade at {}, {} raised to stage {}: {} blocks taken down, {} put up, {} road gate(s)", cx, cz, w.fort.stage, gone, put, gates);
        return ringOf(w);
    }

    /**
     * The ground {@link #raisePalisade} would take if asked the same now, as boxes {x0, z0, x1, z1}: first along its line in order, six blocks of line each, then towers, gates
     * and steps. Null when it would do nothing. Changes nothing, so the caller can fell the trees there and take its own palisade down first. The plan is kept: asking for it
     * and then building costs no more than building.
     */
    public static List<int[]> palisadePlan(ServerLevel level, int cx, int cz, int stage, List<int[]> extraBuildings, List<int[]> extraStreets) {
        TownWallPiece w = planRaised(level, villageAt(level, cx, cz), cx, cz, stage, extraBuildings, extraStreets);
        return w == null ? null : w.fort.ground();
    }

    /** The ground the village's round palisade stands on, as boxes like {@link #palisadePlan}'s; null when it has none. Its ring ({@link #existing}) is only the box round it. */
    public static List<int[]> palisadeGround(ServerLevel level, int cx, int cz) {
        TownWallPiece w = roundOf(villageAt(level, cx, cz));
        return w == null ? null : w.fort.ground();
    }

    private static TownWallPiece planRaised(ServerLevel level, StructureStart st, int cx, int cz, int stage, List<int[]> extraBuildings, List<int[]> extraStreets) {
        if (st == null) return null;
        TownWallPiece old = roundOf(st);
        List<StructurePiece> pieces = new ArrayList<>();
        for (StructurePiece p : st.getPieces()) if (p != old) pieces.add(p);
        if (pieces.stream().anyMatch(p -> p instanceof TownWallPiece || p instanceof RuinPiece)) return null;
        List<int[]> houses = new ArrayList<>(), streets = new ArrayList<>();
        int count = WallGen.collect(pieces, houses, streets, new ArrayList<>()) + extraBuildings.size();
        for (int[] b : extraBuildings) houses.add(b.clone());
        for (int[] s : extraStreets) streets.add(s.clone());
        if (houses.isEmpty()) return null;
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int[] h : VillageWalls.core(houses, VillageWalls.MARGIN, VillageWalls.MAX_SIDE_GROWN)) { b[0] = Math.min(b[0], h[0] - 60); b[1] = Math.min(b[1], h[1] - 60); b[2] = Math.max(b[2], h[2] + 60); b[3] = Math.max(b[3], h[3] + 60); }
        WallGen.Heights h = WallGen.heights(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level, st.getChunkPos().getMiddleBlockX(), st.getChunkPos().getMiddleBlockZ());
        TownWallPiece w = WallGen.round(villageId(level, cx, cz), houses, streets, count, WallGen.sizeOf(count), h.top(), h.surf(), st.getChunkPos(), "town " + cx + ", " + cz, Math.max(1, stage), VillageWalls.MAX_SIDE_GROWN, b);
        return w == null || !loaded(level, w.getBoundingBox()) || old != null && !loaded(level, old.getBoundingBox()) ? null : w;
    }

    /** The village's record with these pieces, saved with its start chunk. */
    private static void remember(ServerLevel level, StructureStart st, List<StructurePiece> pieces) {
        var ch = level.getChunk(st.getChunkPos().x, st.getChunkPos().z);
        ch.setStartForStructure(st.getStructure(), new StructureStart(st.getStructure(), st.getChunkPos(), st.getReferences(), new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(pieces)));
        ch.setUnsaved(true);
    }

    /**
     * Gives every street that meets this wall its gate: a gatehouse (an arch on steep ground) in stone, a log frame in a palisade. For walls and streets built after
     * the village was generated; the caller asks when it lays a street or puts up a wall. Crossings that have their gate are left alone. Returns the gates built.
     */
    public static int openStreets(ServerLevel level, int cx, int cz, int[] ring, List<int[]> streets) {
        if (generated(level, cx, cz, ring) instanceof TownWallPiece w) return WallRoads.reconcile(level, w);
        Town t = town(level, cx, cz, List.of(new int[]{cx, cz, cx, cz}), streets);
        return Curtain.openStreets(level, ring, streets, Curtain.Mat.of(t.id()).of(level, t.houses()));
    }

    /** Lets the country roads ({@link #reach}) that run into this wall through it, on their own line: for a road that came after the wall. Open crossings are left alone. Returns the openings made. */
    public static int openRoads(ServerLevel level, int cx, int cz, int[] ring, List<int[]> roads) {
        if (generated(level, cx, cz, ring) instanceof TownWallPiece w) return WallRoads.reconcile(level, w);
        Town t = town(level, cx, cz, List.of(new int[]{cx, cz, cx, cz}), List.of());
        return Curtain.openRoads(level, ring, roads, Curtain.Mat.of(t.id()).of(level, t.houses()));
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
        WallLines.of(level).forgetPalisade(ring);
        TownWallPiece own = generated(level, ring[0] + ring[2] / 2, ring[1] + ring[3] / 2, ring);
        int cleared = own == null ? 0 : own.remove(level);          // it bends or is round: its own line, not the ring's
        if (own != null && own.fort != null && loaded(level, own.getBoundingBox())) {      // gone for good: no road gate is ever cut for it again
            StructureStart st = villageAt(level, ring[0] + ring[2] / 2, ring[1] + ring[3] / 2);
            if (roundOf(st) == own) remember(level, st, st.getPieces().stream().filter(p -> p != own).toList());
        }
        for (int side = 0; side < 4; side++) for (int t = 1; t < (side < 2 ? ring[2] : ring[3]); t++) // the framed gates, of any width
            Curtain.removeFrame(level, ring[0] + (side < 2 ? t : side == 2 ? 0 : ring[2]), ring[1] + (side < 2 ? (side == 0 ? 0 : ring[3]) : t), side < 2 ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int ox = ring[0], oz = ring[1], uR = ring[2], vB = ring[3];
        for (int u = 0; u <= uR; u++) for (int v = 0; v <= vB; v++) {
            if (u != 0 && u != uR && v != 0 && v != vB) continue;
            int x = ox + u, z = oz + v;
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            if (removePost(level, q, x, z)) cleared++;
        }
        return cleared;
    }

    /** Takes the palisade post in this column (three logs under a fence) down. */
    static boolean removePost(ServerLevel level, BlockPos.MutableBlockPos q, int x, int z) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        for (int dy = y; dy > y - 8 && dy > level.getMinBuildHeight(); dy--) {
            if (!level.getBlockState(q.set(x, dy, z)).is(net.minecraft.tags.BlockTags.FENCES)) continue;
            for (int k = 1; k <= 3; k++) if (!level.getBlockState(q.set(x, dy - k, z)).is(net.minecraft.tags.BlockTags.LOGS)) return false;
            level.setBlock(q.set(x, dy, z), Blocks.AIR.defaultBlockState(), 2);
            for (int k = 1; k <= 7 && level.getBlockState(q.set(x, dy - k, z)).is(net.minecraft.tags.BlockTags.LOGS); k++) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);   // a bank's posts are taller
            return true;
        }
        return false;
    }

    /** The palisade this village was generated with, when {@code ring} is its ring and its line is not the plain rectangle; else null. */
    private static TownWallPiece generated(ServerLevel level, int cx, int cz, int[] ring) {
        StructureStart st = ring == null || ring.length < 5 || ring[4] != 1 ? null : villageAt(level, cx, cz);
        if (st != null) for (StructurePiece p : st.getPieces()) if (p instanceof TownWallPiece w && w.palisade && w.closed && java.util.Arrays.equals(ringOf(w), ring) && (w.fort != null || w.lay != null && w.lay.sides().size() > 4)) return w;
        return null;
    }
}
