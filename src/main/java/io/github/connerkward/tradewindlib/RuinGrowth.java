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

    /** Support pass and overgrowth for the building column (x, z) between yMin (the piece's lowest layer) and yMax. */
    public static void column(Cells c, RuinRules.Climate cl, int variant, long seed, int x, int z, int yMin, int yMax) {
        boolean burnt = variant == RuinRules.BURNT;
        int n = yMax - yMin + 1;
        int[] st = new int[n];
        int first = -1;
        for (int i = 0; i < n; i++) {
            BlockState s = c.get(x, yMin + i, z);
            if (s.isAir() || !s.getFluidState().isEmpty()) continue;
            st[i] = bearing(s) ? 2 : 1;
            if (first < 0) first = i;
        }
        if (first < 0) return;
        // blocks of this column start at `first`; cut the leading gap off and ask whether the terrain under the first carries
        int[] col = java.util.Arrays.copyOfRange(st, first, n);
        boolean groundBelow = c.ground(x, yMin + first - 1, z);   // the lowest layer too: a floor over water or a hollow does not stay
        boolean[] gone = RuinRules.unsupported(col, groundBelow);
        int top = Integer.MIN_VALUE;
        for (int i = 0; i < col.length; i++) {
            int y = yMin + first + i;
            if (gone[i]) { if (c.writable(x, y, z)) c.set(x, y, z, AIR); }
            else if (col[i] != 0) top = y;
        }
        if (top == Integer.MIN_VALUE || !c.writable(x, top + 1, z)) return;

        BlockState topState = c.get(x, top, z);
        RuinRules.Family tf = RuinRules.family(RuinBlocks.idOf(topState));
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
