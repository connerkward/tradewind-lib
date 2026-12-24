// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.Curtain.Mat;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import static io.github.connerkward.tradewindlib.Curtain.LADDER_FROM;
import static io.github.connerkward.tradewindlib.Curtain.axis;
import static io.github.connerkward.tradewindlib.Curtain.dir;
import static io.github.connerkward.tradewindlib.Curtain.soft;

/**
 * The gatehouse of a town's stone wall, one builder for both kinds of town (MM-522): {@link Curtain} puts it into the wall of a town that grew, {@link TownWallPiece} into the
 * wall a village is generated with. It only sees a {@link Land}, so it does not matter whether the world is finished or made chunk by chunk.
 */
final class TownGate {
    private TownGate() {}

    /** Where a gate is built. */
    interface Land {
        BlockState get(int x, int y, int z);
        void set(int x, int y, int z, BlockState s);
        /** The ground block of a column from {@code top} down, trees and plants looked through; MIN_VALUE under water or where nothing is known. */
        int surface(int x, int z, int top);
        /** Joins a fence or bars to what stands beside them. */
        void join(int x, int y, int z);
        default boolean road(BlockState s) { return Curtain.road(s); }
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Stone from y down to firm ground. */
    static void footing(Land l, int x, int y, int z, Block stone) {
        for (int n = 0; n < 24; n++, y--) { if (!soft(l.get(x, y, z))) return; l.set(x, y, z, stone.defaultBlockState()); }
    }

    /** Lays the road through a gate: the blocks of the street where it has them, else a path. */
    private static void floor(Land l, int x, int F, int z) {
        if (!WallRoads.road(l.get(x, F, z))) l.set(x, F, z, Blocks.DIRT_PATH.defaultBlockState());
        for (int y = F - 1, n = 0; n < 6 && soft(l.get(x, y, z)); n++, y--) l.set(x, y, z, Blocks.DIRT.defaultBlockState());
    }

    /** Looks of a town gate: two round-fronted towers with battlements, the same under peaked roofs, or one tall tower with a timber top storey. */
    static final int TWIN = 0, TWIN_ROOFED = 1, TALL = 2;

    /** A town's own gates (Conner, 2026-12-24): roofed twin towers; in the desert, which builds without timber, one tall tower. */
    static int look(Mat m) { return m.timber() ? TWIN_ROOFED : TALL; }

    /** A gate's own axes: {@code k} along the wall, {@code d} outward from the wall's middle. */
    record Frame(Land level, int cx, int cz, int nx, int nz) {
        int x(int k, int d) { return cx - nz * k + nx * d; }
        int z(int k, int d) { return cz + nx * k + nz * d; }
        void put(int k, int d, int y, BlockState s) { level.set(x(k, d), y, z(k, d), s); }
        BlockState at(int k, int d, int y) { return level.get(x(k, d), y, z(k, d)); }
        /** The direction of a step of (dk, dd) in these axes. */
        Direction to(int dk, int dd) { return dir(-nz * dk + nx * dd, nx * dk + nz * dd); }
        BlockState stair(Block b, int dk, int dd, boolean top) { return b.defaultBlockState().setValue(StairBlock.FACING, to(dk, dd)).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM); }
    }

    /**
     * A gate of a stone wall, its middle at (cx, cz) in the middle of the wall, floor at F, looking out along (nx, nz). A building, as real town gates are: the road goes
     * through a deep arch five wide between projecting masses, under a drawn-up portcullis, past two open gate leaves; a chamber over it carries the wall walk. Every
     * part stands on its own footing, so it fits a slope. {@code e}: a wagon gate is 2 e wider. {@code W}: the wall walk's height, {@link CurtainPlan#GATE_WALK} over the floor or, where the wall beside it stands higher, more.
     */
    static void gatehouse(Land level, int cx, int F, int cz, int nx, int nz, Mat m, int style, int e, int W) {
        Frame f = new Frame(level, cx, cz, nx, nz);
        int half = 2 + e, side = side(style, e), back = style == TALL ? -3 : -2, front = style == TALL ? 3 : 4;
        BlockState stone = m.stone().defaultBlockState();
        for (int k = -side - 1; k <= side + 1; k++) for (int d = back - 1; d <= front + 1; d++) for (int y = W + 1; y <= W + 18; y++) if (!f.at(k, d, y).isAir()) f.put(k, d, y, AIR);
        // the body: solid up to the wall walk, the way through it left open
        for (int k = -side; k <= side; k++) for (int d = back; d <= front; d++) {
            if (!mass(style, k, d, e)) continue;
            boolean way = Math.abs(k) <= half;
            for (int y = F + 1; y <= W; y++) f.put(k, d, y, way && y < F + CurtainPlan.GATE_WALK ? AIR : stone);
            if (way) floor(level, f.x(k, d), F, f.z(k, d)); else footing(level, f.x(k, d), F, f.z(k, d), m.stone());
        }
        int in = back, out = style == TALL ? 3 : 2;
        for (int d : new int[] {in, out}) {                       // the arch, stepped to a point, on both faces
            for (int s = -1; s <= 1; s += 2) { f.put(half * s, d, F + 5, f.stair(m.dressedStairs(), s, 0, true)); f.put(half * s, d, F + 6, m.dressed().defaultBlockState()); f.put((half - 1) * s, d, F + 6, f.stair(m.dressedStairs(), s, 0, true)); }
        }
        int bars = e > 0 ? F + 6 : F + 5;                         // the portcullis, drawn up behind the arch; under a wagon gate it hangs clear of the driver's head
        for (int k = -half; k <= half; k++) for (int y = bars; y <= F + 6; y++) if (y == F + 6 || Math.abs(k) < half) f.put(k, out - 1, y, Blocks.IRON_BARS.defaultBlockState());
        for (int k = -half; k <= half; k++) for (int y = bars; y <= F + 6; y++) level.join(f.x(k, out - 1), y, f.z(k, out - 1));
        if (style == TALL) tall(f, W, m, e); else for (int s = -1; s <= 1; s += 2) flank(f, s, F, W, m, style == TWIN_ROOFED, e);
        if (style != TALL) chamber(f, W, m, e);
        for (int k = -side; k <= side; k++) for (int d = -1; d <= 0; d++) for (int y = W + 1; y <= W + 2; y++) f.put(k, d, y, AIR); // the wall walk goes through
        if (m.timber()) {                                         // the gate leaves, folded back against the walls on the town side
            Block leaf = Mat.kin(m.planks(), "_planks", "_trapdoor", Blocks.OAK_TRAPDOOR);
            for (int s = -1; s <= 1; s += 2) for (int d = in - 2; d < in; d++) for (int y = F + 1; y <= F + 4; y++)
                if (soft(f.at(half * s, d, y))) f.put(half * s, d, y, leaf.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, f.to(-s, 0)).setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true));
        }
        for (int s = -1; s <= 1; s += 2) for (int d : new int[] {in - 1, out + 1}) { // a lantern on a bracket either side, both faces
            if (!soft(f.at((half + 1) * s, d, F + 5))) continue;
            f.put((half + 1) * s, d, F + 5, m.timber() ? m.fence().defaultBlockState() : m.stoneSlab().defaultBlockState());
            level.join(f.x((half + 1) * s, d), F + 5, f.z((half + 1) * s, d));
            f.put((half + 1) * s, d, F + 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
        // up to the walk: a ladder in a shaft, from a doorway on the town side, at the height of the ground there
        int shaft = shaft(style, e);
        int B = level.surface(f.x(shaft, back - 1), f.z(shaft, back - 1), F + 8);
        B = B == Integer.MIN_VALUE || B < F - CurtainPlan.GATE_DOWN || B > W - 3 ? F : B;
        for (int y = B + 1; y <= W; y++) f.put(shaft, back + 1, y, y < B + LADDER_FROM ? AIR : Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, f.to(0, -1)));
        for (int y = B + 1; y <= B + 2; y++) f.put(shaft, back, y, AIR);
        ramp(f, F, out + 1, 1, half); ramp(f, F, in - 1, -1, half);
        approach(level, cx, F, cz, nx, nz, out + 1, half);
    }

    /** Is (k, d) part of the gate's ground plan? The twin towers are round, seven across, and stand out from the wall. */
    private static boolean mass(int style, int k, int d, int e) { return style == TALL || Math.abs(k) <= 3 + e && d <= 2 || part(Math.abs(k) - e, d); }

    /** How far the gate's masonry reaches along the wall from its middle. */
    static int side(int style, int e) { return (style == TALL ? 5 : 9) + e; }

    /** The longest slope a gate's road is graded over. */
    private static final int RAMP = 32;

    /** Where along the wall the ladder's shaft is. */
    static int shaft(int style, int e) { return (style == TALL ? 4 : 5) + e; }

    /** The ground a gate may touch, roads up to it and all: {minX, minZ, maxX, maxZ}. */
    static int[] reach(int cx, int cz, int nx, int nz, int style, int e) { return box(cx, cz, nx, nz, side(style, e) + 2, 4 + RAMP, 4 + RAMP); }

    /** The ground its masonry stands on, as {@link #reach}. */
    static int[] footprint(int cx, int cz, int nx, int nz, int style, int e) { return box(cx, cz, nx, nz, side(style, e) + 2, 5, 5); }

    /** The two masses beside its way through, eaves and all, as {@link #reach} each: no road goes there (MM-666). */
    static int[][] flanks(int cx, int cz, int nx, int nz, int style, int e) {
        int[][] out = new int[2][];
        for (int i = 0; i < 2; i++) {
            int from = 3 + e, to = side(style, e) + 2, s = i == 0 ? -1 : 1, a = Math.min(from * s, to * s), b = Math.max(from * s, to * s);
            int[] x = {cx - nz * a - nx * 5, cx - nz * b + nx * 5}, z = {cz + nx * a - nz * 5, cz + nx * b + nz * 5};
            out[i] = new int[]{Math.min(x[0], x[1]), Math.min(z[0], z[1]), Math.max(x[0], x[1]), Math.max(z[0], z[1])};
        }
        return out;
    }

    private static int[] box(int cx, int cz, int nx, int nz, int k, int in, int out) {
        int ax = cx - nx * in, az = cz - nz * in, bx = cx + nx * out, bz = cz + nz * out, wx = Math.abs(nz) * k, wz = Math.abs(nx) * k;
        return new int[]{Math.min(ax, bx) - wx, Math.min(az, bz) - wz, Math.max(ax, bx) + wx, Math.max(az, bz) + wz};
    }

    /** The round of a twin tower, its middle at k 6, d 1. */
    private static boolean part(int k, int d) { return (k - 6) * (k - 6) + (d - 1) * (d - 1) <= 10; }

    /** One of the twin towers from the wall walk up: a room with arrow slits, a corbelled top, and battlements or a peaked roof; a battered foot below. */
    private static void flank(Frame f, int s, int F, int W, Mat m, boolean roofed, int e) {
        BlockState stone = m.stone().defaultBlockState();
        int top = W + 5;
        for (int k = 3; k <= 9; k++) for (int d = -2; d <= 4; d++) {
            if (!part(k, d)) continue;
            boolean rim = !(part(k + 1, d) && part(k - 1, d) && part(k, d + 1) && part(k, d - 1));
            for (int y = W + 1; y <= top; y++) f.put((k + e) * s, d, y, y == top ? m.dressed().defaultBlockState() : rim ? stone : AIR);
        }
        for (int y : new int[] {F + 4, W + 2}) for (int h = 0; h < 2; h++) for (int d = 3; d <= 4; d++) f.put((6 + e) * s, d, y + h, AIR);   // arrow slits
        for (int k = 2; k <= 10; k++) for (int d = -3; d <= 5; d++) {   // everything one block out: the corbels, the parapet on them, the foot
            if (part(k, d)) continue;
            int dk = 0, dd = 0;
            if (part(k + 1, d)) dk = 1; else if (part(k - 1, d)) dk = -1; else if (part(k, d + 1)) dd = 1; else if (part(k, d - 1)) dd = -1; else continue;
            f.put((k + e) * s, d, top, f.stair(m.dressedStairs(), dk * s, dd, true));
            if (!roofed) { f.put((k + e) * s, d, top + 1, stone); if (((k + d) & 1) == 0) f.put((k + e) * s, d, top + 2, stone); }
            if (k > 3 && d > 1 && soft(f.at((k + e) * s, d, F + 1)) && !soft(f.at((k + e) * s, d, F))) f.put((k + e) * s, d, F + 1, f.stair(m.stoneStairs(), dk * s, dd, false));
        }
        if (roofed) peak(f, (6 + e) * s, 1, top + 1, 4, 4, m);
        else f.put((6 + e) * s, 1, top + 1, Blocks.LANTERN.defaultBlockState());
    }

    /** The room over the way between the twin towers: slits outward, a corbelled gallery with battlements over the arch. */
    private static void chamber(Frame f, int W, Mat m, int e) {
        BlockState stone = m.stone().defaultBlockState();
        for (int k = -2 - e; k <= 2 + e; k++) {
            for (int d = -2; d <= 2; d++) for (int y = W + 1; y <= W + 3; y++) f.put(k, d, y, y == W + 3 || Math.abs(d) == 2 ? stone : AIR);
            if (Math.abs(k) == 1) for (int d = -2; d <= 2; d += 4) f.put(k, d, W + 2, AIR);
            f.put(k, 3, W + 2, f.stair(m.dressedStairs(), 0, -1, true));
            f.put(k, 3, W + 3, stone);
            f.put(k, 3, W + 4, stone);
            if ((k & 1) == 0) f.put(k, 3, W + 5, stone);
            f.put(k, -2, W + 4, stone);
        }
    }

    /** The tall tower from the wall walk up: a stone storey, then a timber one a block wider all round, under a steep roof. */
    private static void tall(Frame f, int W, Mat m, int e) {
        BlockState stone = m.stone().defaultBlockState(), plank = m.planks().defaultBlockState(), log = m.log().defaultBlockState();
        for (int k = -5 - e; k <= 5 + e; k++) for (int d = -3; d <= 3; d++) {
            boolean rim = Math.abs(k) == 5 + e || Math.abs(d) == 3;
            for (int y = W + 1; y <= W + 5; y++) f.put(k, d, y, rim || y == W + 5 ? stone : AIR);
            if (Math.abs(d) == 3 && Math.abs(k) == 3) for (int y = W + 2; y <= W + 3; y++) f.put(k, d, y, AIR);
        }
        for (int k = -6 - e; k <= 6 + e; k++) for (int d = -4; d <= 4; d++) {
            boolean ek = Math.abs(k) == 6 + e, ed = Math.abs(d) == 4;
            if (!ek && !ed) { f.put(k, d, W + 6, plank); continue; }
            if (!(ek && ed)) f.put(k, d, W + 5, f.stair(m.stoneStairs(), ek ? -Integer.signum(k) : 0, ek ? 0 : -Integer.signum(d), true));
            f.put(k, d, W + 6, m.timber() ? axis(m.log(), f.to(ed ? 1 : 0, ed ? 0 : 1).getAxis()) : stone);
            boolean post = ek && ed || ed && Math.abs(k) == 2 || ek && d == 0;
            for (int y = W + 7; y <= W + 9; y++) f.put(k, d, y, post ? log : y == W + 8 && (ed ? Math.abs(k) == 4 + e || k == 0 : Math.abs(d) == 2) ? (m.timber() ? Blocks.GLASS_PANE.defaultBlockState() : AIR) : plank);
        }
        for (int k = -6 - e; k <= 6 + e; k++) for (int d = -4; d <= 4; d++) if (Math.abs(k) == 6 + e || Math.abs(d) == 4) f.level.join(f.x(k, d), W + 8, f.z(k, d));
        peak(f, 0, 0, W + 10, 7 + e, 5, m);
    }

    /** A steep hipped roof, eaves {@code rk}, {@code rd} from its middle: every other course is a full block, so it rises more than it runs. Flat behind a parapet where houses use no wood. */
    static void peak(Frame f, int k0, int d0, int y, int rk, int rd, Mat m) {
        if (!m.timber()) {
            for (int k = -rk; k <= rk; k++) for (int d = -rd; d <= rd; d++) { f.put(k0 + k, d0 + d, y, m.stone().defaultBlockState()); if ((Math.abs(k) == rk || Math.abs(d) == rd) && ((k + d) & 1) == 0) f.put(k0 + k, d0 + d, y + 1, m.stone().defaultBlockState()); }
            return;
        }
        for (int r = 0; r <= Math.min(rk, rd); r++) for (int k = -(rk - r); k <= rk - r; k++) for (int d = -(rd - r); d <= rd - r; d++) {
            boolean ek = Math.abs(k) == rk - r, ed = Math.abs(d) == rd - r, ridge = rk == r || rd == r;
            if (!ek && !ed) continue;
            int at = y + r + r / 2;
            if (ridge) { f.put(k0 + k, d0 + d, at, m.roofSlab().defaultBlockState()); continue; }
            BlockState st = f.stair(m.roofStairs(), ed ? 0 : -Integer.signum(k), ed ? -Integer.signum(d) : 0, false);
            if (r % 2 == 1) f.put(k0 + k, d0 + d, at, m.planks().defaultBlockState());
            f.put(k0 + k, d0 + d, r % 2 == 1 ? at + 1 : at, st);
        }
    }

    /** Blocks a gate's road takes to come level with the land, a step a block; 14 where it meets no land within {@link #RAMP} (a cliff, water, a house). */
    private static int rampEnd(Frame f, int F, int from, int way) {
        for (int n = 0, d = from, y = F; n < RAMP; n++, d += way) {
            int g = f.level.surface(f.x(0, d), f.z(0, d), n < 6 ? F + 5 : Integer.MAX_VALUE);
            if (g == y) return n + 1;
            if (g == Integer.MIN_VALUE || !f.level.road(f.at(0, d, g))) break;
            y = g < y ? y - 1 : y + 1;
        }
        return 14;
    }

    /** Grades the road from a gate's floor to the land, a step a block at most, five wide: earth under it where the land falls away, a cutting where it rises. Level land is not touched. */
    private static void ramp(Frame f, int F, int from, int way, int half) {
        int y = F;
        for (int n = 0, d = from, end = rampEnd(f, F, from, way); n < end; n++, d += way) {
            int top = n < 6 ? F + 5 : Integer.MAX_VALUE, g = f.level.surface(f.x(0, d), f.z(0, d), top);
            if (g == Integer.MIN_VALUE || !f.level.road(f.at(0, d, g)) || g == y) return;
            y = g < y ? y - 1 : y + 1;
            for (int k = -half; k <= half; k++) {
                int h = f.level.surface(f.x(k, d), f.z(k, d), top);
                if (h == Integer.MIN_VALUE || !f.level.road(f.at(k, d, h))) continue;
                for (int q = h; q > y; q--) f.put(k, d, q, AIR);
                for (int q = Math.min(h, y); q < y; q++) f.put(k, d, q, Blocks.DIRT.defaultBlockState());
                for (int q = y + 1; q <= y + 4; q++) if (soft(f.at(k, d, q)) && !f.at(k, d, q).isAir()) f.put(k, d, q, AIR);
                f.put(k, d, y, Blocks.DIRT_PATH.defaultBlockState());
            }
        }
    }

    /** The road up to a gate, {@code half} to each side, from {@code from} blocks out for five blocks, inside and outside, on natural ground only. */
    static void approach(Land level, int cx, int F, int cz, int nx, int nz, int from, int half) {
        for (int s = -1; s <= 1; s += 2) for (int k = -half; k <= half; k++) for (int d = from, last = F; d < from + (s < 0 ? CurtainPlan.REACH : 5); d++) { // on the town side as far as the street
            int x = cx - nz * k + nx * d * s, z = cz + nx * k + nz * d * s, g = level.surface(x, z, last + 4);
            if (g == Integer.MIN_VALUE || Math.abs(g - last) > 3) break;
            last = g;
            if (d >= from + 5 && (Math.abs(k) > 1 || WallRoads.road(level.get(x, g, z)))) break;
            BlockState at = level.get(x, g, z);
            if (!level.road(at)) break;
            if (!WallRoads.road(at)) level.set(x, g, z, Blocks.DIRT_PATH.defaultBlockState());
            if (!level.get(x, g + 1, z).isAir()) level.set(x, g + 1, z, AIR);
        }
    }
}
