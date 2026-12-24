package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;

/** Where a stream mill may stand, on a stream that runs east through flat land: plain flowing water, seven blocks from its source to its end. */
class StreamMillTest {
    private static final int TOP = 64;

    /** The stream lies on z 0 .. width - 1; its water at x is x + 1 steps from the source. */
    private static LevelReader land(int width) {
        InvocationHandler h = (self, m, a) -> switch (m.getName()) {
            case "hasChunk" -> true;
            case "getMinBuildHeight" -> 0;
            case "getHeight" -> a != null && a.length == 3 ? TOP + 1 : 384;
            case "getBlockState" -> at((BlockPos) a[0], width);
            case "getFluidState" -> at((BlockPos) a[0], width).getFluidState();
            default -> { if (m.isDefault()) yield InvocationHandler.invokeDefault(self, m, a); throw new UnsupportedOperationException(m.toString()); }
        };
        return (LevelReader) Proxy.newProxyInstance(LevelReader.class.getClassLoader(), new Class<?>[] {LevelReader.class}, h);
    }

    private static BlockState at(BlockPos p, int width) {
        if (p.getY() > TOP) return Blocks.AIR.defaultBlockState();
        boolean stream = p.getY() == TOP && p.getZ() >= 0 && p.getZ() < width && p.getX() >= -4 && p.getX() <= 3;
        return stream ? Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, p.getX() + 4) : Blocks.STONE.defaultBlockState();
    }

    private static StreamMill.Spot find(int width, StreamMill.Rules rules) { return StreamMill.find(land(width), new BlockPos(0, TOP, 0), 6, null, new int[8], rules); }

    /** MM-101 / MM-D466: two blocks of stream are enough for a mill, a rill of one is not, on either set of rules. */
    @Test void aMillNeedsAStreamTwoWide() {
        assertNull(find(1, StreamMill.Rules.STRICT), "strict, a rill");
        assertNull(find(1, StreamMill.Rules.RELAXED), "relaxed, a rill");
        assertNotNull(find(1, StreamMill.Rules.RELAXED.width(1)), "the rill has a current and a bank: only its width is wrong");
        StreamMill.Spot s = find(2, StreamMill.Rules.RELAXED);
        assertNotNull(s, "two wide");
        assertEquals(Direction.EAST, s.flow());
        assertEquals(TOP, s.waterY());
    }

    /** MM-328: the relaxed rules take a short reach that the strict ones refuse. */
    @Test void aShortReachIsForTheRelaxedRulesOnly() {
        assertNull(find(3, StreamMill.Rules.STRICT));
        assertNotNull(find(3, StreamMill.Rules.RELAXED));
    }

    @Test void theSmallWheelCanBeAskedFor() {
        StreamMill.Spot s = find(3, StreamMill.Rules.RELAXED.small());
        assertNotNull(s);
        assertEquals(false, s.large());
        assertEquals(TOP + 1, s.floorY());
    }
}
