package io.github.connerkward.tradewindlib;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Village walls (MM-D628), the start hook: called on every finished village start (after the razed-village overlay), it plans a wall round
 * the village as it was just laid out (never from an older wall, MM-D629) and appends a {@link TownWallPiece} to the start, so the wall is
 * generated with the village chunk by chunk like any of its pieces. The wall is the canal towns' own (battlements, stairs up, wagon gates)
 * or, for small villages, a wooden palisade; where the village's streets leave its footprint the ring has a gate (stone) or an opening
 * (palisade) (MM-D625).
 */
public final class WallGen {
    private WallGen() {}

    public static final int SALT_WALL = 601;
    /** Vanilla builds a structure's pieces only in chunks within this many blocks of the start chunk's middle. */
    private static final int REACH = 120;

    /** Deterministic roll in [0, 1) per start. */
    static double roll(long seed, int cx, int cz) {
        long h = seed ^ (((long) cz << 32 | (cx & 0xFFFFFFFFL)) * 0x9E3779B97F4A7C15L) ^ (SALT_WALL * 0xBF58476D1CE4E5B9L);
        h ^= h >>> 31; h *= 0x94D049BB133111EBL; h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    /** Most rise along the line of a palisade. */
    static final int PALISADE_RELIEF = 60;

    /** 0 = no wall, 1 = palisade, 2 = stone for the given tier and roll. Pure. */
    static int choose(double roll, double stoneChance, double palisadeChance) {
        if (roll < stoneChance) return 2;
        if (roll < stoneChance + palisadeChance) return 1;
        return 0;
    }

    public static StructureStart maybe(Structure self, StructureStart start, RegistryAccess access, ChunkGenerator gen, RandomState rs,
                                       long seed, ChunkPos cp, int refs, LevelHeightAccessor lha) {
        if (!WallConfig.MASTER.get()) { TradewindLib.LOGGER.info("village wall: master switch off at {}", cp); return null; }
        var reg = access.registryOrThrow(Registries.STRUCTURE);
        var key = reg.getKey(self);
        if (key == null) { TradewindLib.LOGGER.info("village wall: structure without a key at {}", cp); return null; }
        if (!reg.wrapAsHolder(self).is(StructureTags.VILLAGE)) return null;
        String id = key.toString();
        TradewindLib.LOGGER.info("village wall: {} at {} considered ({} pieces)", id, cp, start.getPieces().size());
        if (!WallConfig.eligible(id)) { TradewindLib.LOGGER.info("village wall: {} at {} not eligible (wallIds / wallExcludeIds)", id, cp); return null; }
        int razed = -1;                                            // where the raze pass stands in the list; what comes after it is the camp of whoever holds the place now
        for (int i = 0; i < start.getPieces().size(); i++) {
            StructurePiece p = start.getPieces().get(i);
            if (p instanceof TownWallPiece) { TradewindLib.LOGGER.info("village wall: {} at {} has one already, none added", id, cp); return null; }
            if (p instanceof RuinPiece) razed = i;
        }
        if (razed >= 0 && !WallConfig.RUINED.get()) { TradewindLib.LOGGER.info("village wall: {} at {} is razed (ruinedWalls off)", id, cp); return null; }

        List<int[]> buildings = new ArrayList<>(), streets = new ArrayList<>();
        List<Integer> heights = new ArrayList<>();
        List<StructurePiece> town = razed < 0 ? start.getPieces() : start.getPieces().subList(0, razed);
        int count = collect(town, buildings, streets, heights);
        String size = sizeOf(count);
        int tier = WallConfig.tier(size);
        int kind = choose(roll(seed, cp.x, cp.z), WallConfig.at(WallConfig.STONE.get(), tier), WallConfig.at(WallConfig.PALISADE.get(), tier));
        if (kind == 0) { TradewindLib.LOGGER.info("village wall: {} at {} none rolled ({} pieces, {}, roll {})", id, cp, count, size, String.format("%.2f", roll(seed, cp.x, cp.z))); return null; }
        Heights h = heights(gen, rs, lha, cp.getMiddleBlockX(), cp.getMiddleBlockZ());
        Made m = make(id, kind == 1, buildings, streets, heights, count, size, h.top(), h.surf(), cp, "start " + cp);
        if (m == null) return null;
        List<StructurePiece> pieces = new ArrayList<>(start.getPieces());
        if (razed >= 0) TradewindLib.LOGGER.info("village wall: {} at {} is razed, its wall is a ruin", id, cp);
        pieces.add(razed >= 0 ? m.wall().ruin() : m.wall());
        return StartVeto.derived(start, new StructureStart(self, cp, refs, new PiecesContainer(pieces)));
    }

    /** Top solid block and top of the water by the generator, before anything was built. */
    record Heights(java.util.function.IntBinaryOperator top, java.util.function.IntBinaryOperator surf) {}

    static Heights heights(ChunkGenerator gen, RandomState rs, LevelHeightAccessor lha, int mx, int mz) {
        java.util.Map<Long, Integer> known = new java.util.HashMap<>();           // one height takes the generator milliseconds: never ask twice, and only ask for water where there can be some
        int low = lha.getMinBuildHeight(), high = lha.getMaxBuildHeight(), mid = gen.getBaseHeight(mx, mz, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs);
        int from = Math.max(low, Math.floorDiv(mid - 40, 16) * 16), to = Math.min(high, Math.floorDiv(mid + 72, 16) * 16);
        LevelHeightAccessor slice = to - from >= 32 ? LevelHeightAccessor.create(from, to - from) : lha;       // the ground round a village lies near its middle's: the generator need not work out the rest of the column
        java.util.function.IntBinaryOperator top = (x, z) -> known.computeIfAbsent(FortPlan.key(x, z), k -> {
            int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, slice, rs);
            return (y <= from + 1 || y >= to - 1 ? gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs) : y) - 1;
        });
        int sea = gen.getSeaLevel() - 1;
        java.util.function.IntBinaryOperator surf = (x, z) -> top.applyAsInt(x, z) >= sea ? top.applyAsInt(x, z) : gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, sea < to - 1 ? slice : lha, rs) - 1;
        return new Heights(top, surf);
    }

    /** Sorts a village's pieces into buildings and streets (villagers and animals are neither); returns the number of big pieces (the size tier's count). */
    static int collect(List<StructurePiece> pieces, List<int[]> buildings, List<int[]> streets, List<Integer> heights) {
        int count = 0;
        for (StructurePiece p : pieces) {
            if (!(p instanceof PoolElementStructurePiece pe)) continue;
            String name = String.valueOf(pe.getElement()).toLowerCase(java.util.Locale.ROOT);
            if (RazedVillages.inhabitant(name) || name.contains("animals/")) continue;
            BoundingBox b = p.getBoundingBox();
            int[] box = {b.minX(), b.minZ(), b.maxX(), b.maxZ()};
            if (name.contains("street") || name.contains("/road") || name.contains("/path")) { streets.add(StreetWays.of(box, pe)); continue; }
            buildings.add(box);
            if (b.getXSpan() * b.getZSpan() >= 25) { count++; heights.add(b.getYSpan()); }
        }
        return count;
    }

    static String sizeOf(int count) {
        var sizes = StyleRules.get().r.getAsJsonObject("size");
        return count <= sizes.get("hamlet").getAsInt() ? "hamlet" : count <= sizes.get("village").getAsInt() ? "village" : count <= sizes.get("town").getAsInt() ? "town" : "city";
    }

    /** A planned wall: the piece and the ring it follows. */
    record Made(TownWallPiece wall, VillageWalls.Ring ring, boolean palisade) {}

    /**
     * Plans the wall of one village (MM-D628/629) from its boxes as they stand now. Shared by the structure start (world generation, {@code reach} = the
     * start chunk: the piece must stay within what vanilla builds for it) and {@link WallApi} (a village that grows, no reach limit). Null when there is no
     * footprint, the ground is too uneven or wet, or the wall would pass the reach.
     */
    static Made make(String id, boolean palisadeWanted, List<int[]> buildings, List<int[]> streets, List<Integer> heights, int count, String size,
                     java.util.function.IntBinaryOperator top, java.util.function.IntBinaryOperator surf, ChunkPos reach, String where) {
        StyleRules rules = StyleRules.get();
        VillageWalls.Ring ring = VillageWalls.plan(buildings, streets, reach == null ? VillageWalls.MAX_SIDE_GROWN : VillageWalls.MAX_SIDE);
        if (ring == null) { TradewindLib.LOGGER.info("village wall: {} at {} skipped (no footprint or beyond reach)", id, where); return null; }
        if (reach != null && palisadeWanted) {
            TownWallPiece round = round(id, buildings, streets, count, size, top, surf, reach, where);
            if (round != null) return new Made(round, ring, true);
        }

        if (reach != null) ring = bend(ring, buildings, palisadeWanted ? WallShape.PALISADE : WallShape.STONE, top, surf);

        // terrain along the ring: flat enough and dry
        List<Integer> ys = new ArrayList<>();
        int wet = 0, samples = 0;
        for (int i = 0; i + 2 < ring.cells().length; i += 3) {
            if (i / 3 % 4 != 0) continue;
            int x = ring.ox() + ring.cells()[i], z = ring.oz() + ring.cells()[i + 1];
            int f = top.applyAsInt(x, z);
            ys.add(f);
            samples++;
            if (surf.applyAsInt(x, z) > f + 1) wet++;
        }
        if (ys.isEmpty()) return null;
        int[] sorted = ys.stream().mapToInt(Integer::intValue).sorted().toArray();
        int relief = sorted[(int) (sorted.length * 0.9)] - sorted[(int) (sorted.length * 0.1)];
        int ground = sorted[sorted.length / 2];
        // posts follow any slope, masonry does not: a palisade may climb a hillside (MM-619, Conner: it "should be able to follow a jagged terrain really well")
        int most = palisadeWanted ? Math.max(PALISADE_RELIEF, WallConfig.MAX_RELIEF.get()) : WallConfig.MAX_RELIEF.get();
        if (relief > most || wet > samples * WallConfig.MAX_WET.get()) {
            Made hill = reach == null || palisadeWanted || wet > samples * WallConfig.MAX_WET.get() ? null : climbing(id, ring, buildings, streets, size, top, surf, reach, relief);
            if (hill != null) return hill;
            TradewindLib.LOGGER.info("village wall: {} at {} skipped (relief {}, wet {}/{})", id, where, relief, wet, samples);
            return null;
        }

        Site site = new Site(true, 1, ring.ox(), ring.oz(), ground - 1, 0, false);
        String style = Palettes.styleId(id, "plains");
        StyleRules.Context cx = new StyleRules.Context(style, null, size, "river", "flat", "intact", "normal");
        double median = Double.NaN;
        if (!heights.isEmpty()) { int[] h = heights.stream().mapToInt(Integer::intValue).sorted().toArray(); median = h[h.length / 2]; }
        StyleRules.Look look = rules.derive(cx, 0.0, median);
        List<int[]> inside = buildings;
        int ox = ring.ox(), oz = ring.oz();
        java.util.function.BiPredicate<Integer, Integer> plain = (a, b) -> {
            int x = ox + a, z = oz + b;
            for (int[] bx : inside) if (x >= bx[0] - 1 && x <= bx[2] + 1 && z >= bx[1] - 1 && z <= bx[3] + 1) return false;
            return true;
        };
        boolean palisade = palisadeWanted;
        TownWallPiece wall = new TownWallPiece(TradewindLib.TOWN_WALL.get(), site, look.palette(), ring.cells(), look, plain, true, palisade);
        if (!palisade) {
            wall.planFloors((x, z) -> top.applyAsInt(x, z));
            if (reach != null && !within(wall.getBoundingBox(), reach)) {            // a stone wall's plinth reaches 28 blocks out: past the start's reach it would be cut off, so a palisade stands instead
                TownWallPiece round = round(id, buildings, streets, count, size, top, surf, reach, where);
                if (round != null) return new Made(round, ring, true);
                palisade = true;
                ring = bend(VillageWalls.plan(buildings, streets, VillageWalls.MAX_SIDE), buildings, WallShape.PALISADE, top, surf);
                wall = new TownWallPiece(TradewindLib.TOWN_WALL.get(), site, look.palette(), ring.cells(), look, plain, true, true);
            } else if (reach != null) {
                TownWallPiece strong = strongpoints(id, wall, site, look, ring, plain, buildings, streets, ground, top, surf, reach);
                if (strong != null) { wall = strong; wall.planFloors((x, z) -> top.applyAsInt(x, z)); }
            }
            if (!palisade && reach != null) wall = gatehouses(id, wall, site, look, ring, plain, buildings, top, surf, reach);
        }
        if (reach != null && !within(wall.getBoundingBox(), reach)) { TradewindLib.LOGGER.info("village wall: {} at {} skipped (beyond structure reach)", id, where); return null; }
        if (!palisade) wall.median(median);
        TradewindLib.LOGGER.info("village wall: {} {} at {} ({} pieces, {} kept, {} outside, {} gates, ring {}x{}, ground {})", palisade ? "palisade" : "stone wall", id, where, count,
                ring.kept(), ring.dropped(), ring.gates(), ring.width(), ring.depth(), ground);
        return new Made(wall, ring, palisade);
    }

    /** Climbing walls planned lately: a village is planned more than once. Null is remembered as an empty one. */
    private static final java.util.Map<List<Object>, java.util.Optional<CurtainPlan>> CURTAINS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<List<Object>, java.util.Optional<CurtainPlan>> e) { return size() > 128; }
    });

    /** Where the ground is too steep for the walls above: the climbing wall that grown towns get there (MM-522, MM-D881). Null when it does not fit either. */
    private static Made climbing(String id, VillageWalls.Ring ring, List<int[]> buildings, List<int[]> streets, String size, java.util.function.IntBinaryOperator top, java.util.function.IntBinaryOperator surf, ChunkPos reach, int relief) {
        CurtainPlan p = CURTAINS.computeIfAbsent(List.of(id, reach.toLong(), Arrays.deepHashCode(buildings.toArray()), Arrays.deepHashCode(streets.toArray())), k -> {
            long began = System.nanoTime();
            FortPlan.Land land = new FortPlan.Grid(new FortPlan.Land() {
                public int ground(int x, int z) { return top.applyAsInt(x, z); }
                public boolean wet(int x, int z) { return surf.applyAsInt(x, z) > top.applyAsInt(x, z); }
            });
            CurtainPlan c = CurtainPlan.of(buildings, CurtainPlan.lines(streets), (x, z) -> land.wet(x, z) ? Integer.MIN_VALUE : land.ground(x, z));
            boolean stands = c != null && c.walled() >= 0.5 && !c.gates.isEmpty();
            TradewindLib.LOGGER.info("village wall: {} at {} climbing wall, relief {}: {} in {} ms", id, reach, relief, c == null ? "no line" : c.cells.size() + " blocks, " + Math.round(100 * c.walled()) + "% walled, " + c.towers.size() + " towers, "
                    + c.gates.size() + " gates (" + c.gates.stream().filter(CurtainPlan.Gate::house).count() + " gatehouses)" + (stands ? "" : ", not built"), (System.nanoTime() - began) / 1000000);
            return stands ? java.util.Optional.of(c) : java.util.Optional.empty();
        }).orElse(null);
        if (p == null) return null;
        StyleRules.Look look = StyleRules.get().derive(new StyleRules.Context(Palettes.styleId(id, "plains"), null, size, "river", "flat", "intact", "normal"), 0.0, Double.NaN);
        TownWallPiece w = new TownWallPiece(TradewindLib.TOWN_WALL.get(), p, id, look.palette(), look);
        int mx = reach.getMiddleBlockX(), mz = reach.getMiddleBlockZ();
        if (w.fitTo(mx - REACH, mz - REACH, mx + REACH, mz + REACH)) return new Made(w, ring, false);
        TradewindLib.LOGGER.info("village wall: {} at {} climbing wall reaches too far out", id, reach);
        return null;
    }

    /** Places found for castles: a village is planned more than once. */
    private static final java.util.Map<List<Object>, List<CastlePlan.Node>> CASTLES = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<List<Object>, List<CastlePlan.Node>> e) { return size() > 128; }
    });

    /** The same stone wall with a castle or great towers in it (MM-635), or null when the roll or the ground gives none. */
    private static TownWallPiece strongpoints(String id, TownWallPiece wall, Site site, StyleRules.Look look, VillageWalls.Ring ring, java.util.function.BiPredicate<Integer, Integer> plain,
                                              List<int[]> buildings, List<int[]> streets, int ground, java.util.function.IntBinaryOperator top, java.util.function.IntBinaryOperator surf, ChunkPos reach) {
        long seed = reach.toLong() * 0x9E3779B97F4A7C15L ^ 635;
        java.util.Random r = new java.util.Random(seed);
        boolean castle = r.nextDouble() < WallConfig.CASTLE.get();
        int towers = r.nextInt(WallConfig.GREAT_TOWERS.get() + 1);
        if (!castle && towers == 0) return null;
        List<CastlePlan.Node> nodes = CASTLES.get(List.of(id, reach.toLong(), castle, towers, Arrays.hashCode(ring.cells())));
        if (nodes == null) {
            long began = System.nanoTime();
            nodes = CastlePlan.of(wall.lay, site.ox, site.oz, ground, buildings, streets, new FortPlan.Land() {
                public int ground(int x, int z) { return top.applyAsInt(x, z); }
                public boolean wet(int x, int z) { return surf.applyAsInt(x, z) > top.applyAsInt(x, z); }
            }, castle, towers, seed);
            CASTLES.put(List.of(id, reach.toLong(), castle, towers, Arrays.hashCode(ring.cells())), nodes);
            TradewindLib.LOGGER.info("village wall: {} at {} strongpoints: castle {}, towers {}, placed {} in {} ms", id, reach, castle, towers,
                    nodes.stream().map(n -> (n.kind() == CastlePlan.CASTLE ? "castle " : "tower ") + n.x() + "," + n.z()).toList(), (System.nanoTime() - began) / 1000000);
        }
        if (nodes.isEmpty()) return null;
        List<CastlePlan.Node> at = nodes;
        return new TownWallPiece(TradewindLib.TOWN_WALL.get(), site, look.palette(), ring.cells(), look, (a, b) -> {
            for (CastlePlan.Node n : at) if (n.holds(site.ox + a, site.oz + b, 3)) return false;
            return plain.test(a, b);
        }, true, false, nodes);
    }

    /** The same stone wall with a gatehouse over each of its gates that has room for one (MM-522), as the walls of grown towns have. */
    private static TownWallPiece gatehouses(String id, TownWallPiece wall, Site site, StyleRules.Look look, VillageWalls.Ring ring, java.util.function.BiPredicate<Integer, Integer> plain,
                                            List<int[]> buildings, java.util.function.IntBinaryOperator top, java.util.function.IntBinaryOperator surf, ChunkPos reach) {
        List<CastlePlan.Node> gates = CastlePlan.gates(wall.lay, site.ox, site.oz, buildings, wall.castles, new FortPlan.Land() {
            public int ground(int x, int z) { return top.applyAsInt(x, z); }
            public boolean wet(int x, int z) { return surf.applyAsInt(x, z) > top.applyAsInt(x, z); }
        }, TownGate.look(Curtain.Mat.of(id)));
        TradewindLib.LOGGER.info("village wall: {} at {} gatehouses {} of {} gates", id, reach, gates.stream().map(n -> n.x() + "," + n.z()).toList(), ring.gates());
        if (gates.isEmpty()) return wall;
        List<CastlePlan.Node> all = new ArrayList<>(wall.castles);
        all.addAll(gates);
        TownWallPiece w = new TownWallPiece(TradewindLib.TOWN_WALL.get(), site, look.palette(), ring.cells(), look, (a, b) -> {
            for (CastlePlan.Node n : all) if (n.holds(site.ox + a, site.oz + b, 3)) return false;
            return plain.test(a, b);
        }, true, false, all);
        w.village = id;
        w.floors = wall.floors.clone();                              // roads that ask for the gate's floor get the gatehouse's
        for (int i = 0; i + 2 < w.cells.length && w.floors.length == w.cells.length; i += 3) for (CastlePlan.Node n : gates)
            if (w.cells[i + 2] == TownWallPiece.GATE && n.holds(site.ox + w.cells[i], site.oz + w.cells[i + 1], 0)) w.floors[i] = n.floor();
        return w;
    }

    /** Stage of a palisade by the size of the place and a roll: hamlets 1 or 2, villages 1 to 4, towns 3 or 4. Pure. */
    static int stage(int tier, double roll) {
        double[] upTo = tier == 0 ? new double[]{0.55, 0.9, 1, 1} : tier == 1 ? new double[]{0.2, 0.45, 0.75, 1} : new double[]{0, 0, 0.4, 1};
        for (int k = 0; k < 4; k++) if (roll < upTo[k]) return k + 1;
        return 4;
    }

    /** The last plans: road planning generates a village ahead of time, sometimes more than once, and the world does it again. */
    private static final java.util.Map<List<Object>, FortPlan> PLANS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<List<Object>, FortPlan> e) { return size() > 128; }
    });

    /** A round palisade for this village (MM-620), or null when it does not fit: then the plain one on the rectangle is tried. */
    private static TownWallPiece round(String id, List<int[]> buildings, List<int[]> streets, int count, String size, java.util.function.IntBinaryOperator top,
                                       java.util.function.IntBinaryOperator surf, ChunkPos reach, String where) {
        int mx = reach.getMiddleBlockX(), mz = reach.getMiddleBlockZ();
        return round(id, buildings, streets, count, size, top, surf, reach, where, 0, VillageWalls.MAX_SIDE, new int[]{mx - REACH, mz - REACH, mx + REACH, mz + REACH});
    }

    /** As above; {@code wanted} = the stage it must have (0: by size and roll), {@code bounds} = where it must stay. The village's start chunk {@code at} seeds the rolls, so a place that wants a fort wants one at every stage. */
    static TownWallPiece round(String id, List<int[]> buildings, List<int[]> streets, int count, String size, java.util.function.IntBinaryOperator top,
                               java.util.function.IntBinaryOperator surf, ChunkPos reach, String where, int wanted, int maxSide, int[] bounds) {
        List<int[]> core = VillageWalls.core(buildings, VillageWalls.MARGIN, maxSide), others = new ArrayList<>(buildings);
        others.removeAll(core);
        long seed = reach.toLong() * 0x9E3779B97F4A7C15L ^ 620;
        java.util.Random r = new java.util.Random(seed);
        int rolled = Math.max(WallConfig.STAGE_MIN.get(), Math.min(Math.max(WallConfig.STAGE_MIN.get(), WallConfig.STAGE_MAX.get()), stage(WallConfig.tier(size), r.nextDouble())));
        int stage = wanted > 0 ? Math.min(4, wanted) : rolled;
        boolean fort = r.nextDouble() < WallConfig.FORT.get();
        List<Object> key = List.of(id, reach.toLong(), stage, fort, Arrays.deepHashCode(buildings.toArray()), Arrays.deepHashCode(streets.toArray()));
        FortPlan known = PLANS.get(key);
        if (known != null) return new TownWallPiece(TradewindLib.TOWN_WALL.get(), known, id);
        long began = System.nanoTime();
        int[] asked = {0};
        java.util.Set<Long> seen = new java.util.HashSet<>();
        FortPlan p = FortPlan.of(core, streets, others, new FortPlan.Land() {
            public int ground(int x, int z) { if (seen.add(FortPlan.key(x, z))) asked[0]++; return top.applyAsInt(x, z); }
            public boolean wet(int x, int z) { return surf.applyAsInt(x, z) > top.applyAsInt(x, z); }
        }, stage, fort, bounds, seed);
        if (p == null) return null;
        PLANS.put(key, p);
        int[] kinds = new int[6];
        for (FortPlan.Node n : p.nodes) kinds[n.kind()]++;
        TradewindLib.LOGGER.info("village wall: round palisade {} at {} ({} pieces, stage {}, {} blocks, {} gates, {} towers, {} blockhouses, {} watchtowers, {} ways up, fort {}; {} heights read, {} ms)", id, where, count, stage,
                p.loops.get(0).length(), kinds[FortPlan.GATE], kinds[FortPlan.TOWER], kinds[FortPlan.BLOCKHOUSE], kinds[FortPlan.WATCHTOWER], p.ramps.size(), p.fort == null ? "none" : p.fort[0] + "," + p.fort[1], asked[0], (System.nanoTime() - began) / 1_000_000);
        return new TownWallPiece(TradewindLib.TOWN_WALL.get(), p, id);
    }

    /** How far below or above the middle of the wall's line the ground may be before the line goes round it. */
    private static final int DROP = 10, RISE = 14;

    /** The ring led round water and cliffs (MM-619). */
    private static VillageWalls.Ring bend(VillageWalls.Ring r, List<int[]> buildings, WallShape.Style style, java.util.function.IntBinaryOperator top, java.util.function.IntBinaryOperator surf) {
        int[] c = r.cells(), ys = new int[(c.length / 3 + 7) / 8];
        for (int i = 0, k = 0; i + 2 < c.length; i += 24) ys[k++] = top.applyAsInt(r.ox() + c[i], r.oz() + c[i + 1]);
        Arrays.sort(ys);
        int mid = ys[ys.length / 2];
        List<int[]> houses = new ArrayList<>();
        for (int[] b : buildings) houses.add(new int[]{b[0] - r.ox(), b[1] - r.oz(), b[2] - r.ox(), b[3] - r.oz()});
        int[] bent = WallShape.bend(c, r.uR(), r.vB(), houses, style, (u, v) -> {
            int x = r.ox() + u, z = r.oz() + v, y = top.applyAsInt(x, z);
            return y < mid - DROP || y > mid + RISE || surf.applyAsInt(x, z) > y;
        });
        if (bent == c) return r;
        int corners = 0;
        for (int i = 2; i < bent.length; i += 3) if (bent[i] == WallRing.TOWER) corners++;
        TradewindLib.LOGGER.info("village wall: the line at {}, {} bends round water or a cliff ({} corners, {} blocks instead of {})", r.ox(), r.oz(), corners, bent.length / 3, c.length / 3);
        return new VillageWalls.Ring(r.ox(), r.oz(), r.uL(), r.uR(), r.vF(), r.vB(), bent, r.kept(), r.dropped(), r.gates());
    }

    private static boolean within(BoundingBox b, ChunkPos cp) {
        int mx = cp.getMiddleBlockX(), mz = cp.getMiddleBlockZ();
        return b.minX() >= mx - REACH && b.maxX() <= mx + REACH && b.minZ() >= mz - REACH && b.maxZ() <= mz + REACH;
    }
}
