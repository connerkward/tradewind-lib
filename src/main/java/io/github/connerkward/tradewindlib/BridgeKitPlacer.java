package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Optional;

/**
 * Puts a {@link BridgeKit.Result} into a level (the runtime half of the kit; the geometry is pure Java and tested without Minecraft).
 * What a caller needs: the measured rows (BridgeKit.Request.top: per row dy of the top solid block from the water block, bed under water negative),
 * the world position of grid (u 0, s 0, y 0) and the direction of growing s. Row s of the request is {@code origin + across * s}; u grows to the right of
 * {@code across} (clockwise). To put the walkway's centre on a line, use {@code origin = line - across.getClockWise() * result.anchorU()}.
 * Cells are written with flag 2 (no neighbour updates, no drops); fences and walls get their connections from {@link Block#updateFromNeighbourShapes}.
 */
public final class BridgeKitPlacer {
    private BridgeKitPlacer() {}

    public static BlockPos pos(BlockPos origin, Direction across, int u, int s, int y) {
        Direction right = across.getClockWise();
        return origin.relative(right, u).relative(across, s).above(y);
    }

    /** Places every cell; returns the number of blocks set. Air cells clear (that is the head room above the deck); null cells are left alone. */
    public static int place(LevelAccessor level, BridgeKit.Result r, BlockPos origin, Direction across) {
        if (!r.ok()) throw new IllegalArgumentException("refused: " + r.refusal());
        int[] n = {0};
        java.util.List<BlockPos> shaped = new java.util.ArrayList<>();
        r.grid().each((u, s, y, c) -> {
            BlockPos p = pos(origin, across, u, s, y);
            BlockState st = state(c, across);
            level.setBlock(p, st, 2);
            n[0]++;
            if (st.getBlock() instanceof net.minecraft.world.level.block.FenceBlock || st.getBlock() instanceof net.minecraft.world.level.block.WallBlock) shaped.add(p);
        });
        for (BlockPos p : shaped) {
            BlockState st = level.getBlockState(p), up = Block.updateFromNeighbourShapes(st, level, p);
            if (up != st) level.setBlock(p, up, 2);
        }
        return n[0];
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState state(BridgeGen.Cell c, Direction across) {
        Optional<Block> bl = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(c.id()));
        BlockState st = bl.isPresent() ? bl.get().defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
        if (c.props().isEmpty()) return st;
        for (String kv : c.props().split(";")) {
            int i = kv.indexOf('=');
            if (i < 0) continue;
            String k = kv.substring(0, i), v = kv.substring(i + 1);
            Property<?> p = st.getBlock().getStateDefinition().getProperty(k);
            if (p == null) continue;
            String val = v;
            if (k.equals("facing")) val = (switch (v) { case "s+" -> across; case "s-" -> across.getOpposite(); case "u+" -> across.getClockWise(); default -> across.getCounterClockWise(); }).getName();
            else if (k.equals("axis")) val = switch (v) { case "s" -> across.getAxis().getName(); case "u" -> across.getClockWise().getAxis().getName(); default -> v; };
            Optional o = p.getValue(val);
            if (o.isPresent()) st = st.setValue((Property) p, (Comparable) o.get());
        }
        return st;
    }
}
