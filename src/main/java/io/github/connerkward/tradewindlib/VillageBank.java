// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * River-bank ground for third-party villages (MM-D557, Conner Q274 A: "make sure ground / quay blending looks really good"). G3 now lets a village stand
 * with up to a quarter of its footprint over a river; jigsaw villages are placed from noise heights and know nothing of the water, so a street laid with
 * terrain matching on a river surface is a row of path blocks floating on water, and house pieces stand on stilts of water. Run per chunk inside
 * {@link SettlementSupportFeature}'s pass (top_layer_modification, after every piece and the river disks are placed), it:
 * <ol>
 *   <li>fills water under a piece: inside a piece box, the water directly under a solid block is filled with dirt down to the river bed (stone below 3);</li>
 *   <li>builds the bank: outside the boxes, river water no deeper than {@link #BANK_DEPTH} within {@link #BANK_REACH} blocks (round distance, so the
 *       edge is rounded in plan and swallows the square corners CarveShield's pad leaves) of a piece standing at the water line is raised to the water
 *       line, grass on dirt;</li>
 *   <li>lays a quay: deeper water within {@link #QUAY_REACH} of a STREET piece gets a stone landing, stone bricks at the water line on stone, rounded
 *       the same way, so a street meets the water at a walkable edge instead of a drop off a path block;</li>
 *   <li>closes thin shallow pockets: water at most 1 deep within {@link #POCKET_REACH} is filled, so no 1-block moat is left between the new bank and
 *       the old shore.</li>
 * </ol>
 * A house template whose lowest layer is its floor stands one block above a sea-level river, with air between: (1) finds no block on the water there. So
 * inside a house's own box ({@link #footing}) the ground is built up to the floor under every block of the lowest layer, and the open rest of the box
 * (porch, yard, the corners round a gable) becomes bank at the water line (MM-626). Swamp villages keep their stilts over the water ({@link #STILTS}).
 *
 * Writes only the chunk it is given, from the piece geometry and that chunk's own blocks, so the result does not depend on the order the chunks run in.
 * Settlements that own their water (canal towns, cliff villages, harbours, port towns, ocean and boardwalk villages) are not touched.
 */
public final class VillageBank {
    private VillageBank() {}

    public static final int BANK_DEPTH = 3, BANK_REACH = 5, QUAY_REACH = 3, POCKET_REACH = 8, BASIN_DEPTH = 4;
    /** Settlement ids that keep their own water front. */
    public static final Pattern OWN_WATER = Pattern.compile(
            "^(tradewind_canal_villages|tradewind_cliff_villages|tradewind_harbor_villages|ports):|tidal|seafarer|harbo|port_town|boardwalk|ocean|pirate|waterside|watertown|canal|island");
    /** Kill switch for experiments only: -Dtradewind.villageBank=false. */
    static final boolean ON = !"false".equals(System.getProperty("tradewind.villageBank"));

    /** Settlement ids built on stilts over open water on purpose: the open part of their boxes stays water, only posts get a footing. */
    public static final Pattern STILTS = Pattern.compile("swamp|mangrove|beach");
    /** How far below a house's lowest layer water may lie and still be under the house (a bridge deck or a house up on the bank is not). */
    public static final int FOOTING_GAP = 4;

    /**
     * Pure: up to which y a column inside a house's box is built up when open water stands at {@code waterY} below its lowest layer {@code minY}, or
     * {@link Integer#MIN_VALUE} for not at all. Water at or above {@code minY} is the template's own (a well, a farm, a fishing hut).
     */
    public static int footing(int minY, int waterY, boolean foot, boolean stilts, boolean plannedStream) {
        if (waterY >= minY || waterY < minY - FOOTING_GAP) return Integer.MIN_VALUE;
        if (foot) return minY - 1;
        return stilts || plannedStream ? Integer.MIN_VALUE : waterY;
    }

    /** A piece box {minX, minY, minZ, maxX, maxY, maxZ} and whether it is a street (terrain-matching jigsaw element). */
    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean street, boolean stilts, boolean waterside) {
        public Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean street) { this(minX, minY, minZ, maxX, maxY, maxZ, street, false, false); }
        boolean inside(int x, int z) { return x >= minX && x <= maxX && z >= minZ && z <= maxZ; }
        /** round (Euclidean) horizontal distance from the box, 0 inside */
        double dist(int x, int z) {
            int dx = Math.max(0, Math.max(minX - x, x - maxX)), dz = Math.max(0, Math.max(minZ - z, z - maxZ));
            return Math.sqrt(dx * dx + dz * dz);
        }
    }

    public static boolean bankable(String id) { return !OWN_WATER.matcher(id).find(); }

    /** What a column outside the boxes becomes. */
    public enum Fill { NONE, BANK, QUAY }

    /**
     * Pure decision for a column outside every box, whose top is water at {@code waterY} over a bed at {@code bedY} (the highest non-water block below).
     * Only pieces standing at the water line count (box bottom within 4 below to 2 above it): a house up on the bank or a bridge deck far above the
     * river does not reshape the river.
     */
    public static Fill decide(List<Box> boxes, int x, int z, int waterY, int bedY) {
        return decide(boxes, x, z, waterY, bedY, false);
    }

    /**
     * @param noiseDryAbove the generator's own terrain (no structures) is dry land at or above {@code waterY} here, inside the village's box: the water is a
     *        basin the village's beard terrain adaptation dug below sea level (straight-edged ponds along piece edges, ctov medium plains at 360,-921 on seed
     *        291), so it is filled back to the water line whatever its distance from a piece
     */
    public static Fill decide(List<Box> boxes, int x, int z, int waterY, int bedY, boolean noiseDryAbove) {
        return decide(boxes, x, z, waterY, bedY, noiseDryAbove, false);
    }

    /**
     * @param plannedStream a Streams Reflowing channel is planned within 3 blocks: never filled. SR carves its channels after the noise, so the noise reads
     *        dry there and the basin test would fill the stream bed (a village_plains test: a channel through the village box went to grass).
     */
    public static Fill decide(List<Box> boxes, int x, int z, int waterY, int bedY, boolean noiseDryAbove, boolean plannedStream) {
        int depth = waterY - bedY;
        if (depth <= 0 || plannedStream) return Fill.NONE;
        if (noiseDryAbove && depth <= BASIN_DEPTH) {
            for (Box b : boxes) if (b.inside(x, z)) return Fill.NONE;
            return Fill.BANK;
        }
        double near = Double.MAX_VALUE, nearStreet = Double.MAX_VALUE;
        for (Box b : boxes) {
            if (b.inside(x, z)) return Fill.NONE;
            if (b.minY() > waterY + 2 || b.minY() < waterY - 4 - (b.street() ? 8 : 0) || b.maxY() < waterY) continue;
            double d = b.dist(x, z);
            near = Math.min(near, d);
            if (b.street()) nearStreet = Math.min(nearStreet, d);
        }
        if ((depth <= BANK_DEPTH || noiseDryAbove) && near <= BANK_REACH) return Fill.BANK;   // dry terrain however deep: a cave or ravine flooded at sea level (MM-626)
        if (nearStreet <= QUAY_REACH) return Fill.QUAY;
        if (depth <= 1 && near <= POCKET_REACH) return Fill.BANK;
        return Fill.NONE;
    }

    private static boolean nearHouse(List<Box> boxes, int x, int z) {
        for (Box b : boxes) if (b.dist(x, z) <= BANK_REACH) return true;
        return false;
    }

    private static boolean water(BlockState s) { return s.getFluidState().is(FluidTags.WATER) && (s.is(Blocks.WATER) || s.canBeReplaced()); }

    /** Water, or the ice a cold biome froze it to. Not for blocks inside a template: an igloo's ice is its own. */
    private static boolean lake(BlockState s) { return water(s) || s.is(Blocks.ICE); }

    private static boolean soft(BlockState s) {   // floats on or grows in the water: lily pads, seagrass, kelp
        return s.isAir() || s.is(Blocks.LILY_PAD) || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT);
    }

    public interface NoiseDry { boolean test(int x, int z, int waterY); }

    /** {under-piece columns filled, bank columns, quay columns}. */
    public static int[] apply(WorldGenLevel level, ChunkPos cp, List<Box> boxes) {
        return apply(level, cp, boxes, List.of(), null);
    }

    /**
     * @param starts whole-start boxes {minX, minZ, maxX, maxZ, scan bottom y, scan top y} of the villages: inside them, water where {@code noiseDry} says the generator's terrain
     *        was dry land at or above the water line is a beard-dug basin and is filled (see {@link #decide(List, int, int, int, int, boolean)})
     * @param noiseDry (x, z, waterY) -> the structure-free generator terrain at (x, z) holds no water and its ground is at or above waterY; null = never
     */
    public static int[] apply(WorldGenLevel level, ChunkPos cp, List<Box> boxes, List<int[]> starts, NoiseDry noiseDry) {
        return apply(level, cp, boxes, starts, noiseDry, null);
    }

    /** @param streams the Streams plan (null = none): water within 3 of a planned channel is the stream's, never filled */
    public static int[] apply(WorldGenLevel level, ChunkPos cp, List<Box> boxes, List<int[]> starts, NoiseDry noiseDry,
                              io.github.connerkward.tradewindlib.streams.StreamsPlan streams) {
        int under = 0, bank = 0, quay = 0;
        if (!ON || boxes.isEmpty()) return new int[]{0, 0, 0};
        int floor = level.getMinBuildHeight() + 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) {
            for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++) {
                int top = Integer.MIN_VALUE, low = Integer.MAX_VALUE;
                boolean in = false;
                for (Box b : boxes) {
                    if (b.dist(x, z) > POCKET_REACH) continue;
                    top = Math.max(top, b.maxY() + 2);
                    low = Math.min(low, b.minY() - 16);
                    if (b.inside(x, z)) in = true;
                }
                if (top == Integer.MIN_VALUE) {
                    for (int[] st : starts) if (x >= st[0] - 4 && x <= st[2] + 4 && z >= st[1] - 4 && z <= st[3] + 4) { top = st[5]; low = st[4]; break; }
                    if (top == Integer.MIN_VALUE) continue;
                }
                low = Math.max(low, floor);
                if (in) {
                    // (1) water directly under a solid block: fill it down to the bed
                    boolean filled = false;
                    for (int y = top; y > low; y--) {
                        BlockState s = level.getBlockState(m.set(x, y, z));
                        if (!water(s)) continue;
                        BlockState above = level.getBlockState(m.set(x, y + 1, z));
                        if (!above.isSolid() || above.is(Blocks.ICE)) continue;   // the ice of a frozen lake is no building: below
                        int yy = y;
                        while (yy > low && water(level.getBlockState(m.set(x, yy, z)))) {
                            level.setBlock(m, (y - yy < 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
                            yy--;
                        }
                        filled = true;
                        y = yy;
                    }
                    for (Box b : boxes) {
                        if (b.street() || b.waterside() || !b.inside(x, z)) continue;   // a pier, a fishing hut or a bridge keeps the water under it
                        int waterY = b.minY() - 1;
                        while (waterY > low && waterY >= b.minY() - FOOTING_GAP && soft(level.getBlockState(m.set(x, waterY, z)))) waterY--;
                        if (!lake(level.getBlockState(m.set(x, waterY, z)))) continue;
                        boolean foot = level.getBlockState(m.set(x, b.minY(), z)).isSolid();
                        int to = footing(b.minY(), waterY, foot, b.stilts(), !foot && streams != null && streams.waterWithin(x, z, x, z, 3, Integer.MIN_VALUE / 2));
                        if (to == Integer.MIN_VALUE) continue;
                        int bed = waterY;
                        while (bed > low && (lake(level.getBlockState(m.set(x, bed, z))) || soft(level.getBlockState(m)))) bed--;
                        for (int yy = bed + 1; yy <= to; yy++)
                            level.setBlock(m.set(x, yy, z), (yy == to && !foot ? Blocks.GRASS_BLOCK : to - yy < 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
                        if (level.getBlockState(m.set(x, to + 1, z)).is(Blocks.LILY_PAD)) level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
                        filled = true;
                        break;
                    }
                    if (filled) under++;
                    continue;
                }
                // (2)-(4) outside: the column's top (past lily pads) must be water
                int y = top;
                while (y > low && soft(level.getBlockState(m.set(x, y, z)))) y--;
                BlockState t = level.getBlockState(m.set(x, y, z));
                if (!lake(t)) continue;
                int waterY = y, bed = y;
                while (bed > low && (lake(level.getBlockState(m.set(x, bed, z))) || soft(level.getBlockState(m)))) bed--;
                boolean inStart = false;
                for (int[] st : starts) if (x >= st[0] - 4 && x <= st[2] + 4 && z >= st[1] - 4 && z <= st[3] + 4) { inStart = true; break; }
                boolean stream = streams != null && streams.waterWithin(x, z, x, z, 3, Integer.MIN_VALUE / 2);
                Fill f = decide(boxes, x, z, waterY, bed, !stream && inStart && noiseDry != null && (waterY - bed <= BASIN_DEPTH || nearHouse(boxes, x, z)) && noiseDry.test(x, z, waterY), stream);
                if (f == Fill.NONE || bed <= low && f == Fill.QUAY) continue;
                for (int yy = bed + 1; yy <= waterY; yy++) {
                    BlockState put = f == Fill.QUAY ? (yy == waterY ? Blocks.STONE_BRICKS : Blocks.STONE).defaultBlockState()
                            : (yy == waterY ? Blocks.GRASS_BLOCK : waterY - yy < 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState();
                    level.setBlock(m.set(x, yy, z), put, 2);
                }
                if (level.getBlockState(m.set(x, waterY + 1, z)).is(Blocks.LILY_PAD)) level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
                if (f == Fill.QUAY) quay++; else bank++;
            }
        }
        return new int[]{under, bank, quay};
    }
}
