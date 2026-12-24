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

    /** Most rise along the line of a palisade built round a village that already stands. */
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
        for (StructurePiece p : start.getPieces()) if (p instanceof TownWallPiece || p instanceof RuinPiece) { TradewindLib.LOGGER.info("village wall: {} at {} has a {} already, none added", id, cp, p.getClass().getSimpleName()); return null; }

        List<int[]> buildings = new ArrayList<>(), streets = new ArrayList<>();
        List<Integer> heights = new ArrayList<>();
        int count = collect(start.getPieces(), buildings, streets, heights);
        String size = sizeOf(count);
        int tier = WallConfig.tier(size);
        int kind = choose(roll(seed, cp.x, cp.z), WallConfig.at(WallConfig.STONE.get(), tier), WallConfig.at(WallConfig.PALISADE.get(), tier));
        if (kind == 0) { TradewindLib.LOGGER.info("village wall: {} at {} none rolled ({} pieces, {}, roll {})", id, cp, count, size, String.format("%.2f", roll(seed, cp.x, cp.z))); return null; }
        java.util.function.IntBinaryOperator top = (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lha, rs) - 1;
        java.util.function.IntBinaryOperator surf = (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lha, rs) - 1;
        Made m = make(id, kind == 1, buildings, streets, heights, count, size, top, surf, cp, "start " + cp);
        if (m == null) return null;
        List<StructurePiece> pieces = new ArrayList<>(start.getPieces());
        pieces.add(m.wall());
        return new StructureStart(self, cp, refs, new PiecesContainer(pieces));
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
            if (name.contains("street") || name.contains("/road") || name.contains("/path")) { streets.add(box); continue; }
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
        // posts follow any slope, masonry does not: a palisade put round a standing village may climb a hillside
        int most = palisadeWanted && reach == null ? Math.max(PALISADE_RELIEF, WallConfig.MAX_RELIEF.get()) : WallConfig.MAX_RELIEF.get();
        if (relief > most || wet > samples * WallConfig.MAX_WET.get()) {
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
                palisade = true;
                wall = new TownWallPiece(TradewindLib.TOWN_WALL.get(), site, look.palette(), ring.cells(), look, plain, true, true);
            }
        }
        if (reach != null && !within(wall.getBoundingBox(), reach)) { TradewindLib.LOGGER.info("village wall: {} at {} skipped (beyond structure reach)", id, where); return null; }
        if (!palisade) wall.median(median);
        TradewindLib.LOGGER.info("village wall: {} {} at {} ({} pieces, {} kept, {} outside, {} gates, ring {}x{}, ground {})", palisade ? "palisade" : "stone wall", id, where, count,
                ring.kept(), ring.dropped(), ring.gates(), ring.width(), ring.depth(), ground);
        return new Made(wall, ring, palisade);
    }

    private static boolean within(BoundingBox b, ChunkPos cp) {
        int mx = cp.getMiddleBlockX(), mz = cp.getMiddleBlockZ();
        return b.minX() >= mx - REACH && b.maxX() <= mx + REACH && b.minZ() >= mz - REACH && b.maxZ() <= mz + REACH;
    }
}
