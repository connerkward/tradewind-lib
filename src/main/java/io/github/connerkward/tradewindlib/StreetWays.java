package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Where the path in a village's street piece runs. The piece's box does not say: most are 16 x 16 with the path along one edge, or turning in them (vanilla plains
 * {@code straight_02} has it in the second column). Its jigsaw blocks do: one stands at every end of the path. A street box therefore carries the lines of its path after
 * its own four numbers, {x0, z0, x1, z1} each, three blocks wide; whoever only wants the box reads the first four as before.
 */
final class StreetWays {
    private StreetWays() {}

    /** The box of this street piece with the lines of its path; the bare box when they cannot be told. */
    static int[] of(int[] box, PoolElementStructurePiece piece) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return box;
        List<int[]> ends = new ArrayList<>();
        for (var j : piece.getElement().getShuffledJigsawBlocks(server.getStructureManager(), piece.getPosition(), piece.getRotation(), RandomSource.create(0))) {
            if (j.nbt() == null || !street(j.nbt().getString("name"), j.nbt().getString("target"), j.nbt().getString("pool"))) continue;
            Direction d = JigsawBlock.getFrontFacing(j.state());
            BlockPos p = j.pos();
            if (d.getAxis().isHorizontal()) ends.add(new int[] {p.getX(), p.getZ(), d.getStepX(), d.getStepZ()});
        }
        return with(box, ends);
    }

    /** Is this jigsaw block an end of the path, not the place for a house or a lamp beside it? */
    static boolean street(String name, String target, String pool) {
        return road(pool) || pool.contains("terminator") || (pool.isEmpty() || pool.endsWith(":empty")) && (road(name) || road(target));
    }

    private static boolean road(String s) { return s.contains("street") || s.contains("/road") || s.contains("/path"); }

    /** {@code ends}: {x, z, dx, dz}, looking out of the piece. A line reaches from its end to the one across, or half way in where the path turns. Pure. */
    static int[] with(int[] box, List<int[]> ends) {
        int[] out = Arrays.copyOf(box, 4 + 4 * ends.size());
        for (int i = 0; i < ends.size(); i++) {
            int[] e = ends.get(i);
            int size = e[2] != 0 ? box[2] - box[0] : box[3] - box[1], in = Math.max(4, size / 2);
            for (int[] o : ends) if (o[2] == -e[2] && o[3] == -e[3] && Math.abs(e[2] != 0 ? o[1] - e[1] : o[0] - e[0]) <= 1) in = Math.max(in, size);
            int x = e[0] - e[2] * in, z = e[1] - e[3] * in, wx = e[3] != 0 ? 1 : 0, wz = e[2] != 0 ? 1 : 0;
            out[4 + 4 * i] = Math.min(e[0], x) - wx;
            out[5 + 4 * i] = Math.min(e[1], z) - wz;
            out[6 + 4 * i] = Math.max(e[0], x) + wx;
            out[7 + 4 * i] = Math.max(e[1], z) + wz;
        }
        return out;
    }

    /** The lines of these streets' paths; for a street that has none, its box. */
    static List<int[]> lines(List<int[]> streets) {
        List<int[]> out = new ArrayList<>();
        for (int[] s : streets) {
            if (s.length <= 4) out.add(s);
            for (int k = 4; k + 3 < s.length; k += 4) out.add(Arrays.copyOfRange(s, k, k + 4));
        }
        return out;
    }

    /** Which way a line runs: 1 along x, -1 along z, 0 for a box that does not say. */
    static int runs(int[] s) {
        int w = s[2] - s[0] + 1, d = s[3] - s[1] + 1;
        return w <= 3 && d >= 5 ? -1 : d <= 3 && w >= 5 ? 1 : 0;
    }
}
