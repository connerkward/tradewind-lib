package io.github.connerkward.tradewindlib;

import java.util.List;

/**
 * Ruin rules, pure (no Minecraft classes) so they are unit-tested offline. A block is classified into a {@link Family}
 * by its registry path and gets an {@link Act} from a hash of (seed, x, y, z): the same block at the same place always
 * gets the same fate, in any chunk order. The style follows vanilla zombie villages (mossy/cracked swaps,
 * doors and torches gone, cobwebs) plus missing roofs, holes in walls and, for the burnt variant, charring.
 * {@link RuinBlocks} turns an Act into a block state.
 */
public final class RuinRules {
    private RuinRules() {}

    public static final int INTACT = 0, RUINED = 1, BURNT = 2;
    /** The one town variant is razed (RUINED = razed). BURNT is the per-building charred-touch mode of it (and the legacy id 2). Share of buildings with touches. */
    public static final double TOUCH_SHARE = 0.3;

    public enum Family { LOG, PLANKS, WOOD_STAIRS, WOOD_SLAB, FENCE, FENCE_GATE, DOOR, TRAPDOOR, LEAVES, WOOL, CARPET, HAY, BOOKSHELF,
        BARREL, LADDER, GLASS, LIGHT, STONE_BRICKS, COBBLE, STONE_STAIRS, STONE_SLAB, STONE_WALL, STONE, MASONRY, GRASS, DIRT, OTHER }

    public enum Act { KEEP, REMOVE, MOSSY, CRACKED, BURN }

    /** Biome class for overgrowth. */
    public enum Climate { TEMPERATE, JUNGLE, SWAMP, TAIGA, SNOWY, DRY }
    /** What a plant or cover block would sit on. */
    public enum Surface { SOIL, SAND, STONE }

    /** Deterministic 0..1 value for a position and salt. */
    public static double unit(long seed, int x, int y, int z, int salt) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L) ^ (salt * 0xD6E8FEB86659FD93L);
        h ^= h >>> 33; h *= 0xFF51AFD7ED558CCDL; h ^= h >>> 33; h *= 0xC4CEB9FE1A85EC53L; h ^= h >>> 33;
        return (h >>> 11) * (1.0 / (1L << 53));
    }

    private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "bamboo", "crimson", "warped");

    private static boolean woody(String p) {
        for (String w : WOODS) if (p.startsWith(w + "_") || p.startsWith("stripped_" + w + "_")) return true;
        return false;
    }

    private static final List<String> MASONRY_WORDS = List.of("stone", "brick", "cobble", "andesite", "diorite", "granite", "deepslate", "sandstone", "tuff", "mud_", "terracotta", "concrete");

    public static Family family(String id) {
        String p = id.substring(id.indexOf(':') + 1);
        if (woody(p)) {
            if (p.endsWith("_planks")) return Family.PLANKS;
            if (p.endsWith("_log") || p.endsWith("_wood") || p.endsWith("_block")) return Family.LOG;
            if (p.endsWith("_stairs")) return Family.WOOD_STAIRS;
            if (p.endsWith("_slab")) return Family.WOOD_SLAB;
            if (p.endsWith("_fence_gate")) return Family.FENCE_GATE;
            if (p.endsWith("_fence")) return Family.FENCE;
            if (p.endsWith("_door")) return Family.DOOR;
            if (p.endsWith("_trapdoor")) return Family.TRAPDOOR;
            if (p.endsWith("_leaves")) return Family.LEAVES;
            return Family.OTHER;
        }
        if (p.endsWith("_leaves")) return Family.LEAVES;
        if (p.endsWith("_wool")) return Family.WOOL;
        if (p.endsWith("_carpet") && !p.equals("moss_carpet")) return Family.CARPET;
        if (p.equals("hay_block")) return Family.HAY;
        if (p.equals("bookshelf")) return Family.BOOKSHELF;
        if (p.equals("barrel")) return Family.BARREL;
        if (p.equals("ladder")) return Family.LADDER;
        if (p.contains("glass")) return Family.GLASS;
        if (p.equals("torch") || p.equals("wall_torch") || p.equals("lantern") || p.equals("soul_lantern") || p.equals("campfire")) return Family.LIGHT;
        if (p.equals("stone_bricks")) return Family.STONE_BRICKS;
        if (p.equals("cobblestone")) return Family.COBBLE;
        if (p.equals("stone_brick_stairs") || p.equals("cobblestone_stairs")) return Family.STONE_STAIRS;
        if (p.equals("stone_brick_slab") || p.equals("cobblestone_slab")) return Family.STONE_SLAB;
        if (p.equals("stone_brick_wall") || p.equals("cobblestone_wall")) return Family.STONE_WALL;
        if (p.equals("stone")) return Family.STONE;
        if (p.equals("grass_block")) return Family.GRASS;
        if (p.equals("dirt") || p.equals("coarse_dirt") || p.equals("dirt_path")) return Family.DIRT;
        if (p.endsWith("_door")) return Family.DOOR;
        for (String k : MASONRY_WORDS) if (p.contains(k)) return Family.MASONRY;
        return Family.OTHER;
    }

    public static boolean isWood(Family f) {
        return switch (f) { case LOG, PLANKS, WOOD_STAIRS, WOOD_SLAB, FENCE, FENCE_GATE, DOOR, TRAPDOOR, LADDER, BOOKSHELF, BARREL -> true; default -> false; };
    }

    /** Per-piece roof loss 0.25 .. 0.80 (burnt buildings lose more). */
    public static double roofLoss(long seed, int px, int py, int pz, int variant) {
        double r = 0.25 + 0.55 * unit(seed, px, py, pz, 11);
        return variant == BURNT ? Math.min(0.95, r + 0.15) : r;
    }

    /**
     * The fate of one block of a ruined building.
     * @param depth blocks below the column's highest block (0 = the roof ridge)
     * @param rel   blocks above the piece's lowest layer (0..1 are the foundation and floor: never removed)
     * @param roofLoss {@link #roofLoss}
     */
    public static Act act(long seed, int x, int y, int z, Family f, int depth, int rel, double roofLoss, int variant) {
        boolean burnt = variant == BURNT;
        if (variant == INTACT) return Act.KEEP;
        double r = unit(seed, x, y, z, 1), r2 = unit(seed, x, y, z, 2);
        // things a ruin has lost
        switch (f) {
            case GLASS: if (r < 0.7) return Act.REMOVE; break;
            case LIGHT: if (r < (burnt ? 1.0 : 0.8)) return Act.REMOVE; break;
            case DOOR: if (r < (burnt ? 0.9 : 0.65)) return Act.REMOVE; break;
            case TRAPDOOR: case FENCE_GATE: if (r < 0.5) return Act.REMOVE; break;
            case LEAVES: if (burnt) return Act.REMOVE; break;
            default: break;
        }
        if (rel >= 2) {
            // missing roof: the top four layers go with probability falling from roofLoss at the ridge
            if (depth <= 3 && r2 < roofLoss * (1.0 - depth * 0.2)) return Act.REMOVE;
            // holes in the walls, more of them higher up
            if (r < 0.04 + (burnt ? 0.05 : 0.0) + 0.012 * Math.min(rel, 6)) return Act.REMOVE;
        }
        if (burnt) {
            if (isWood(f) || f == Family.LEAVES || f == Family.WOOL || f == Family.CARPET || f == Family.HAY) return unit(seed, x, y, z, 3) < 0.88 ? Act.BURN : Act.KEEP;
            switch (f) {
                case STONE_BRICKS: case COBBLE: case STONE_STAIRS: case STONE_SLAB: case STONE_WALL: case STONE:
                    return unit(seed, x, y, z, 3) < 0.5 ? Act.BURN : (f == Family.STONE_BRICKS && r2 < 0.25 ? Act.CRACKED : Act.KEEP);
                case GRASS: case DIRT: return unit(seed, x, y, z, 3) < 0.7 ? Act.BURN : Act.KEEP;
                default: return Act.KEEP;
            }
        }
        double m = unit(seed, x, y, z, 4);
        switch (f) {
            case STONE_BRICKS: return m < 0.25 ? Act.CRACKED : m < 0.55 ? Act.MOSSY : Act.KEEP;
            case COBBLE: case STONE_STAIRS: case STONE_SLAB: case STONE_WALL: return m < 0.45 ? Act.MOSSY : Act.KEEP;
            default: return Act.KEEP;
        }
    }


    // ---- raze: the one ruin model ----------------------------------------------------------------------------------------
    //
    // A ruin is built bottom-up from what survives. Damage is a smooth field over the ground plan (regional lattice 7 blocks x fine lattice 3 blocks),
    // so neighbouring columns break alike: a wall segment, not a column, is the unit. Per column the field gives a survival height per material
    // (stone walls, timber walls, posts); everything at or below it stays, everything above it goes. Nothing is removed below a kept block, so the
    // result is supported by construction; {@link RuinGrowth#prune} only catches what the source building itself left hanging.
    // Heights are counted from the column's own base (the lowest block of the building in that column), not from a box minimum.

    public static boolean isStone(Family f) {
        return switch (f) { case STONE_BRICKS, COBBLE, STONE_STAIRS, STONE_SLAB, STONE_WALL, STONE, MASONRY -> true; default -> false; };
    }

    /** Load-bearing material: when a column loses one of these to the caps, everything above it in that column goes too (stone never hangs over removed timber). */
    public static boolean structural(Family f) {
        return isStone(f) || f == Family.LOG || f == Family.PLANKS || f == Family.WOOD_STAIRS || f == Family.WOOD_SLAB;
    }

    /**
     * Column bases of a building footprint (w x d, index x * d + z). {@code lowest[i]}: y of the column's lowest building block (Integer.MIN_VALUE = none);
     * {@code supported[i]}: the cell under it carries (terrain). A supported column is its own base; a column that hangs (an eave, a balcony, a span over a
     * void) takes the lowest base among supported columns within 2 blocks, so an overhang is judged by the wall it hangs from, not as its own floor.
     * With no supported column near it, a hanging column keeps its own lowest block (a street over a ravine is its own floor).
     */
    public static int[] columnBases(int w, int d, int[] lowest, boolean[] supported) {
        int[] out = new int[lowest.length];
        for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
            int i = x * d + z;
            out[i] = lowest[i];
            if (lowest[i] == Integer.MIN_VALUE || supported[i]) continue;
            int best = Integer.MAX_VALUE;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                int ax = x + dx, az = z + dz;
                if (ax < 0 || az < 0 || ax >= w || az >= d) continue;
                int j = ax * d + az;
                if (lowest[j] != Integer.MIN_VALUE && supported[j]) best = Math.min(best, lowest[j]);
            }
            if (best != Integer.MAX_VALUE && best <= lowest[i]) out[i] = best;
        }
        return out;
    }

    /** Smooth 0..1 value noise at (x, z): bilinear, smoothstepped, lattice {@code cell} blocks. Chunk-order independent (pure function of position). */
    static double smooth(long seed, int salt, int x, int z, int cell) {
        int ix = Math.floorDiv(x, cell), iz = Math.floorDiv(z, cell);
        double fx = (double) Math.floorMod(x, cell) / cell, fz = (double) Math.floorMod(z, cell) / cell;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = unit(seed, ix, 0, iz, salt), b = unit(seed, ix + 1, 0, iz, salt), c = unit(seed, ix, 0, iz + 1, salt), d = unit(seed, ix + 1, 0, iz + 1, salt);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    private static double rawSurvival(long seed, int x, int z) {
        double s = 0.65 * smooth(seed, 31, x, z, 7) + 0.35 * smooth(seed, 32, x, z, 3);
        return Math.max(0, Math.min(1, (s - 0.5) * 2.8 + 0.55));
    }

    private static double minSurvival(long seed, int x, int z, int r) {
        double m = 1;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) m = Math.min(m, rawSurvival(seed, x + dx, z + dz));
        return m;
    }

    /**
     * How much of the building survives at this column, 0 (flattened) .. 1 (shell standing): regional (about house-sized zones) and fine (wall segments),
     * then the minimum over the 3x3 columns around, so a kept course always has kept neighbours on every side: a post never stands alone, and every cap
     * below is monotone in this value.
     */
    public static double survival(long seed, int x, int z) { return minSurvival(seed, x, z, 1); }

    private static int stoneCapOf(double s) { return 1 + (int) Math.round(s * 4 + (s > 0.8 ? (s - 0.8) * 15 : 0)); }
    private static int timberCapOf(double s) { return (int) Math.round(s * 2.4) + (s > 0.8 ? 2 : 0); }

    /** Highest kept height (blocks above the column base) of masonry walls: 1 (foundation only) .. 8 (a shell). */
    public static int stoneCap(long seed, int x, int z) { return stoneCapOf(survival(seed, x, z)); }

    /** Highest kept height of timber walls (planks, stairs, slabs, fences): 0 (floor only) .. 4 (a shell, roof gone). */
    public static int timberCap(long seed, int x, int z) { return timberCapOf(survival(seed, x, z)); }

    /** Highest kept height of log walls and posts: always above the planks, never below 1. */
    public static int logCap(long seed, int x, int z) { return Math.max(1, timberCap(seed, x, z) + 1); }

    /**
     * Highest kept height of a block that hangs (the cell below it was open: a lintel over a door or window, an overhang): the lowest cap of any material over
     * the 5x5 columns around, so every neighbour of any material is kept at least as high and a lintel always touches kept wall.
     */
    public static int hangingCap(long seed, int x, int z) { return timberCapOf(minSurvival(seed, x, z, 2)); }

    // ---- outline (MM-654, MM-D856): a ruin still reads as the building it was ------------------------------------------
    //
    // On top of the survival field most buildings keep one end standing: from one side to about the middle walls, gable and the roof's bare rafters
    // stay up to full height, then the break line falls away to the low walls of the rest. Pure function of the building's box, so every chunk agrees.

    /** Share of buildings that keep an end standing; the others are down to their low walls. */
    public static final double STANDING_SHARE = 0.85;
    static final int FULL = 999;

    /** Which end of a building stands. {@code from} = coordinate of that end, {@code dir} = +1 / -1 into the building, {@code len} = its extent that way, {@code height} = blocks above ground. */
    public record Outline(boolean alongX, int from, int dir, int len, int height) {
        /** Highest kept block above the column's base at (x, z): {@link #FULL} in the standing end, 0 past the break. */
        int cap(long seed, int x, int z) {
            double u = ((alongX ? x : z) - from) * dir / (double) Math.max(1, len - 1);
            double edge = 0.48 + 0.24 * (smooth(seed, 61, x, z, 3) - 0.5);
            if (u <= edge) return FULL;
            return (int) Math.max(0, Math.round(height * (1 - (u - edge) / 0.35)));
        }

        /** As {@link #cap}, lowest over the columns up to {@code r} away. */
        int cap(long seed, int x, int z, int r) {
            int m = FULL;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) m = Math.min(m, cap(seed, x + dx, z + dz));
            return m;
        }
    }

    /** The outline a building with this box keeps; null = nothing stands (a lane, a lamp post, a flat plot, or one of the few that fell completely). */
    public static Outline outline(long seed, int x0, int y0, int z0, int x1, int y1, int z1) {
        int w = x1 - x0 + 1, d = z1 - z0 + 1, h = y1 - y0 + 1;
        if (Math.min(w, d) < 5 || h < 6 || unit(seed, x0, y0, z0, 62) >= STANDING_SHARE) return null;
        boolean alongX = w == d ? unit(seed, x0, y0, z0, 63) < 0.5 : w > d, low = unit(seed, x0, y0, z0, 64) < 0.5;
        return new Outline(alongX, alongX ? (low ? x0 : x1) : (low ? z0 : z1), low ? 1 : -1, alongX ? w : d, h);
    }

    /** The boards between two rafters: a roof block of the standing end that is gone. {@code across}: the block's coordinate along the ridge. */
    static boolean betweenRafters(int across) { return Math.floorMod(across, 3) != 0; }

    /**
     * {@link #razeAct} for a building that keeps an {@link Outline}. Walls and posts stand up to the higher of the two caps; of the roof only the rafters
     * (every third row of stairs) and the ridge stay; upper floors keep patches.
     * @param across coordinate along the ridge for a roof stair ({@code Integer.MIN_VALUE} for any other block)
     */
    public static Act razeAct(long seed, int x, int y, int z, Family f, int rel, int variant, Climate climate, boolean terrace, boolean hanging, Outline o, int across) {
        Act a = razeAct(seed, x, y, z, f, rel, variant, climate, terrace, hanging);
        if (a != Act.REMOVE || o == null || !(structural(f) || f == Family.FENCE)) return a;
        if (rel > (hanging ? o.cap(seed, x, z, 1) : o.cap(seed, x, z))) return Act.REMOVE;
        if (across != Integer.MIN_VALUE && hanging && betweenRafters(across)) return Act.REMOVE;
        if (hanging && f == Family.PLANKS && smooth(seed, 65, x, z, 3) > 0.55) return Act.REMOVE;
        return weathered(seed, x, y, z, f, variant, climate);
    }

    /** How a kept block of a wall or roof has aged: charred timber, moss and cracks in stone. */
    private static Act weathered(long seed, int x, int y, int z, Family f, int variant, Climate climate) {
        boolean burnt = variant == BURNT;
        double r2 = unit(seed, x, y, z, 2), m = unit(seed, x, y, z, 4), b = unit(seed, x, y, z, 3);
        if (!isStone(f)) return b < (burnt ? 0.9 : 0.5) ? Act.BURN : Act.KEEP;
        if (burnt) return b < 0.5 ? Act.BURN : (f == Family.STONE_BRICKS && r2 < 0.25 ? Act.CRACKED : Act.KEEP);
        if (f == Family.MASONRY) return Act.KEEP;
        if (f == Family.STONE_BRICKS && m < 0.2) return Act.CRACKED;
        return m < mossShare(climate) ? Act.MOSSY : Act.KEEP;
    }

    /** Share of ruined stone that turns mossy. */
    public static double mossShare(Climate c) {
        return switch (c) { case JUNGLE, SWAMP -> 0.85; case TEMPERATE -> 0.45; case TAIGA -> 0.35; case SNOWY -> 0.1; case DRY -> 0.02; };
    }

    /**
     * Raze rule: what a block of a razed building becomes. Heights come from the column's survival field ({@link #stoneCap} / {@link #timberCap} / {@link #logCap}).
     * Masonry keeps its walls up to the stone cap, logs stay as charred posts and lower wall courses up to the log cap, planks / stairs / slabs / fences up to the
     * timber cap, floors at rel 0 mostly stay; roofs, doors, glass, lights and furniture go. A {@code terrace} block (retaining wall: masonry with natural terrain
     * beside it at its own height) is never cut.
     * @param rel blocks above the column's base
     */
    public static Act razeAct(long seed, int x, int y, int z, Family f, int rel, int variant, Climate climate) {
        return razeAct(seed, x, y, z, f, rel, variant, climate, false);
    }

    public static Act razeAct(long seed, int x, int y, int z, Family f, int rel, int variant, Climate climate, boolean terrace) {
        return razeAct(seed, x, y, z, f, rel, variant, climate, terrace, false);
    }

    /** @param hanging the original cell below this one was open (a lintel over a door or window, an overhang): it stays only as high as {@link #hangingCap} */
    public static Act razeAct(long seed, int x, int y, int z, Family f, int rel, int variant, Climate climate, boolean terrace, boolean hanging) {
        if (variant == INTACT) return Act.KEEP;
        if (hanging && !terrace && structural(f) && rel > Math.max(1, hangingCap(seed, x, z))) return Act.REMOVE;
        boolean burnt = variant == BURNT;
        double r = unit(seed, x, y, z, 1), r2 = unit(seed, x, y, z, 2), m = unit(seed, x, y, z, 4), b = unit(seed, x, y, z, 3);
        if (isStone(f)) {
            if (!terrace && rel > stoneCap(seed, x, z)) return Act.REMOVE;
            if (burnt) return b < 0.5 ? Act.BURN : (f == Family.STONE_BRICKS && r2 < 0.25 ? Act.CRACKED : Act.KEEP);
            if (f == Family.MASONRY) return Act.KEEP;
            if (f == Family.STONE_BRICKS && m < 0.2) return Act.CRACKED;
            return m < mossShare(climate) ? Act.MOSSY : Act.KEEP;
        }
        if (f == Family.GRASS || f == Family.DIRT) return burnt && b < 0.7 ? Act.BURN : Act.KEEP;
        if (f == Family.LOG) {
            if (rel > logCap(seed, x, z) && !terrace) return Act.REMOVE;
            return b < (burnt ? 0.9 : 0.55) ? Act.BURN : Act.KEEP;   // charred posts and beams
        }
        boolean floorish = f == Family.PLANKS || f == Family.WOOD_SLAB || f == Family.WOOD_STAIRS;
        if (floorish || f == Family.FENCE) {
            if (rel == 0 && f != Family.FENCE) return burnt ? Act.BURN : Act.KEEP;   // floor boards stay (they carry the posts; RuinGrowth turns some to ground)
            if (rel > timberCap(seed, x, z)) return Act.REMOVE;
            return burnt || b < 0.4 ? Act.BURN : Act.KEEP;
        }
        if (f == Family.BARREL || f == Family.BOOKSHELF) return rel <= 1 + timberCap(seed, x, z) && r < 0.35 ? (burnt ? Act.BURN : Act.KEEP) : Act.REMOVE;
        if (f == Family.WOOL || f == Family.CARPET || f == Family.HAY) return rel <= 1 && r < 0.3 ? (burnt ? Act.BURN : Act.KEEP) : Act.REMOVE;
        if (isWood(f) || f == Family.LEAVES) return Act.REMOVE;   // doors, gates, trapdoors, ladders, leaves
        if (rel == 0 && f == Family.OTHER) return Act.KEEP;   // paving, ground-level fabric: streets stay whole
        return Act.REMOVE;
    }

    /** Support pass over one column (legacy, column-wise: a block over air goes). The razes use {@link RuinGrowth#prune} (connection to ground) instead. */
    public static boolean[] unsupported(int[] st, boolean groundBelow) {
        boolean[] out = new boolean[st.length];
        boolean below = groundBelow;
        for (int i = 0; i < st.length; i++) {
            if (st[i] == 0) { below = false; continue; }
            if (!below) { out[i] = true; below = false; }
            else below = st[i] == 2;
        }
        return out;
    }

    /**
     * Is every kept cell connected (26-neighbourhood, the way the floating-fragment metric counts) to something that carries it? Pure: {@code v} says what
     * is fabric, what is an anchor (terrain, or a cell that continues past the region), and removes. Cells not reached from an anchor are removed;
     * a span over a void that touches ground at an end stays whole, a piece cut off from both ends goes completely. Returns how many were removed.
     */
    public interface Voxels {
        boolean fabric(int x, int y, int z);
        /** A non-fabric cell (terrain, or beyond the region's edge) that carries fabric touching it. Called for cells one step outside the region too. */
        boolean anchor(int x, int y, int z);
        void remove(int x, int y, int z);
    }

    public static int prune(Voxels v, int x0, int y0, int z0, int x1, int y1, int z1) {
        int nx = x1 - x0 + 1, ny = y1 - y0 + 1, nz = z1 - z0 + 1;
        if (nx <= 0 || ny <= 0 || nz <= 0) return 0;
        boolean[] fab = new boolean[nx * ny * nz], seen = new boolean[fab.length];
        int count = 0;
        for (int x = 0; x < nx; x++) for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++)
            if (v.fabric(x0 + x, y0 + y, z0 + z)) { fab[(x * ny + y) * nz + z] = true; count++; }
        if (count == 0) return 0;
        int[] queue = new int[count];
        int qh = 0, qt = 0;
        for (int x = 0; x < nx; x++) for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) {
            int i = (x * ny + y) * nz + z;
            if (!fab[i]) continue;
            boolean anchored = false;
            for (int dx = -1; dx <= 1 && !anchored; dx++) for (int dy = -1; dy <= 1 && !anchored; dy++) for (int dz = -1; dz <= 1 && !anchored; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                int ax = x + dx, ay = y + dy, az = z + dz;
                boolean inside = ax >= 0 && ay >= 0 && az >= 0 && ax < nx && ay < ny && az < nz;
                if (inside && fab[(ax * ny + ay) * nz + az]) continue;
                if (v.anchor(x0 + ax, y0 + ay, z0 + az)) anchored = true;
            }
            if (anchored) { seen[i] = true; queue[qt++] = i; }
        }
        while (qh < qt) {
            int i = queue[qh++];
            int z = i % nz, y = (i / nz) % ny, x = i / (nz * ny);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                int ax = x + dx, ay = y + dy, az = z + dz;
                if (ax < 0 || ay < 0 || az < 0 || ax >= nx || ay >= ny || az >= nz) continue;
                int j = (ax * ny + ay) * nz + az;
                if (fab[j] && !seen[j]) { seen[j] = true; queue[qt++] = j; }
            }
        }
        int removed = 0;
        for (int x = 0; x < nx; x++) for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) {
            int i = (x * ny + y) * nz + z;
            if (fab[i] && !seen[i]) { v.remove(x0 + x, y0 + y, z0 + z); removed++; }
        }
        return removed;
    }

    // ---- overgrowth ---------------------------------------------------------------------------------------------------

    /** Share of surface columns that get a cover block. */
    public static double density(Climate c) {
        return switch (c) { case JUNGLE -> 0.65; case SWAMP -> 0.6; case TEMPERATE -> 0.32; case TAIGA -> 0.32; case SNOWY -> 0.55; case DRY -> 0.2; };
    }

    /** Chance per exposed stone face (above the foundation) of a vine. */
    public static double vineChance(Climate c) {
        return switch (c) { case JUNGLE -> 0.35; case SWAMP -> 0.3; case TEMPERATE -> 0.08; case TAIGA -> 0.03; default -> 0.0; };
    }

    private static final String[][][] COVER = new String[6][3][];   // [climate][surface] -> id,weight,id,weight,...
    private static String[] w(String... a) { return a; }
    static {
        // SOIL
        COVER[Climate.JUNGLE.ordinal()][0] = w("short_grass", "30", "fern", "20", "moss_carpet", "10", "jungle_leaves", "12", "azalea", "6", "flowering_azalea", "4", "sweet_berry_bush", "4", "jungle_sapling", "5", "bamboo", "3");
        COVER[Climate.SWAMP.ordinal()][0] = w("short_grass", "28", "fern", "14", "moss_carpet", "16", "oak_leaves", "12", "azalea", "6", "moss_carpet", "6", "blue_orchid", "6", "oak_sapling", "3");
        COVER[Climate.TEMPERATE.ordinal()][0] = w("short_grass", "40", "fern", "12", "moss_carpet", "8", "sweet_berry_bush", "6", "oak_leaves", "8", "dandelion", "5", "poppy", "5", "oak_sapling", "4");
        COVER[Climate.TAIGA.ordinal()][0] = w("fern", "35", "short_grass", "25", "spruce_sapling", "12", "spruce_leaves", "6", "sweet_berry_bush", "6", "moss_carpet", "5");
        COVER[Climate.SNOWY.ordinal()][0] = w("snow", "70", "spruce_sapling", "12", "fern", "6", "dead_bush", "4");
        COVER[Climate.DRY.ordinal()][0] = w("dead_bush", "55", "sand", "25", "short_grass", "8");
        // SAND
        COVER[Climate.JUNGLE.ordinal()][1] = w("dead_bush", "10");
        COVER[Climate.SWAMP.ordinal()][1] = w("dead_bush", "10");
        COVER[Climate.TEMPERATE.ordinal()][1] = w("dead_bush", "25");
        COVER[Climate.TAIGA.ordinal()][1] = w("dead_bush", "20");
        COVER[Climate.SNOWY.ordinal()][1] = w("snow", "80");
        COVER[Climate.DRY.ordinal()][1] = w("dead_bush", "60");
        // STONE (anything else with a sturdy top)
        COVER[Climate.JUNGLE.ordinal()][2] = w("moss_carpet", "55", "jungle_leaves", "22");
        COVER[Climate.SWAMP.ordinal()][2] = w("moss_carpet", "55", "oak_leaves", "15");
        COVER[Climate.TEMPERATE.ordinal()][2] = w("moss_carpet", "45", "oak_leaves", "10");
        COVER[Climate.TAIGA.ordinal()][2] = w("moss_carpet", "30", "spruce_leaves", "10");
        COVER[Climate.SNOWY.ordinal()][2] = w("snow", "90");
        COVER[Climate.DRY.ordinal()][2] = w("sand", "60");
    }

    /** Cover id (path in minecraft:) for a surface, or null. r in 0..1 picks from the climate's table (weights are percent). */
    public static String cover(Climate c, Surface s, double r) {
        String[] t = COVER[c.ordinal()][s.ordinal()];
        double acc = 0; r *= 100;
        for (int i = 0; i < t.length; i += 2) { acc += Integer.parseInt(t[i + 1]); if (r < acc) return t[i]; }
        return null;
    }

    /** Ground block a razed floor (wood remnants, dirt) turns into, or null. */
    public static String groundPatch(Climate c, double r) {
        return switch (c) {
            case JUNGLE -> r < 0.4 ? "grass_block" : r < 0.65 ? "moss_block" : r < 0.75 ? "podzol" : null;
            case SWAMP -> r < 0.3 ? "moss_block" : r < 0.6 ? "grass_block" : r < 0.7 ? "mud" : null;
            case TEMPERATE -> r < 0.3 ? "grass_block" : r < 0.4 ? "moss_block" : null;
            case TAIGA -> r < 0.25 ? "podzol" : r < 0.45 ? "grass_block" : r < 0.5 ? "moss_block" : null;
            case DRY -> r < 0.35 ? "coarse_dirt" : r < 0.6 ? "sand" : null;
            case SNOWY -> r < 0.15 ? "podzol" : null;
        };
    }

    /** Burnt blocks to try (no dark masonry: stone ages by moss and cracks, never by colour; Conner 2026-12-09)  for a family, best first; the last entry is always a vanilla block that exists. null = remove. */
    public static List<String> burntCandidates(Family f) {
        return switch (f) {
            case LOG -> List.of("burnt:burnt_log", "immersive_weathering:charred_log", "minecraft:dark_oak_log");
            case PLANKS -> List.of("burnt:burnt_planks", "immersive_weathering:charred_planks", "minecraft:dark_oak_planks");
            case WOOD_STAIRS -> List.of("burnt:burnt_stairs", "immersive_weathering:charred_stairs", "minecraft:dark_oak_stairs");
            case WOOD_SLAB -> List.of("burnt:burnt_slab", "immersive_weathering:charred_slab", "minecraft:dark_oak_slab");
            case FENCE -> List.of("burnt:burnt_fence", "immersive_weathering:charred_fence", "minecraft:dark_oak_fence");
            case FENCE_GATE -> List.of("burnt:burnt_fencegate", "immersive_weathering:charred_fence_gate", "minecraft:air");
            case DOOR -> List.of("burnt:burnt_door", "minecraft:air");
            case TRAPDOOR -> List.of("burnt:burnt_trapdoor", "minecraft:air");
            case LADDER -> List.of("burnt:burnt_ladder", "minecraft:air");
            case BOOKSHELF -> List.of("burnt:burnt_bookshelf", "minecraft:coal_block");
            case BARREL -> List.of("burnt:burnt_barrel", "minecraft:coal_block");
            case LEAVES -> List.of("burnt:burnt_leaves", "minecraft:air");
            case WOOL -> List.of("burnt:burnt_wool", "minecraft:black_wool");
            case CARPET -> List.of("burnt:burnt_carpet", "minecraft:black_carpet");
            case HAY -> List.of("burnt:burnt_hay", "minecraft:coal_block");
            case STONE_BRICKS -> List.of("minecraft:cracked_stone_bricks");
            case COBBLE -> List.of("minecraft:cobblestone");
            case STONE_STAIRS -> List.of("minecraft:stone_brick_stairs");
            case STONE_SLAB -> List.of("minecraft:stone_brick_slab");
            case STONE_WALL -> List.of("minecraft:stone_brick_wall");
            case STONE -> List.of("minecraft:stone");
            case GRASS -> List.of("burnt:burnt_grass", "minecraft:coarse_dirt");
            case DIRT -> List.of("burnt:burnt_dirt", "minecraft:coarse_dirt");
            default -> List.of();
        };
    }

    /** Soot / ash for the floor and the ground: first existing block wins. */
    public static final List<String> ASH_CARPET = List.of("minecraft:gray_carpet");
    public static final List<String> SOOT_LAYER = List.of("immersive_weathering:soot", "minecraft:gray_carpet");

    /** mossy_/cracked_ sibling of a vanilla stone id path, or null. */
    public static String mossyOf(String path) {
        if (path.equals("stone_bricks")) return "mossy_stone_bricks";
        if (path.startsWith("stone_brick_")) return "mossy_" + path;
        if (path.equals("cobblestone") || path.startsWith("cobblestone_")) return "mossy_" + path;
        return null;
    }
    public static String crackedOf(String path) { return path.equals("stone_bricks") ? "cracked_stone_bricks" : null; }

    /** Deterministic variant roll for a canal-town start: NOT used by the weighted structure set (which picks the id). */
    public static int variantFor(long seed, int cx, int cz, double chance, double burntShare) {
        double r = unit(seed, cx, 0, cz, 99);
        if (r >= chance) return INTACT;
        return unit(seed, cx, 1, cz, 98) < burntShare ? BURNT : RUINED;
    }
}
