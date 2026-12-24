package io.github.connerkward.tradewindlib;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Builds one strongpoint of a stone wall (MM-635), {@link CastlePlan}. Coordinates here: {@code a} along the village's wall, {@code b} out of the village, both from the
 * middle; heights are world heights. It walks the whole plan every time, {@link Out} keeps what lies in the chunk at hand.
 */
final class CastleBuild {
    interface Out {
        boolean in(int x, int z);
        /** Top block of the ground before anything was built here. */
        int ground(int x, int z);
        void put(int x, int y, int z, BlockState s);
        BlockState stone(Block b, int x, int y, int z);
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final int R = CastlePlan.WARD, K = 5, KB = 4;       // the keep: half its width, and how far out from the middle it stands

    private final CastlePlan.Node n;
    private final Out o;
    private final Masonry mas;
    private final int F, T, line;
    private final BlockState planks, slab, fence, tile;
    private final Block roofStairs;
    private final boolean pointed;
    private final BlockState dirt, turf;

    private CastleBuild(CastlePlan.Node n, int top, int line, Masonry mas, FortBuild.Wood w, boolean sand, Out o) {
        this.n = n; this.o = o; this.mas = mas; F = n.floor(); T = top; this.line = line;
        planks = w.planks().defaultBlockState(); slab = w.slab().defaultBlockState(); fence = w.fence().defaultBlockState(); roofStairs = w.roof();
        tile = (w.roof() == Blocks.DARK_OAK_STAIRS ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS).defaultBlockState();
        pointed = !sand;                                              // flat roofs where nobody has timber to spare
        dirt = (sand ? Blocks.SANDSTONE : Blocks.DIRT).defaultBlockState(); turf = (sand ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
    }

    /** {@code top} = height of its walls' walk, {@code line} = where the village wall's own line runs, out from the middle. */
    static void build(CastlePlan.Node n, int top, int line, Masonry mas, FortBuild.Wood w, boolean sand, Out o) {
        CastleBuild c = new CastleBuild(n, top, line, mas, w, sand, o);
        if (n.kind() == CastlePlan.CASTLE) c.castle(); else c.great();
        c.way();
    }

    // ---- who lives there (MM-645) ----
    /** Where the guards of a castle start, {x, y of the feet, z}, the ones that matter most first. */
    static int[][] guards(CastlePlan.Node n, int top) {
        int f = n.floor();
        int[][] at = {{-2, f + 1, -8}, {8, top + 1, -R + 1}, {-8, top + 1, -R + 1}, {2, f + 1, -8}, {2, f + FLOORS[2] + 1, KB - 2}, {-8, top + 1, R - 1}};
        for (int[] g : at) { int a = g[0], b = g[2]; g[0] = n.px(a, b); g[2] = n.pz(a, b); }
        return at;
    }

    /** The chest in the lord's room, {x, y, z}; it looks into the room. */
    static int[] chest(CastlePlan.Node n) { return new int[]{n.px(2, KB + 3), n.floor() + FLOORS[3] + 1, n.pz(2, KB + 3)}; }
    static Direction chestFacing(CastlePlan.Node n) {
        int dx = n.px(0, -1) - n.x(), dz = n.pz(0, -1) - n.z();
        return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    // ---- one block ----
    private boolean in(int a, int b) { return o.in(n.px(a, b), n.pz(a, b)); }
    private void put(int a, int y, int b, BlockState s) { int x = n.px(a, b), z = n.pz(a, b); if (o.in(x, z)) o.put(x, y, z, s); }
    private void stone(int a, int y, int b) { stone(a, y, b, mas.full); }
    private void stone(int a, int y, int b, Block k) { int x = n.px(a, b), z = n.pz(a, b); if (o.in(x, z)) o.put(x, y, z, o.stone(k, x, y, z)); }
    /** Masonry from {@code top} down into the ground. */
    private void solid(int a, int b, int top) {
        if (!in(a, b)) return;
        for (int y = top, g = Math.min(F, o.ground(n.px(a, b), n.pz(a, b)) - 1); y >= Math.max(g, F - 24); y--) stone(a, y, b);
    }
    private void air(int a, int b, int y0, int y1) { for (int y = y0; y <= y1; y++) put(a, y, b, AIR); }
    /** Nothing of the hill stays above {@code y}. */
    private void open(int a, int b, int y) { if (in(a, b)) air(a, b, y + 1, Math.max(y + 1, o.ground(n.px(a, b), n.pz(a, b)) + 1)); }

    /** The compass direction of a step (a, b). */
    private Direction dir(int a, int b) {
        int dx = n.px(a, b) - n.x(), dz = n.pz(a, b) - n.z();
        return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }
    private BlockState ladder(int a, int b) { return Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, dir(a, b)); }
    private static BlockState lamp(boolean hanging) { return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, hanging); }

    // ---- castle ----
    private void castle() {
        for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
            int d = R - Math.max(Math.abs(a), Math.abs(b));
            if (d <= 2) {
                solid(a, b, T);
                open(a, b, T);
                if (d == 0 && !lane(a, b)) { stone(a, T + 1, b); if (Math.floorMod(a + b, 2) == 0) stone(a, T + 2, b); }
            } else court(a, b);
        }
        bank();
        gate();
        for (int s : new int[]{-1, 1}) {
            stairs(s);
            for (int t : new int[]{-1, 1}) tower(s * (R - 1), t * (R - 1));
        }
        keep();
        yard();
    }

    /** Where the village wall's walk comes in: no parapet there. Its line lies {@code line} from the middle. */
    private boolean lane(int a, int b) { return Math.abs(a) == R && (b == line || b == line + 1); }

    private void court(int a, int b) {
        if (!in(a, b)) return;
        int g = o.ground(n.px(a, b), n.pz(a, b));
        for (int y = g; y < F; y++) put(a, y, b, dirt);
        open(a, b, F);
        double h = Masonry.h32(n.px(a, b), 0, n.pz(a, b), 635);
        put(a, F, b, (Math.abs(a) <= 1 && b < 0 ? Blocks.DIRT_PATH : h < 0.18 ? Blocks.GRAVEL : h < 0.28 ? Blocks.COBBLESTONE : Blocks.DIRT_PATH).defaultBlockState());     // nothing trees take root in
    }

    /** Earth against the foot of the walls where the ground falls away, so they never stand on stilts. */
    private void bank() {
        for (int a = -R - 8; a <= R + 8; a++) for (int b = -R - 8; b <= R + 8; b++) {
            int s = Math.max(Math.abs(a), Math.abs(b)) - R;
            if (s < 1 || !in(a, b) || b < -R && Math.abs(a) <= 3) continue;
            if (Math.abs(a) > R && b >= line && b <= line + 2) continue;                     // the village wall stands there
            int g = o.ground(n.px(a, b), n.pz(a, b)), to = F - (s + 1) / 2 - 1;
            if (g >= to || g < F - 14) continue;
            for (int y = g; y <= to; y++) put(a, y, b, y == to ? turf : dirt);
        }
    }

    private void gate() {
        int h = WagonGate.MAIN_H;
        for (int a = -2; a <= 2; a++) {
            for (int b = -R; b <= -R + 2; b++) { put(a, F, b, Blocks.DIRT_PATH.defaultBlockState()); air(a, b, F + 1, F + h); }
            for (int k = 1; k <= 8; k++) step(a, -R - k, k);
        }
        for (int s : new int[]{-1, 1}) {                                                      // the arch and its lamps
            for (int b : new int[]{-R, -R + 2}) stair(2 * s, F + h, b, s, 0, true);
            put(s, F + h, -R + 1, lamp(true));
            for (int a = 3; a <= 6; a++) for (int b = -R - 2; b <= -R; b++) {                 // two turrets in front of it
                solid(s * a, b, T + 1); open(s * a, b, T + 1);
                if (b == -R - 2 || (a == 3 || a == 6) && b < -R + 1) { stone(s * a, T + 2, b); if (Math.floorMod(a + b, 2) == 0) stone(s * a, T + 3, b); }
                else if (b == -R) stone(s * a, T + 1, b, mas.slab);
            }
        }
    }

    /** Outside the gate the way goes up or down to the ground, one block at a time. */
    private void step(int a, int b, int k) {
        if (!in(a, b)) return;
        int g = o.ground(n.px(a, b), n.pz(a, b)), y = Math.max(F - k, Math.min(F + k, g));
        for (int q = g; q < y; q++) put(a, q, b, dirt);
        air(a, b, y + 1, Math.max(y + 4, g + 1));
        put(a, y, b, Blocks.DIRT_PATH.defaultBlockState());
    }

    /** A stone stair going up towards (a, b). */
    private void stair(int a, int y, int b, int da, int db, boolean upside) {
        int x = n.px(a, b), z = n.pz(a, b);
        if (!o.in(x, z)) return;
        BlockState s = o.stone(mas.stairs, x, y, z);
        o.put(x, y, z, s.hasProperty(StairBlock.FACING) ? s.setValue(StairBlock.FACING, dir(da, db)).setValue(StairBlock.HALF, upside ? Half.TOP : Half.BOTTOM) : s);
    }

    /** Up to the walk inside each side wall, two wide. */
    private void stairs(int s) {
        for (int w = 3; w <= 4; w++) for (int k = 1; k <= T - F; k++) {
            int a = s * (R - w), b = -9 + k;
            for (int y = F + 1; y < F + k; y++) stone(a, y, b);
            stair(a, F + k, b, 0, 1, false);
        }
    }

    /** A round tower on a corner: a room on the walk with a way through, and a platform under a pointed roof. */
    private void tower(int ca, int cb) {
        int top = T + 5;
        for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) {
            double r = Math.hypot(a, b);
            if (r > 3.8) continue;
            int x = ca + a, y = cb + b;
            solid(x, y, T);
            boolean rim = r > 2.6;
            for (int h = T + 1; h < top; h++) if (rim) stone(x, h, y); else put(x, h, y, AIR);
            stone(x, top, y);
            air(x, y, top + 1, top + 4);
            if (rim) { stone(x, top + 1, y); if (Math.floorMod(a + b, 2) == 0) stone(x, top + 2, y); }
        }
        int sa = -Integer.signum(ca), sb = -Integer.signum(cb);
        for (int q = 0; q <= 1; q++) for (int h = T + 1; h <= T + 2; h++) for (int k = 2; k <= 4; k++) {     // through to the walk on both sides
            put(ca + sa * k, h, cb + sb * q, AIR);
            put(ca + sa * q, h, cb + sb * k, AIR);
        }
        for (int h = T + 1; h <= top; h++) put(ca - 2 * sa, h, cb, ladder(sa, 0));
        put(ca, top - 1, cb, lamp(true));
        roof(ca, cb, top, 4.4);
    }

    /** A pointed roof on posts over a round platform. */
    private void roof(int ca, int cb, int top, double r) {
        if (!pointed) return;
        int d = (int) Math.floor(r - 1.6);
        for (int[] c : new int[][]{{d, d}, {-d, d}, {d, -d}, {-d, -d}}) for (int y = top + 1; y <= top + 4; y++) put(ca + c[0], y, cb + c[1], fence);
        int y = top + 4;
        for (double q = r; q > 0; y += q > 2.5 ? 1 : 2, q -= 1) for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
            double e = Math.hypot(a, b);
            if (e > q || e < q - 1.9) continue;
            put(ca + a, y, cb + b, tile);
            if (q <= 2.5) put(ca + a, y + 1, cb + b, tile);
        }
        put(ca, y, cb, tile); put(ca, y + 1, cb, fence);
    }

    // ---- keep ----
    private static final int[] FLOORS = {0, 6, 11, 16};
    private static final int ROOF = 21;

    private void keep() {
        int top = Math.max(F + ROOF, T + 10);                                                // always looks over the walls
        for (int a = -K; a <= K; a++) for (int b = -K; b <= K; b++) {
            int m = Math.max(Math.abs(a), Math.abs(b)), y = KB + b;
            if (m >= K - 1) solid(a, y, top);
            else for (int h = F; h <= top; h++) {
                int f = h - F;
                if (f == 0 || f == FLOORS[1] || f == FLOORS[2] || f == FLOORS[3] || h == top) put(a, h, y, h == top ? tile : planks); else put(a, h, y, AIR);
            }
            if (m == K) { stone(a, top + 1, y); if (Math.floorMod(a + b, 2) == 0) stone(a, top + 2, y); }
            else air(a, y, top + 1, top + 2);
        }
        // buttresses at the corners go on up as turrets
        for (int s : new int[]{-1, 1}) for (int t : new int[]{-1, 1}) {
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                int x = s * K + a, y = KB + t * K + b;
                solid(x, y, top + 4);
                if (!pointed && (a != 0 || b != 0) && Math.floorMod(a + b, 2) == 0) stone(x, top + 5, y);
                if (pointed) put(x, top + 5, y, tile);
            }
            if (pointed) { for (int[] c : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) put(s * K + c[0], top + 6, KB + t * K + c[1], tile); put(s * K, top + 7, KB + t * K, tile); put(s * K, top + 8, KB + t * K, fence); }
        }
        // slits: light for the rooms, arrows for the yard
        for (int f : new int[]{3, FLOORS[1] + 2, FLOORS[2] + 2, FLOORS[3] + 2}) for (int s : new int[]{-1, 1}) for (int e : new int[]{-2, 2}) for (int d = K - 1; d <= K; d++) for (int h = 0; h <= 1; h++) {
            put(s * d, F + f + h, KB + e, AIR);
            put(e, F + f + h, KB + s * d, AIR);
        }
        // door
        for (int d = K - 1; d <= K; d++) air(0, KB - d, F + 1, F + 2);
        for (int h = 0; h <= 1; h++) put(0, F + 1 + h, KB - K + 1, Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, dir(0, 1)).setValue(DoorBlock.HALF, h == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER));
        for (int s : new int[]{-1, 1}) { stair(s, F + 3, KB - K - 1, -s, 0, true); put(s, F + 4, KB - K - 1, lamp(false)); }
        stone(0, F + 3, KB - K - 1, mas.slab);
        // one ladder all the way up at the back
        for (int h = F + 1; h <= top; h++) put(0, h, KB + K - 2, ladder(0, -1));
        // hall: table and benches; above it a store, a guard room left empty, then the lord's room
        for (int f : new int[]{FLOORS[1] - 1, FLOORS[2] - 1, FLOORS[3] - 1, top - F - 1}) for (int s : new int[]{-1, 1}) put(2 * s, F + f, KB, lamp(true));
        for (int a = -2; a <= 2; a++) if (a != 0) {
            put(a, F + 1, KB, slab.setValue(SlabBlock.TYPE, SlabType.TOP));
            seat(a, KB - 1, 0, -1); seat(a, KB + 1, 0, 1);
        }
        for (int[] c : new int[][]{{-3, -3}, {-3, -2}, {3, -3}, {-3, 2}}) put(c[0], F + FLOORS[1] + 1, KB + c[1], Blocks.HAY_BLOCK.defaultBlockState());
        put(3, F + FLOORS[1] + 1, KB + 2, Blocks.CRAFTING_TABLE.defaultBlockState()); put(-3, F + FLOORS[1] + 2, KB - 3, Blocks.HAY_BLOCK.defaultBlockState());
        for (int b = -1; b <= 1; b++) { put(-3, F + FLOORS[3] + 1, KB + b, Blocks.BOOKSHELF.defaultBlockState()); put(-3, F + FLOORS[3] + 2, KB + b, Blocks.BOOKSHELF.defaultBlockState()); }
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) put(a, F + FLOORS[3] + 1, KB + b, Blocks.RED_CARPET.defaultBlockState());
        seat(3, KB, 1, 0);
    }

    private void seat(int a, int b, int da, int db) { put(a, F + 1 + (da != 0 ? FLOORS[3] : 0), b, roofStairs.defaultBlockState().setValue(StairBlock.FACING, dir(da, db))); }

    /** A well and two lean-tos in front of the keep. */
    private void yard() {
        for (int s : new int[]{-1, 1}) for (int a = 5; a <= 8; a++) for (int b = -11; b <= -10; b++) {
            put(s * a, F + 4 - (b + 11), b, b == -11 ? tile : slab.setValue(SlabBlock.TYPE, SlabType.TOP));
            if (b == -10 && (a == 5 || a == 8)) for (int h = 1; h <= 2; h++) put(s * a, F + h, b, fence);
            else if (b == -11 && a <= 7) put(s * a, F + 1, b, (s > 0 ? Blocks.HAY_BLOCK : a == 6 ? Blocks.CRAFTING_TABLE : Blocks.STRIPPED_OAK_LOG).defaultBlockState());
        }
        int w = -4;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            boolean mid = a == 0 && b == 0;
            for (int y = F - 2; y <= F + 1; y++) if (mid) put(5 + a, y, w + b, y > F ? AIR : y == F - 2 ? mas.full.defaultBlockState() : Blocks.WATER.defaultBlockState()); else stone(5 + a, y, w + b);
            if (a != 0 && b != 0) for (int y = F + 2; y <= F + 3; y++) put(5 + a, y, w + b, fence);
            put(5 + a, F + 4, w + b, mid ? tile : slab);
        }
    }

    // ---- great tower ----
    private void great() {
        int top = T + 6, r = CastlePlan.DRUM;
        for (int a = -r - 1; a <= r + 1; a++) for (int b = -r - 1; b <= r + 1; b++) {
            double e = Math.hypot(a, b);
            if (e > 6.3) continue;
            if (e > 5.4) { solid(a, b, F + 1); stone(a, F + 2, b, mas.slab); continue; }      // a spreading foot
            boolean rim = e > 3.7;
            if (rim) solid(a, b, top); else {
                solid(a, b, F);
                for (int y = F + 1; y <= top; y++) if (y == T) put(a, y, b, planks); else if (y == top) stone(a, y, b); else put(a, y, b, AIR);
            }
            if (e > 4.4) { stone(a, top + 1, b); if (Math.floorMod(a + b, 2) == 0) stone(a, top + 2, b); } else air(a, b, top + 1, top + 4);
        }
        for (int b = -1; b <= 0; b++) for (int s : new int[]{-1, 1}) for (int d = 4; d <= 6; d++) for (int y = T + 1; y <= T + 2; y++) put(s * d, y, b, AIR);      // the wall's walk goes through
        for (int d = 4; d <= 6; d++) { put(0, F, -d, Blocks.DIRT_PATH.defaultBlockState()); air(0, -d, F + 1, F + 2); }
        for (int a = -1; a <= 1; a++) open(a, -6, a == 0 ? F : F + 2);
        for (int k = 1; k <= 6; k++) step(0, -6 - k, k);
        for (int y = F + 1; y <= top; y++) put(0, y, 3, ladder(0, -1));
        for (int y : new int[]{T - 1, top - 1}) put(0, y, 0, lamp(true));
        for (int y : new int[]{F + 4, T + 2}) for (int d = 4; d <= 5; d++) for (int s : new int[]{-2, 2}) { put(s, y, d, AIR); if (y > F + 4) put(s, y, -d, AIR); }
        roof(0, 0, top, 6.2);
    }

    /** The path from the gate to the street, on the ground as it lies. */
    private void way() {
        int[] w = n.way();
        int wide = n.kind() == CastlePlan.CASTLE ? 1 : 0, h = n.half() + (wide == 1 ? 0 : 1);
        for (int i = 0; i + 1 < w.length; i += 2) for (int a = -wide; a <= wide; a++) for (int b = -wide; b <= wide; b++) {
            int x = w[i] + a, z = w[i + 1] + b;
            if (!o.in(x, z) || n.out(x, z) >= -h - 8 && Math.abs(n.along(x, z)) <= 2) continue;
            int g = o.ground(x, z);
            o.put(x, g, z, Blocks.DIRT_PATH.defaultBlockState());
            for (int y = g + 1; y <= g + 2; y++) o.put(x, y, z, AIR);
        }
    }
}
