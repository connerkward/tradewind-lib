package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

import java.util.Map;

/**
 * Wrecks of the machinery a mill is known by (MM-654, MM-D856): a ruined water mill keeps a broken wheel, a ruined windmill the bare arms of its sails.
 * Plain wood, no Create block that could turn. A wheel is an axle, spokes and a rim with a piece missing; of the sails the poles stay, two of them
 * snapped short, with a few rags of cloth.
 */
final class RuinMachines {
    private RuinMachines() {}

    /** Share of the sail cloth that still hangs on the poles. */
    static final double RAGS = 0.18;

    /** A windmill stands on the side of its sails; null when there are no sails. */
    static RuinRules.Outline outline(Map<BlockPos, StructureBlockInfo> machines, int x0, int z0, int x1, int z1, int height) {
        for (StructureBlockInfo i : machines.values()) {
            if (CreateRuin.machine(RuinBlocks.idOf(i.state())) != CreateRuin.Machine.SAIL_HUB) continue;
            Direction f = i.state().getValue(BlockStateProperties.FACING);
            if (f.getAxis().isVertical()) continue;
            boolean alongX = f.getAxis() == Direction.Axis.X, low = f.getAxisDirection() == Direction.AxisDirection.NEGATIVE;
            return new RuinRules.Outline(alongX, alongX ? (low ? x0 : x1) : (low ? z0 : z1), low ? 1 : -1, alongX ? x1 - x0 + 1 : z1 - z0 + 1, height);
        }
        return null;
    }

    /** Adds the wrecks; returns their cells, on which no rubble or growth goes. */
    static java.util.Set<Long> wrecks(Map<Long, StructureBlockInfo> map, Map<BlockPos, StructureBlockInfo> machines, long seed) {
        java.util.Set<Long> before = new java.util.HashSet<>(map.keySet());
        BlockPos hub = null;
        for (var e : machines.entrySet()) {
            BlockState s = e.getValue().state();
            switch (CreateRuin.machine(RuinBlocks.idOf(s))) {
                case WHEEL -> wheel(map, e.getKey(), s, 1, seed);
                case LARGE_WHEEL -> wheel(map, e.getKey(), s, 3, seed);
                case SAIL_HUB -> {
                    hub = e.getKey();
                    put(map, hub, log(s.getValue(BlockStateProperties.FACING).getAxis()));
                }
                default -> { }
            }
        }
        java.util.Set<Long> added = new java.util.HashSet<>(map.keySet());
        added.removeAll(before);
        if (hub == null) return added;
        int broken = (int) (RuinRules.unit(seed, hub.getX(), hub.getY(), hub.getZ(), 71) * 4);
        for (var e : machines.entrySet()) {
            CreateRuin.Machine m = CreateRuin.machine(RuinBlocks.idOf(e.getValue().state()));
            if (m != CreateRuin.Machine.SAIL && m != CreateRuin.Machine.SAIL_FRAME) continue;
            BlockPos p = e.getKey();
            int up = p.getY() - hub.getY(), side = (p.getX() - hub.getX()) + (p.getZ() - hub.getZ());   // the sails are flat: one of the two is constant
            int normal = e.getValue().state().getValue(BlockStateProperties.FACING).getAxis() == Direction.Axis.X ? p.getX() - hub.getX() : p.getZ() - hub.getZ();
            side -= normal;
            int arm = Math.abs(up) >= Math.abs(side) ? (up >= 0 ? 0 : 2) : (side >= 0 ? 1 : 3), reach = Math.max(Math.abs(up), Math.abs(side));
            if (arm == broken && reach > 3 || arm == (broken + 1) % 4 && reach > 6) continue;
            if (m == CreateRuin.Machine.SAIL_FRAME && Math.min(Math.abs(up), Math.abs(side)) == 0)
                put(map, p, fence());
            else if (m == CreateRuin.Machine.SAIL && Math.min(Math.abs(up), Math.abs(side)) == 1
                    && RuinRules.unit(seed, p.getX() >> 1, p.getY() >> 1, p.getZ() >> 1, 72) < RAGS) put(map, p, e.getValue().state());
        }
        return added;
    }

    /** A still wheel of {@code r} blocks radius around the axle at {@code c}, one shoulder of its rim gone (a large one is 7 across, a little more than Create's 5, to be known over the bank); its foot stands in the mill race. Only where the building leaves room. */
    private static void wheel(Map<Long, StructureBlockInfo> map, BlockPos c, BlockState s, int r, long seed) {
        Direction.Axis axis = s.hasProperty(BlockStateProperties.AXIS) ? s.getValue(BlockStateProperties.AXIS) : s.getValue(BlockStateProperties.FACING).getAxis();
        if (axis == Direction.Axis.Y) return;
        put(map, c, log(axis));
        boolean lostRight = RuinRules.unit(seed, c.getX(), c.getY(), c.getZ(), 73) < 0.5;
        for (int a = -r; a <= r; a++) for (int y = -r; y <= r; y++) {
            if (!stands(a, y, r, lostRight)) continue;
            BlockPos p = axis == Direction.Axis.Z ? c.offset(a, y, 0) : c.offset(0, y, a);
            put(map, p, round(a, y) < r ? fence() : rim());
        }
    }

    /** Is there wood at {@code a} blocks beside and {@code y} above the axle of a wrecked wheel? */
    static boolean stands(int a, int y, int r, boolean lostRight) {
        int d = round(a, y);
        if (d == 0 || d > r || d < r && a != 0 && y != 0) return false;                                    // the axle, past the round, open between the spokes
        return y <= 0 || r > 1 && y == r || Math.abs(a) < Math.max(1, r - 1) || (lostRight ? a < 0 : a > 0);         // the shoulder that broke out; the arch over the axle stays
    }

    /** Ring a cell lies on. In a wheel of one block the corners belong to it. */
    private static int round(int a, int y) { return (int) Math.round(Math.sqrt(a * a + y * y)); }

    private static void put(Map<Long, StructureBlockInfo> map, BlockPos p, BlockState s) {
        StructureBlockInfo was = map.get(p.asLong());
        if (was == null || was.state().getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) map.put(p.asLong(), new StructureBlockInfo(p, s, null));
    }

    private static BlockState log(Direction.Axis a) {
        BlockState s = RuinBlocks.first(RuinRules.burntCandidates(RuinRules.Family.LOG), null);
        return s.hasProperty(BlockStateProperties.AXIS) ? s.setValue(BlockStateProperties.AXIS, a) : s;
    }

    private static BlockState rim() { return RuinBlocks.first(java.util.List.of("minecraft:spruce_planks"), Blocks.OAK_PLANKS.defaultBlockState()); }

    private static BlockState fence() { return RuinBlocks.first(RuinRules.burntCandidates(RuinRules.Family.FENCE), Blocks.OAK_FENCE.defaultBlockState()); }
}
