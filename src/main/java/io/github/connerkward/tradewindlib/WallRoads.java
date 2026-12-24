package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Roads that reach a village wall (MM-407, Conner: a road that ends at a wall with no gate is wrong). Roads are painted after the structures, so the wall
 * stands before the road arrives. Every {@link #PERIOD} ticks, for the walls near a player, a road that comes up to the outside of the wall and finds it closed gets a
 * gate carved (palisade posts, or the 3-thick stone wall, which keeps its top), as wide as the road and stepping by single blocks between the two sides, and is
 * paved on to the nearest street inside (MM-615: streets often end a few blocks short of the wall). No street within {@link #LEAD} blocks: the gate opens on to the
 * grass, if one can walk {@link #ROOM} blocks in. Neither: no gate. A bridge deck that ends at the wall counts as road, and the water left between them is decked over (MM-618).
 * A road that runs alongside the wall gets none. Idempotent: an open crossing is left alone, so it also does nothing for a gate the wall was built with.
 */
public final class WallRoads {
    private WallRoads() {}

    static final int PERIOD = 600, MIN_RUN = 2, RANGE = 128;
    private static int ticks;

    public static void onTick(ServerTickEvent.Post e) {
        if (++ticks % PERIOD != 0 || !WallConfig.MASTER.get()) return;
        for (ServerLevel level : e.getServer().getAllLevels()) {
            java.util.Set<Long> done = new java.util.HashSet<>(), seen = new java.util.HashSet<>();
            for (ServerPlayer p : level.players()) {
                int pc = p.blockPosition().getX() >> 4, pz = p.blockPosition().getZ() >> 4, r = RANGE >> 4;
                for (int x = pc - r; x <= pc + r; x++) for (int z = pz - r; z <= pz + r; z++) seen.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
            }
            level.getForcedChunks().forEach(c -> seen.add(c));        // chunks a mod or an operator keeps loaded are tended too
            for (long cl : seen) {
                int x = net.minecraft.world.level.ChunkPos.getX(cl), z = net.minecraft.world.level.ChunkPos.getZ(cl);
                if (!(level.getChunkSource().getChunkNow(x, z) instanceof LevelChunk ch)) continue;
                for (StructureStart st : ch.getAllStarts().values()) {
                    if (!st.isValid() || st.getChunkPos().x != x || st.getChunkPos().z != z) continue;
                    for (StructurePiece sp : st.getPieces()) if (sp instanceof TownWallPiece w && done.add(st.getChunkPos().toLong())) {
                        try { int n = reconcile(level, w); if (n > 0) TradewindLib.LOGGER.info("village wall: {} gate(s) opened for roads at {}", n, st.getChunkPos()); }
                        catch (RuntimeException ex) { TradewindLib.LOGGER.warn("village wall road gates skipped at {}: {}", st.getChunkPos(), ex.toString()); }
                    }
                }
            }
        }
    }

    /** Runs of true of at least {@code min}: {@code {start, length}}. Pure. */
    static List<int[]> runs(boolean[] on, int min) {
        List<int[]> out = new ArrayList<>();
        int i = 0;
        while (i < on.length) {
            if (!on[i]) { i++; continue; }
            int j = i;
            while (j + 1 < on.length && on[j + 1]) j++;
            if (j - i + 1 >= min) out.add(new int[]{i, j - i + 1});
            i = j + 1;
        }
        return out;
    }

    static boolean road(BlockState s) {
        return s.is(Blocks.DIRT_PATH) || s.is(Blocks.GRAVEL) || s.is(Blocks.PACKED_MUD) || s.is(Blocks.MUD_BRICKS) || s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.SMOOTH_RED_SANDSTONE)
                || s.is(Blocks.MUD_BRICK_SLAB) || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.SMOOTH_SANDSTONE_SLAB) || s.is(Blocks.SMOOTH_RED_SANDSTONE_SLAB) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICK_SLAB);
    }

    /** Road, or the deck of a road bridge. Only for the way through the wall: these blocks are also house floors and roofs. */
    static boolean deck(BlockState s) {
        return road(s) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.CRACKED_STONE_BRICKS) || s.is(Blocks.MOSSY_STONE_BRICKS) || s.is(Blocks.POLISHED_ANDESITE)
                || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_SLABS);
    }

    private static boolean loaded(ServerLevel l, int x, int z) { return l.getChunkSource().getChunkNow(x >> 4, z >> 4) != null; }

    /** y of the surface block of a free column (not the wall's): the top block that is not leaves, snow layer or plant. */
    private static int top(ServerLevel l, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = l.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > l.getMinBuildHeight(); y--) {
            BlockState s = l.getBlockState(m.set(x, y, z));
            if (s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty() || s.is(BlockTags.LEAVES)) continue;
            return y;
        }
        return l.getMinBuildHeight();
    }

    /** Opens the crossings of this wall. Returns the number of gates opened. */
    static int reconcile(ServerLevel level, TownWallPiece w) {
        if (w.fort != null) return round(level, w.fort);
        int led = 0;
        for (Gate g : w.gatehouses()) if (join(level, g)) led++;
        if (w.curtain != null) {
            int n = led;
            for (int[] s : w.curtain.sides()) {
                CurtainPlan.Cell c = w.curtain.cells.get(s[0]);     // d counts outward from the inner line, two blocks in from the cells
                n += side(level, s[1] - 1, 3, false, (t, d) -> c.x() + c.ax() * t + c.nx() * (d - 2), (t, d) -> c.z() + c.az() * t + c.nz() * (d - 2), t -> w.nearCastle(c.x() + c.ax() * t, c.z() + c.az() * t));
            }
            return n;
        }
        if (!w.closed || w.lay == null) return 0;
        int opened = led, thick = w.palisade ? 1 : 3;
        for (int[] s : w.lay.sides()) {
            int ox = w.site.ox + s[0], oz = w.site.oz + s[1];
            // (t along the side, d outward from the wall's inner line)
            opened += side(level, s[4], thick, w.palisade || w.ruined, (t, d) -> ox + s[2] * t + s[5] * d, (t, d) -> oz + s[3] * t + s[6] * d, t -> w.nearCastle(ox + s[2] * t, oz + s[3] * t));
        }
        for (int[] s : w.lay.slants()) opened += aslant(level, w, s, thick);
        return opened;
    }

    /** A gate built with the wall: its middle in the middle of the wall, the way out of town, its {@link TownGate} look (-1: a plain arch) and how much wider it is. */
    record Gate(int x, int z, int nx, int nz, int style, int e) {
        int out(int px, int pz) { return (px - x) * nx + (pz - z) * nz; }
        int along(int px, int pz) { return Math.abs((px - x) * nz + (pz - z) * nx); }
        /** Open country before this gate: past its towers. */
        boolean before(int px, int pz) { return out(px, pz) > (style < 0 ? 1 : along(px, pz) <= 2 + e ? 2 : 5); }
    }

    /** Fewer blocks of road than this in one piece are no road. */
    static final int SCRAP = 12;

    /** Everything of {@code on} that hangs together with (x, z), a block up or down at a time, corners too, no further than {@code far} from it. Pure. */
    static java.util.Set<Long> patch(int x, int z, int far, java.util.function.IntBinaryOperator ground, java.util.function.BiPredicate<Integer, Integer> on) {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        if (on.test(x, z)) { q.add(new int[]{x, z}); seen.add(net.minecraft.world.level.ChunkPos.asLong(x, z)); }
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int y = ground.applyAsInt(c[0], c[1]);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int a = c[0] + dx, b = c[1] + dz;
                if (Math.abs(a - x) > far || Math.abs(b - z) > far || seen.contains(net.minecraft.world.level.ChunkPos.asLong(a, b)) || !on.test(a, b) || Math.abs(ground.applyAsInt(a, b) - y) > 1) continue;
                seen.add(net.minecraft.world.level.ChunkPos.asLong(a, b)); q.add(new int[]{a, b});
            }
        }
        return seen;
    }

    /** From a gate's own road at (x, z) over open ground to the nearest other road (as {@link #lead}); null when there is none, or it hangs together with this one already. Pure. */
    static List<int[]> toRoad(int x, int z, java.util.function.IntBinaryOperator ground, java.util.function.BiPredicate<Integer, Integer> on) {
        java.util.Set<Long> own = patch(x, z, 2 * LEAD, ground, on);
        return lead(x, z, ground, (a, b) -> {
            if (!on.test(a, b) || own.contains(net.minecraft.world.level.ChunkPos.asLong(a, b))) return false;
            java.util.Set<Long> other = patch(a, b, LEAD, ground, on);
            if (other.size() >= SCRAP) return true;
            own.addAll(other);
            return false;
        });
    }

    /** A road that stops beside this gate's towers (they stand in its way, MM-666) is led on to the gate. */
    private static boolean join(ServerLevel level, Gate g) {
        int x0 = g.x + g.nx * 6, z0 = g.z + g.nz * 6;
        java.util.Map<Long, Integer> known = new java.util.HashMap<>();
        java.util.function.IntBinaryOperator ground = (x, z) -> !g.before(x, z) ? NONE : known.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x, z), k -> ground(level, x, z));
        java.util.function.BiPredicate<Integer, Integer> on = (x, z) -> { int y = ground.applyAsInt(x, z); return y != NONE && road(level.getBlockState(new BlockPos(x, y, z))); };
        List<int[]> way = toRoad(x0, z0, ground, on);
        if (way == null || way.isEmpty()) return false;
        pave(level, way, ground, Blocks.DIRT_PATH.defaultBlockState());
        return true;
    }

    /** The same for a slanting stretch: the way through is square to the axis the stretch runs along the more. */
    private static int aslant(ServerLevel level, TownWallPiece w, int[] s, int thick) {
        WallLayout lay = w.lay;
        java.util.List<Integer> rows = new ArrayList<>();                  // the outer cell of every row
        for (int k = 0; k < s[1]; k++) { int c = (s[0] + k) % lay.n; if (lay.deep[c] == 3) rows.add(c); }
        int n = rows.size(), opened = 0;
        if (n < 8) return 0;
        boolean[] outside = new boolean[n];
        for (int t = 3; t < n - 3; t++) for (int d = thick + 1; d <= thick + 3 && !outside[t]; d++) {
            int c = rows.get(t), x = w.site.ox + lay.u[c] + lay.du[c] * d, z = w.site.oz + lay.v[c] + lay.dv[c] * d;
            outside[t] = !w.nearCastle(x, z) && loaded(level, x, z) && deck(level.getBlockState(new BlockPos(x, top(level, x, z), z)));
        }
        for (int[] run : arrivals(outside)) {
            int c = rows.get(run[0] + run[1] / 2), nx = lay.du[c], nz = lay.dv[c], x0 = w.site.ox + lay.u[c], z0 = w.site.oz + lay.v[c], half = WagonGate.MAIN_W / 2, lo = 0, hi = 0;
            for (int q : rows) if (Math.abs((lay.u[q] - lay.u[c]) * nz + (lay.v[q] - lay.v[c]) * nx) <= half) {
                int depth = (lay.u[q] - lay.u[c]) * nx + (lay.v[q] - lay.v[c]) * nz;
                lo = Math.min(lo, depth - 1); hi = Math.max(hi, depth);
            }
            int from = lo, wide = Math.max(WagonGate.ENTRY_W, Math.min(run[1], WagonGate.MAIN_W));
            if (open(level, new int[]{20 - wide / 2, wide}, hi - lo + thick, w.palisade || w.ruined, (t, d) -> x0 + nz * (t - 20) + nx * (d + from), (t, d) -> z0 + nx * (t - 20) + nz * (d + from))) opened++;
        }
        return opened;
    }

    /** The same for a round palisade (MM-620): a road at its outside gets a straight way through, square to the side it comes in by. */
    private static int round(ServerLevel level, FortPlan p) {
        FortPlan.Loop l = p.loops.get(0);
        int n = l.length(), opened = 0;
        boolean[] outside = new boolean[n];
        int[] b = p.box();
        for (int z = b[1]; z <= b[3]; z++) for (int x = b[0]; x <= b[2]; x++) {
            int i = p.nearest(0, x, z);
            if (i < 0 || outside[i] || l.gap[i] || p.inside(0, x, z) || p.fort != null && p.inside(1, x, z) || p.away(0, x, z) > 13 || !loaded(level, x, z)) continue;
            FortPlan.Node t = l.node[i] < 0 ? null : p.nodes.get(l.node[i]);
            if (t != null && t.kind() != FortPlan.GATE) continue;
            outside[i] = laid(level.getBlockState(new BlockPos(x, top(level, x, z), z)));
        }
        for (int[] run : arrivals(outside)) {
            int c = run[0] + run[1] / 2, sx = 0, sz = 0;
            for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) if (p.inside(0, l.x[c] + dx, l.z[c] + dz)) { sx -= dx; sz -= dz; }
            boolean x = Math.abs(sx) >= Math.abs(sz);
            int px = sx >= 0 ? 1 : -1, pz = sz >= 0 ? 1 : -1;
            Way w = way(l, c, run[1], x ? px : 0, x ? 0 : pz);
            // where the palisade slants, a road that comes in slanting too lies beside this way, not before it: the post and the axis near here that have most of it before them (MM-410)
            int hand = w.hand(level);
            if (hand < HAND && sx != 0 && sz != 0) for (int k = 1; k <= 2 * SHIFT; k++) for (int axis = 0; axis < 2; axis++) {
                int i = Math.floorMod(c + ((k & 1) == 0 ? -k / 2 : (k + 1) / 2), n);
                if (l.gap[i] || l.node[i] >= 0) continue;
                Way o = way(l, i, run[1], axis == 0 ? px : 0, axis == 0 ? 0 : pz);
                int h = o.hand(level);
                if (h >= HAND && h > hand) { hand = h; w = o; }
            }
            if (open(level, w.run, w.thick, true, w.X, w.Z)) opened++;
        }
        return opened;
    }

    /** A way through a wall as {@link #open} takes it: t along the wall, d outward. */
    private record Way(int[] run, int thick, java.util.function.IntBinaryOperator X, java.util.function.IntBinaryOperator Z) {
        /** Blocks of laid road before it. */
        int hand(ServerLevel level) {
            int n = 0;
            for (int t = run[0]; t < run[0] + run[1]; t++) for (int d = thick + 1; d <= thick + 6; d++) {
                int x = X.applyAsInt(t, d), z = Z.applyAsInt(t, d);
                if (loaded(level, x, z) && laid(level.getBlockState(new BlockPos(x, top(level, x, z), z)))) n++;
            }
            return n;
        }
    }

    /** The way through a round palisade at its post {@code c}, out of town along (nx, nz), for a road this wide. */
    private static Way way(FortPlan.Loop l, int c, int road, int nx, int nz) {
        int n = l.length(), half = WagonGate.MAIN_W / 2, lo = 0, hi = 0;
        for (int q = -FortPlan.BAND; q <= FortPlan.BAND; q++) {
            int i = Math.floorMod(c + q, n), across = Math.abs((l.x[i] - l.x[c]) * nz + (l.z[i] - l.z[c]) * nx), depth = (l.x[i] - l.x[c]) * nx + (l.z[i] - l.z[c]) * nz;
            if (across <= half) { lo = Math.min(lo, depth); hi = Math.max(hi, depth); }
        }
        int x0 = l.x[c], z0 = l.z[c], from = lo, wide = Math.max(WagonGate.ENTRY_W, Math.min(road, WagonGate.MAIN_W));
        return new Way(new int[]{20 - wide / 2, wide}, hi - lo + (l.stage >= 3 ? 2 : 1), (t, d) -> x0 + nz * (t - 20) + nx * (d + from), (t, d) -> z0 + nx * (t - 20) + nz * (d + from));
    }

    /** Fewer blocks of laid road than this before the wall are no road. */
    static final int HAND = 6;
    /** Posts to either side of where a road comes to a slanting palisade that its way through may move. */
    static final int SHIFT = 6;

    /** Widest stretch of the wall a road can take up where it comes in; more than that and it runs alongside. */
    static final int MAX_RUN = 12;
    /** How far inside the wall the village's own street may end for the road to be led on to it. */
    static final int LEAD = 24;
    /** With no street that near: how far in from the wall one must be able to walk for a gate to be worth opening. */
    static final int ROOM = 12;
    private static final int NONE = Integer.MIN_VALUE;

    /** Where a road comes in: {@code {start, length}} of every run of columns with road outside the wall, gaps of up to two (grass scattered in the road) closed. Pure. */
    static List<int[]> arrivals(boolean[] outside) {
        List<int[]> out = stretches(outside);
        out.removeIf(r -> r[1] > MAX_RUN);
        return out;
    }

    /** The same with roads that run alongside. Pure. */
    private static List<int[]> stretches(boolean[] outside) {
        boolean[] on = outside.clone();
        for (int i = 1; i < on.length; i++) if (!outside[i] && outside[i - 1]) for (int k = 1; k <= 2 && i + k < on.length; k++) if (outside[i + k]) { for (int q = i; q < i + k; q++) on[q] = true; break; }
        return runs(on, MIN_RUN);
    }

    /** Floor of the passage {@code step} of {@code steps} on the way from height {@code from} to {@code to}: never more than one block between two when they differ by less than {@code steps}. Pure. */
    static int floorAt(int from, int to, int step, int steps) { return from + Math.round((to - from) * step / (float) steps); }

    /**
     * The way over open ground from (x, z) to the nearest street, one block up or down at a time: the cells from the start to the last one before the street
     * (empty when the start is one). Null when no street is within {@link #LEAD}. {@code ground} gives a column's height, {@code NONE} where nobody may walk. Pure.
     */
    static List<int[]> lead(int x, int z, java.util.function.IntBinaryOperator ground, java.util.function.BiPredicate<Integer, Integer> street) {
        if (ground.applyAsInt(x, z) == NONE) return null;
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        java.util.Map<Long, int[]> from = new java.util.HashMap<>();
        q.add(new int[]{x, z}); from.put(net.minecraft.world.level.ChunkPos.asLong(x, z), new int[]{x, z});
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (street.test(c[0], c[1])) {
                java.util.LinkedList<int[]> way = new java.util.LinkedList<>();
                while (c[0] != x || c[1] != z) { c = from.get(net.minecraft.world.level.ChunkPos.asLong(c[0], c[1])); way.addFirst(c); }
                return way;
            }
            int y = ground.applyAsInt(c[0], c[1]);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = c[0] + d[0], b = c[1] + d[1];
                if (Math.abs(a - x) > LEAD || Math.abs(b - z) > LEAD || from.containsKey(net.minecraft.world.level.ChunkPos.asLong(a, b))) continue;
                int h = ground.applyAsInt(a, b);
                if (h == NONE || Math.abs(h - y) > 1) continue;
                from.put(net.minecraft.world.level.ChunkPos.asLong(a, b), c);
                q.add(new int[]{a, b});
            }
        }
        return null;
    }

    private static boolean open(BlockState s) { return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty(); }

    /** Made by hand: gravel also lies about by itself, on a shore for one. */
    private static boolean laid(BlockState s) { return deck(s) && !s.is(Blocks.GRAVEL); }

    private static int side(ServerLevel level, int len, int thick, boolean plain, java.util.function.IntBinaryOperator X, java.util.function.IntBinaryOperator Z, java.util.function.IntPredicate taken) {
        boolean[] outside = new boolean[len + 1];
        for (int t = 3; t <= len - 3; t++) for (int d = thick + 1; d <= thick + 3 && !outside[t]; d++) {
            int x = X.applyAsInt(t, d), z = Z.applyAsInt(t, d);
            outside[t] = !taken.test(t) && loaded(level, x, z) && deck(level.getBlockState(new BlockPos(x, top(level, x, z), z)));
        }
        int opened = 0;
        for (int[] run : arrivals(outside)) if (open(level, run, thick, plain, X, Z)) opened++;
        for (int end : new int[]{0, len}) if (corner(level, len, end, thick, plain, X, Z, outside, taken)) opened++;
        return opened;
    }

    /** No gate is cut this near the end of a stretch, where the next one or a tower begins. */
    static final int END = 3;

    /** The middle of the nearest stretch of five to this end with room for a gate and none taken; -1 when there is none within {@link #LEAD}, or a road comes in there already. Pure. */
    static int beside(int len, int end, boolean[] outside, java.util.function.IntPredicate taken) {
        for (int[] r : stretches(outside)) for (int t = r[0]; t < r[0] + r[1]; t++) if (Math.abs(end - t) <= END + 8) return -1;     // one lone column is no road (MM-410)
        for (int k = END + 2; k <= LEAD - 4 && k <= len - END - 2; k++) {
            boolean free = true;
            for (int q = -2; q <= 2 && free; q++) free = !taken.test(Math.abs(end - k) + q);
            if (free) return Math.abs(end - k);
        }
        return -1;
    }

    /** How far from this end of a stretch its corner reaches: the tower on it takes up more than {@link #END}. Pure. */
    static int cornerEnd(int len, int end, java.util.function.IntPredicate taken) {
        int k = END;
        while (k < END + 8 && k < len && taken.test(Math.abs(end - k))) k++;
        return k;
    }

    /** A road that comes up to a corner of the wall, where no gate fits, is led along the wall to the next place where one does (MM-666). */
    private static boolean corner(ServerLevel level, int len, int end, int thick, boolean plain, java.util.function.IntBinaryOperator X, java.util.function.IntBinaryOperator Z, boolean[] outside, java.util.function.IntPredicate taken) {
        int t0 = beside(len, end, outside, taken);
        if (t0 < 0) return false;
        java.util.Set<Long> road = new java.util.HashSet<>();
        for (int k = -5, to = cornerEnd(len, end, taken); k < to; k++) for (int d = thick + 1; d <= thick + 4; d++) {
            int t = end == 0 ? k : end - k, x = X.applyAsInt(t, d), z = Z.applyAsInt(t, d);
            if (!loaded(level, x, z)) return false;
            BlockState s = level.getBlockState(new BlockPos(x, top(level, x, z), z));
            if (road(s) && laid(s) && !s.is(Blocks.COBBLESTONE)) {
                if (k >= END && through(level, t, thick, top(level, x, z), X, Z)) return false;     // a gate of the wall's own, or no wall at all: it is in already
                road.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
            }
        }
        if (road.size() < 4) return false;
        int nx = X.applyAsInt(0, 1) - X.applyAsInt(0, 0), nz = Z.applyAsInt(0, 1) - Z.applyAsInt(0, 0), wx = X.applyAsInt(0, thick), wz = Z.applyAsInt(0, thick);
        java.util.function.IntBinaryOperator out = (x, z) -> (x - wx) * nx + (z - wz) * nz <= 0 ? NONE : ground(level, x, z);
        int x0 = X.applyAsInt(t0, thick + 2), z0 = Z.applyAsInt(t0, thick + 2), in = ground(level, X.applyAsInt(t0, -2), Z.applyAsInt(t0, -2)), here = out.applyAsInt(x0, z0);
        if (in == NONE || here == NONE || Math.abs(in - here) > thick + 2) return false;
        List<int[]> way = lead(x0, z0, out, (x, z) -> road.contains(net.minecraft.world.level.ChunkPos.asLong(x, z)));
        if (way == null || way.isEmpty()) return false;
        pave(level, way, out, Blocks.DIRT_PATH.defaultBlockState());
        return open(level, new int[]{t0 - 1, 3}, thick, plain, X, Z);
    }

    /** Can one walk through the wall here, about as high as the road outside? */
    private static boolean through(ServerLevel level, int t, int thick, int out, java.util.function.IntBinaryOperator X, java.util.function.IntBinaryOperator Z) {
        for (int d = 0; d < thick; d++) {
            boolean gap = false;
            for (int y = out - 3; y <= out + 3 && !gap; y++) {
                BlockPos p = new BlockPos(X.applyAsInt(t, d), y, Z.applyAsInt(t, d));
                BlockState under = level.getBlockState(p.below());
                gap = !open(under) && under.getFluidState().isEmpty() && !under.is(BlockTags.FENCES) && !under.is(BlockTags.LOGS) && open(level.getBlockState(p)) && open(level.getBlockState(p.above()));
            }
            if (!gap) return false;
        }
        return true;
    }

    /** Opens the wall where this road comes in and leads it on to the street inside. False when it is open already or cannot be. */
    private static boolean open(ServerLevel level, int[] run, int thick, boolean posts, java.util.function.IntBinaryOperator X, java.util.function.IntBinaryOperator Z) {
        int n = Math.min(run[1], WagonGate.MAIN_W), a = run[0] + (run[1] - n) / 2, mid = a + n / 2;
        // the road outside: where it is, how high, what it is made of; at least a few blocks of it laid by hand
        java.util.Map<BlockState, Integer> kinds = new java.util.HashMap<>();
        java.util.TreeMap<Integer, List<Integer>> rows = new java.util.TreeMap<>();
        int hand = 0, out = NONE, reach = thick + 1, best = Integer.MAX_VALUE;
        for (int t = run[0]; t < run[0] + run[1]; t++) for (int d = thick + 1; d <= thick + 6; d++) {
            int x = X.applyAsInt(t, d), z = Z.applyAsInt(t, d);
            if (!loaded(level, x, z)) return false;
            int y = top(level, x, z);
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (!deck(s)) continue;
            if (laid(s)) hand++;
            if (s.isCollisionShapeFullBlock(level, new BlockPos(x, y, z)) || s.is(Blocks.DIRT_PATH)) kinds.merge(s, 1, Integer::sum);
            int near = Math.abs(t - mid) + 3 * (d - thick - 1);
            if (near < best) { best = near; out = y; reach = d; }
            rows.computeIfAbsent(d, k -> new ArrayList<>()).add(y);
        }
        if (hand < HAND || out == NONE) return false;
        for (var row : rows.entrySet()) if (2 * row.getValue().size() >= run[1]) {      // where the road is there in its width: one stray block or a railing says nothing about its height
            java.util.Collections.sort(row.getValue());
            reach = row.getKey(); out = row.getValue().get(row.getValue().size() / 2);
            break;
        }
        BlockState surf = kinds.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(Blocks.DIRT_PATH.defaultBlockState());
        if (surf.is(Blocks.COBBLESTONE) || surf.is(Blocks.GRAVEL)) surf = Blocks.DIRT_PATH.defaultBlockState();
        int ix = X.applyAsInt(mid, -2), iz = Z.applyAsInt(mid, -2);
        if (!loaded(level, ix, iz)) return false;
        // open already: somewhere in the run one can walk through the wall
        for (int t = run[0] - 1; t <= run[0] + run[1]; t++) if (through(level, t, thick, out, X, Z)) return false;
        java.util.function.IntBinaryOperator ground = (x, z) -> ground(level, x, z);
        int in = ground.applyAsInt(ix, iz);
        if (in == NONE || Math.abs(in - out) > reach + 1) return false;
        int nx = X.applyAsInt(0, 1) - X.applyAsInt(0, 0), nz = Z.applyAsInt(0, 1) - Z.applyAsInt(0, 0);
        java.util.function.IntBinaryOperator inside = (x, z) -> (x - ix) * nx + (z - iz) * nz > 0 ? NONE : ground.applyAsInt(x, z);   // never back out through the wall
        List<int[]> way = lead(ix, iz, inside, (x, z) -> deck(level.getBlockState(new BlockPos(x, ground.applyAsInt(x, z), z))));
        if (way == null) {
            if (lead(ix, iz, inside, (x, z) -> (ix - x) * nx + (iz - z) * nz >= ROOM) == null) return false;
            way = List.of();
        }

        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int t = a; t < a + n; t++) for (int d = -1; d < reach; d++) {       // up to where the road outside begins
            int x = X.applyAsInt(t, d), z = Z.applyAsInt(t, d), f = floorAt(in, out, d + 2, reach + 2);
            if (d > thick && deck(level.getBlockState(new BlockPos(x, top(level, x, z), z)))) continue;
            boolean wall = d >= 0 && d < thick;
            int top = f;
            for (int y = f + 1; y <= f + 12; y++) { if (level.getBlockState(m.set(x, y, z)).isAir()) break; top = y; }
            int clear = !wall || posts ? Math.max(WagonGate.MAIN_H, wall ? top - f : 0) : Math.min(WagonGate.MAIN_H, Math.max(2, top - f - 1));   // stone keeps its top as a lintel, a palisade's gate is a plain opening
            for (int y = f + 1; y <= f + clear; y++) level.setBlock(m.set(x, y, z), Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(m.set(x, f, z), surf, 3);
            for (int y = f - 1; y >= f - 3 && open(level.getBlockState(m.set(x, y, z))); y--) level.setBlock(m, Blocks.DIRT.defaultBlockState(), 3);
        }
        pave(level, way, ground, surf);
        return true;
    }

    /** Height of the open ground here; {@code NONE} where nobody may walk or nothing is loaded. */
    private static int ground(ServerLevel level, int x, int z) {
        int y = loaded(level, x, z) ? Curtain.surface(level, x, z) : NONE;
        if (y == NONE) return NONE;
        BlockState s = level.getBlockState(new BlockPos(x, y, z));
        return deck(s) || TownWallPiece.natural(s) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) ? y : NONE;
    }

    /** Lays a road three wide along these cells. */
    private static void pave(ServerLevel level, List<int[]> way, java.util.function.IntBinaryOperator ground, BlockState surf) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int[] c : way) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int x = c[0] + dx, z = c[1] + dz, y = ground.applyAsInt(x, z);
            if (y == NONE || Math.abs(y - ground.applyAsInt(c[0], c[1])) > 1 || deck(level.getBlockState(m.set(x, y, z)))) continue;
            for (int h = 1; h <= 3; h++) if (!level.getBlockState(m.set(x, y + h, z)).isAir()) level.setBlock(m, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(m.set(x, y, z), surf, 3);
        }
    }
}
