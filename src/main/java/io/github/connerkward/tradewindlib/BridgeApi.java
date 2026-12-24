package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * Plain village bridges for a town that is already standing (MM-D758, MM-550): the entry point for Growing Villages, called by reflection like {@link WallApi}, so only
 * simple types cross it. The bridge is always the kit's ordinary one for people on foot: small, two wide, in the village's own materials, never as grand as a landmark.
 * {@code top} is the measured crossing of {@link BridgeKit.Request}: per row the height of the ground counted from the water block, under water negative.
 */
public final class BridgeApi {
    private BridgeApi() {}

    private static BridgeKit.Result kit(int[] top, BridgeKit.Palette palette, int buildings, long seed, BlockPos origin) {
        return BridgeKit.build(new BridgeKit.Request(top, palette, BridgeKit.grandness(buildings), BridgeKit.Use.FOOT, BridgeKit.Role.ORDINARY, null, seed, origin.getX(), origin.getY(), origin.getZ()));
    }

    /** Rows of bank a bridge over this much water wants on each side when both banks are level with it; -1 = too wide for the kit. */
    public static int bankRows(int water, int buildings) {
        return BridgeKit.bankRowsNeeded(water, BridgeKit.Use.FOOT, BridgeKit.Role.ORDINARY, BridgeKit.grandness(buildings), null);
    }

    /** Why no bridge fits this crossing, or null when one does. */
    public static String refusal(int[] top, int buildings) { return kit(top, BridgeKit.Palette.of(Palettes.roles("plains")), buildings, 0, BlockPos.ZERO).refusal(); }

    /**
     * Builds it. {@code x, y, z} = the water-level block of row 0 on the street's middle line, {@code dx, dz} = the way the rows run. The walkway is that line and the one to
     * the right of it; rails, when it has them, stand one farther out on each side. Returns the number of blocks set, 0 when the kit refuses.
     */
    public static int build(ServerLevel level, int x, int y, int z, int dx, int dz, int[] top, int buildings, long seed) {
        Direction across = Direction.fromDelta(dx, 0, dz);
        if (across == null) return 0;
        BridgeKit.Palette palette = BridgeKit.Palette.of(Palettes.roles(Palettes.styleId(WallApi.villageId(level, x, z), "plains")));
        BlockPos line = new BlockPos(x, y, z);
        BridgeKit.Result r = kit(top, palette, buildings, seed, line);
        if (!r.ok()) return 0;
        BlockPos origin = line.relative(across.getClockWise(), -r.anchorU());
        return BridgeKitPlacer.place(level, kit(top, palette, buildings, seed, origin), origin, across);
    }
}
