package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.List;

/**
 * Second half of a raze (ruined / burnt building): after {@link RuinRules#razeAct} has cut a building down, every column
 * gets a support pass (nothing floats: a block stays only on terrain, the lowest layer or a block that can carry it) and
 * the biome's overgrowth. One implementation for both callers, over {@link Cells}: the world for {@link RuinPiece} and
 * the processed block list for {@link RuinProcessor}.
 */
public final class RuinGrowth {
    private RuinGrowth() {}

    public interface Cells {
        BlockState get(int x, int y, int z);
        void set(int x, int y, int z, BlockState s);
        /** May this cell be written (inside the piece / chunk)? */
        boolean writable(int x, int y, int z);
        /** Does the terrain at this cell carry a block placed above it? (cell under a column that starts above the lowest layer) */
        boolean ground(int x, int y, int z);
        /** Natural terrain (hillside stone, gravel, sand ...) inside the piece box: never razed, never removed by the support pass. Default: nothing is. */
        default boolean keep(int x, int y, int z) { return false; }
        /** May a street / floor block over a hollow be propped on fill down here (an empty cell inside the chunk, at most {@link #FILL_MAX} below the layer)? */
        default boolean fillable(int x, int y, int z) { return false; }
        /** A cell outside the writable region that continues the building (the next chunk of the same house box): its fabric is judged there, not here. */
        default boolean beyond(int x, int y, int z) { return false; }
        /** Building fabric of the raze: a solid block that is not natural terrain and may be written. */
        default boolean fabric(int x, int y, int z) {
            BlockState s = get(x, y, z);
            return !s.isAir() && s.getFluidState().isEmpty() && writable(x, y, z) && !keep(x, y, z);
        }
        /** Does this non-fabric cell carry fabric touching it (terrain, a neighbouring structure, the next chunk of the building)? */
        default boolean anchor(int x, int y, int z) {
            return keep(x, y, z) || beyond(x, y, z) || (!writable(x, y, z) && bearing(get(x, y, z)));
        }
    }

    /**
     * Connection pass (the one support model of every razed building): fabric in the box (x0..z1) that is not 26-connected to an anchor is removed
     * ({@link RuinRules#prune}). A street or deck over a void stays whole when it reaches ground at an end and goes completely when it does not.
     * Returns how many blocks were removed.
     */
    public static int prune(Cells c, int x0, int y0, int z0, int x1, int y1, int z1) {
        return RuinRules.prune(new RuinRules.Voxels() {
            public boolean fabric(int x, int y, int z) { return c.fabric(x, y, z); }
            public boolean anchor(int x, int y, int z) { return c.anchor(x, y, z); }
            public void remove(int x, int y, int z) { c.set(x, y, z, AIR); }
        }, x0, y0, z0, x1, y1, z1);
    }

    /** Deepest prop under a ground-level block that hangs over a ravine / cave mouth when the village is razed. */
    public static final int FILL_MAX = 24;

    /** Natural terrain block (what a hillside is made of), not village fabric: base stone, dirt, loose sand, gravel, clay, snow, mud, moss. Sandstone / terracotta are not listed (desert villages build with them). */
    private static final java.util.Set<String> NATURAL = java.util.Set.of("stone", "granite", "diorite", "andesite", "tuff", "deepslate", "cobbled_deepslate", "dirt", "grass_block",
            "podzol", "coarse_dirt", "rooted_dirt", "mycelium", "sand", "red_sand", "gravel", "clay", "snow_block", "powder_snow", "mud", "moss_block", "packed_ice", "ice",
            "bedrock", "calcite", "dripstone_block", "blue_ice", "smooth_basalt", "basalt", "coal_ore", "iron_ore", "copper_ore", "gold_ore", "redstone_ore", "lapis_ore");
    public static boolean natural(BlockState s) { return NATURAL.contains(RuinBlocks.idOf(s).replaceFirst("^minecraft:", "")) && RuinBlocks.idOf(s).startsWith("minecraft:"); }

    /** Is this block ground-level street / floor material that should be propped, not deleted, when it hangs over a hollow? */
    static boolean propped(BlockState s) {
        RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(s));
        return f == RuinRules.Family.GRASS || f == RuinRules.Family.DIRT || f == RuinRules.Family.COBBLE || f == RuinRules.Family.STONE_BRICKS
                || RuinBlocks.idOf(s).endsWith("gravel") || RuinBlocks.idOf(s).endsWith("_path");
    }

    public static final BlockState AIR = Blocks.AIR.defaultBlockState();

    public static boolean bearing(BlockState s) { return !s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty(); }
    public static boolean sturdyTop(BlockState s) { return s.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.UP); }

    public static RuinRules.Climate climate(LevelReader level, BlockPos p) {
        Holder<Biome> h = level.getBiome(p);
        if (h.is(BiomeTags.IS_JUNGLE)) return RuinRules.Climate.JUNGLE;
        if (h.is(Biomes.SWAMP) || h.is(Biomes.MANGROVE_SWAMP)) return RuinRules.Climate.SWAMP;
        Biome b = h.value();
        if (b.coldEnoughToSnow(p)) return RuinRules.Climate.SNOWY;
        if (h.is(BiomeTags.IS_TAIGA)) return RuinRules.Climate.TAIGA;
        if (!b.hasPrecipitation() && b.getBaseTemperature() >= 0.95f) return RuinRules.Climate.DRY;
        return RuinRules.Climate.TEMPERATE;
    }

    private static RuinRules.Surface surface(BlockState s) {
        String p = RuinBlocks.idOf(s);
        p = p.substring(p.indexOf(':') + 1);
        if (p.equals("grass_block") || p.equals("dirt") || p.equals("coarse_dirt") || p.equals("podzol") || p.equals("moss_block")
                || p.equals("mud") || p.equals("rooted_dirt") || p.equals("mycelium")) return RuinRules.Surface.SOIL;
        if (p.equals("sand") || p.equals("red_sand")) return RuinRules.Surface.SAND;
        return RuinRules.Surface.STONE;
    }

    private static final java.util.Set<String> PLANTS = java.util.Set.of("short_grass", "fern", "sweet_berry_bush", "dandelion", "poppy",
            "blue_orchid", "azalea", "flowering_azalea", "jungle_sapling", "oak_sapling", "spruce_sapling", "bamboo");

    /** Would {@code id} survive on {@code below}? (plants need ground; carpets, snow, sand, leaves need a sturdy top) */
    private static boolean canStand(String id, BlockState below, RuinRules.Surface sf) {
        if (id.equals("dead_bush")) return sf != RuinRules.Surface.STONE;
        if (id.equals("bamboo")) return sf != RuinRules.Surface.STONE;
        if (PLANTS.contains(id)) return sf == RuinRules.Surface.SOIL && !RuinBlocks.idOf(below).endsWith("sand");
        return sturdyTop(below);
    }

    private static BlockState state(String id, double r2) {
        BlockState s = RuinBlocks.first(List.of("minecraft:" + id), null);
        if (s == null) return null;
        if (s.hasProperty(BlockStateProperties.PERSISTENT)) s = s.setValue(BlockStateProperties.PERSISTENT, true);
        if (s.hasProperty(BlockStateProperties.LAYERS)) { IntegerProperty l = BlockStateProperties.LAYERS; s = s.setValue(l, 1 + (int) (r2 * 3)); }
        return s;
    }

    /** A street / floor over a ravine or cave mouth: prop it on fill down to real ground (a razed village is not a hole in the ground). Run before {@link #prune}. */
    public static void fill(Cells c, int x, int z, int yMin, int yMax) {
        int first = -1;
        for (int i = 0; i <= yMax - yMin; i++) {
            BlockState s = c.get(x, yMin + i, z);
            if (!s.isAir() && s.getFluidState().isEmpty()) { first = i; break; }
        }
        if (first != 0 || c.ground(x, yMin - 1, z) || !propped(c.get(x, yMin, z))) return;
        int y = yMin - 1, depth = 0;
        while (depth < FILL_MAX && c.fillable(x, y, z) && !c.ground(x, y, z)) { y--; depth++; }
        if (c.ground(x, y, z) && depth > 0)
            for (int yy = y + 1; yy < yMin; yy++) c.set(x, yy, z, yy >= yMin - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState());
    }

    /** Overgrowth and rubble for the building column (x, z) between yMin (the piece's lowest layer) and yMax, after {@link #prune}. {@code debris}: a timber block this column lost (collapsed onto the floor), or null. */
    public static void column(Cells c, RuinRules.Climate cl, int variant, long seed, int x, int z, int yMin, int yMax, BlockState debris) {
        boolean burnt = variant == RuinRules.BURNT;
        int top = Integer.MIN_VALUE;
        for (int y = yMax; y >= yMin; y--) {
            BlockState s = c.get(x, y, z);
            if (!s.isAir() && s.getFluidState().isEmpty()) { top = y; break; }
        }
        if (top == Integer.MIN_VALUE || !c.writable(x, top + 1, z)) return;

        BlockState topState = c.get(x, top, z);
        RuinRules.Family tf = RuinRules.family(RuinBlocks.idOf(topState));
        // collapsed timber: a plank, slab or log of what this column lost lies on the floor (placed on the real top block, which must carry it)
        if (debris != null && top - yMin <= 1 && sturdyTop(topState) && c.get(x, top + 1, z).isAir() && RuinRules.unit(seed, x, top, z, 45) < 0.16) {
            BlockState d = debris;
            if (d.hasProperty(BlockStateProperties.AXIS)) d = d.setValue(BlockStateProperties.AXIS, RuinRules.unit(seed, x, top, z, 46) < 0.5 ? Direction.Axis.X : Direction.Axis.Z);
            if (d.hasProperty(BlockStateProperties.WATERLOGGED)) d = d.setValue(BlockStateProperties.WATERLOGGED, false);
            c.set(x, top + 1, z, d);
            return;
        }
        // a razed floor of wood or bare dirt turns to biome ground
        if (top - yMin <= 1 && (RuinRules.isWood(tf) || tf == RuinRules.Family.DIRT || tf == RuinRules.Family.GRASS) && tf != RuinRules.Family.LOG && !burnt) {
            String g = RuinRules.groundPatch(cl, RuinRules.unit(seed, x, top, z, 40));
            BlockState gs = g == null ? null : state(g, 0);
            if (gs != null && c.writable(x, top, z)) { c.set(x, top, z, gs); topState = gs; tf = RuinRules.Family.DIRT; }
        }
        // cover on top: grass / ferns / moss / bushes by biome, a thin ash and a few pioneers when burnt
        if (tf != RuinRules.Family.LOG && c.get(x, top + 1, z).isAir()
                && RuinRules.unit(seed, x, top, z, 42) < RuinRules.density(cl) * (burnt ? 0.25 : 1.0)) {
            RuinRules.Surface sf = surface(topState);
            String id = burnt && RuinRules.unit(seed, x, top, z, 44) < 0.4 ? "gray_carpet" : RuinRules.cover(cl, sf, RuinRules.unit(seed, x, top, z, 41));
            BlockState cs = id == null ? null : state(id, RuinRules.unit(seed, x, top, z, 43));
            if (cs != null && canStand(id, topState, sf)) c.set(x, top + 1, z, cs);
        }
        // vines on exposed stone faces
        double vp = burnt ? 0 : RuinRules.vineChance(cl);
        if (vp > 0) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int nx = x + d.getStepX(), nz = z + d.getStepZ();
                for (int y = yMin + 2; y <= top; y++) {
                    if (RuinRules.unit(seed, x * 4 + d.get2DDataValue(), y, z, 7) >= vp) continue;
                    BlockState wall = c.get(x, y, z);
                    if (wall.isAir() || !wall.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, d)) continue;
                    BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(d.getOpposite()), true);
                    int len = 1 + (int) (RuinRules.unit(seed, x, y, z, 8) * 3);
                    for (int k = 0; k < len; k++) {
                        if (!c.writable(nx, y - k, nz) || !c.get(nx, y - k, nz).isAir()) break;
                        c.set(nx, y - k, nz, vine);
                    }
                }
            }
        }
        if (burnt && top - yMin <= 3 && RuinRules.unit(seed, x, top, z, 50) < 0.012) beam(c, x, top, z, seed);
    }

    /** A fallen charred beam lying on the solid top at (x, top, z): every cell of it needs a sturdy block directly below, else it stops (never over water or air). */
    public static void beam(Cells c, int x, int top, int z, long seed) {
        BlockState topState = c.get(x, top, z);
        if (!sturdyTop(topState) || !c.get(x, top + 1, z).isAir()) return;
        BlockState log = RuinBlocks.first(RuinRules.burntCandidates(RuinRules.Family.LOG), null);
        if (log == null || !log.hasProperty(BlockStateProperties.AXIS)) return;
        boolean alongX = RuinRules.unit(seed, x, top, z, 51) < 0.5;
        int len = 2 + (int) (RuinRules.unit(seed, x, top, z, 52) * 3);
        log = log.setValue(BlockStateProperties.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
        for (int k = 0; k < len; k++) {
            int bx = x + (alongX ? k : 0), bz = z + (alongX ? 0 : k);
            if (!c.writable(bx, top + 1, bz) || !c.get(bx, top + 1, bz).isAir() || !sturdyTop(c.get(bx, top, bz))) break;
            c.set(bx, top + 1, bz, log);
        }
    }
}
