package io.github.connerkward.tradewindlib;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Builds a {@link FortPlan} (MM-620) block by block. It goes through the whole plan every time and leaves it to {@link Out} which columns count, so one chunk, the
 * whole wall and taking it down again are all the same walk.
 */
final class FortBuild {
    /** Where the blocks go. */
    interface Out {
        boolean in(int x, int z);
        /** The top solid block of the ground here; only asked for a column that is {@link #in}. */
        int ground(int x, int z);
        void put(int x, int y, int z, BlockState s);
        /** The same from y down to the ground. */
        void down(int x, int y, int z, BlockState s);
        /** Nothing may be in the way here. */
        void clear(int x, int y, int z);
        /** Is a road or street here (no post, no stake)? */
        boolean road(int x, int z);
    }

    /** What it is made of. */
    record Wood(Block log, Block planks, Block slab, Block fence, Block roof, Block ridge) {
        /** Roofs are darker than the rest, so towers read from afar and from above (MM-D811). */
        static Wood of(Block log, Block planks) {
            boolean dark = planks == Blocks.SPRUCE_PLANKS || planks == Blocks.DARK_OAK_PLANKS;
            return new Wood(log, planks, kin(planks, "_slab", Blocks.OAK_SLAB), kin(planks, "_fence", Blocks.OAK_FENCE), dark ? Blocks.DARK_OAK_STAIRS : Blocks.SPRUCE_STAIRS, dark ? Blocks.DARK_OAK_SLAB : Blocks.SPRUCE_SLAB);
        }

        static Wood of(String style) {
            Curtain.Mat m = Curtain.Mat.of(style);
            Block log = m.timber() && m.log().defaultBlockState().is(net.minecraft.tags.BlockTags.LOGS) && m.log().defaultBlockState().hasProperty(RotatedPillarBlock.AXIS) ? m.log() : style.contains("desert") || style.contains("badlands") || style.contains("mesa") ? Blocks.ACACIA_LOG : Blocks.OAK_LOG;
            return of(log);
        }

        /** Everything of the log's own wood: what a village builds its trim of may be stone. */
        static Wood of(Block log) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(log);
            Block planks = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath().replace("stripped_", "").replaceAll("_(log|wood|stem)$", "_planks"))).orElse(Blocks.OAK_PLANKS);
            return of(log, planks);
        }

        private static Block kin(Block planks, String to, Block or) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(planks);
            return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath().replace("_planks", to))).orElse(or);
        }
    }

    private final FortPlan p;
    private final Out o;
    private final BlockState log, planks, fence;
    private final Wood wood;

    private FortBuild(FortPlan p, Wood wood, Out o) {
        this.p = p; this.o = o; this.wood = wood;
        log = wood.log().defaultBlockState(); planks = wood.planks().defaultBlockState(); fence = wood.fence().defaultBlockState();
    }

    static void build(FortPlan p, Wood wood, Out o) {
        FortBuild b = new FortBuild(p, wood, o);
        for (int k = 0; k < p.loops.size(); k++) { b.row(k); b.deck(k); }
        for (int[] r : p.ramps) b.stairs(r);
        for (FortPlan.Node n : p.nodes) switch (n.kind()) {
            case FortPlan.GATE -> b.gate(n);
            case FortPlan.TOWER -> b.tower(n);
            case FortPlan.BLOCKHOUSE -> b.blockhouse(n);
            case FortPlan.WATCHTOWER -> b.lookout(n, 9, 2);
            case FortPlan.KEEP -> { b.lookout(n, 10, 3); b.yard(n); }
            default -> { }
        }
    }

    private void put(int x, int y, int z, BlockState s) { if (o.in(x, z)) o.put(x, y, z, s); }
    private void down(int x, int y, int z, BlockState s) { if (o.in(x, z)) o.down(x, y, z, s); }
    private void clear(int x, int y, int z) { if (o.in(x, z)) o.clear(x, y, z); }

    /** Does the inside of the fort take this column away from the village's own line? */
    private boolean taken(int k, int x, int z) { return k == 0 && p.fort != null && p.inside(1, x, z); }

    // ---- posts ----
    private void row(int k) {
        FortPlan.Loop l = p.loops.get(k);
        int n = l.length();
        for (int i = 0; i < n; i++) {
            if (l.gap[i]) continue;
            FortPlan.Node t = l.node[i] < 0 ? null : p.nodes.get(l.node[i]);
            if (t != null && t.kind() != FortPlan.GATE) continue;                    // its own walls stand here
            int x = l.x[i], z = l.z[i], S = (l.h2[i] + 1) / 2, across = t == null ? 99 : Math.abs((x - t.x()) * t.nz() + (z - t.z()) * t.nx());
            if (l.deck[i]) {
                boolean low = Math.floorMod(i, 3) == 0;
                int top = low ? S : S + 1;
                if (across <= FortPlan.OPEN) { for (int y = t.floor() + WagonGate.MAIN_H; y <= top; y++) put(x, y, z, y == t.floor() + WagonGate.MAIN_H ? beam(t.nz() != 0) : log); }
                else down(x, top, z, log);
                if (!low) put(x, top + 1, z, fence);
            } else {
                if (across <= FortPlan.OPEN) continue;
                int g = l.g[i];
                for (int e = -2; e <= 2; e++) { int q = Math.floorMod(i + e, n); if (!l.gap[q]) g = Math.max(g, l.g[q] - (Math.abs(e) == 2 ? 1 : 0)); }
                int top = g + (l.stage >= 2 ? 5 : 4) + (p.noise(x, z) % 3 == 0 ? 1 : 0);
                if (l.deck[Math.floorMod(i - 1, n)] || l.deck[(i + 1) % n]) top = Math.max(top, S + 1);
                down(x, top, z, log);
                put(x, top + 1, z, fence);
            }
        }
        if (l.stage < 3) return;
        int[] b = p.box();                                                            // the second row, lower, against the outside of the first
        for (int z = b[1]; z <= b[3]; z++) for (int x = b[0]; x <= b[2]; x++) {
            int i = p.nearest(k, x, z);
            if (i < 0 || p.inside(k, x, z) || p.away(k, x, z) > 2 || l.gap[i] || l.node[i] >= 0 || taken(k, x, z) || k == 1 && p.inside(0, x, z) && p.nearest(0, x, z) >= 0 && p.away(0, x, z) <= 4) continue;
            int S = l.deck[i] ? (l.h2[i] + 1) / 2 : l.g[i] + 5;
            down(x, S - 2 - (p.noise(x, z) & 1), z, log);
        }
        for (int z = b[1]; z <= b[3]; z++) for (int x = b[0]; x <= b[2]; x++) {         // stakes
            int i = p.nearest(k, x, z);
            if (i < 0 || p.inside(k, x, z) || p.noise(x, z) % 4 != 0 || taken(k, x, z) || k == 1 && p.inside(0, x, z)) continue;
            int q = p.away(k, x, z);
            if (q < 13 || q > 20 || l.gap[i] || !o.in(x, z) || o.road(x, z)) continue;
            boolean way = false;
            for (FortPlan.Node t : p.nodes) if (t.kind() == FortPlan.GATE && Math.max(Math.abs(t.x() - x), Math.abs(t.z() - z)) < 9 || t.kind() == FortPlan.BLOCKHOUSE && Math.max(Math.abs(t.x() - x), Math.abs(t.z() - z)) < 6) way = true;
            if (!way) down(x, o.ground(x, z) + 2, z, fence);
        }
    }

    private BlockState beam(boolean x) { return log.setValue(RotatedPillarBlock.AXIS, x ? Direction.Axis.X : Direction.Axis.Z); }
    private BlockState step(int h2) { return wood.slab().defaultBlockState().setValue(SlabBlock.TYPE, (h2 & 1) == 0 ? SlabType.TOP : SlabType.BOTTOM); }
    /** The block one stands on at height h2 / 2. */
    private static int under(int h2) { return Math.floorDiv(h2 - 1, 2); }

    // ---- walkway ----
    private void deck(int k) {
        FortPlan.Loop l = p.loops.get(k);
        int[] b = p.box();
        for (int z = b[1]; z <= b[3]; z++) for (int x = b[0]; x <= b[2]; x++) {
            int i = p.nearest(k, x, z);
            if (i < 0 || !l.deck[i] || !p.inside(k, x, z) || taken(k, x, z) || !o.in(x, z)) continue;
            int q = p.away(k, x, z);
            if (q == 0 || q > 5) continue;
            FortPlan.Node t = l.node[i] < 0 ? null : p.nodes.get(l.node[i]);
            int y = under(l.h2[i]);
            o.put(x, y, z, step(l.h2[i]));
            for (int e = 1; e <= 3; e++) o.clear(x, y + e, z);
            if (q >= 4 && i % 5 == 0 && (t == null || Math.abs((x - t.x()) * t.nz() + (z - t.z()) * t.nx()) > FortPlan.OPEN)) o.down(x, y - 1, z, fence);
        }
    }

    /** Landing beside the walkway, then a step a block, two wide; it goes on until it meets the ground, whatever the plan thought of that. */
    private void stairs(int[] r) {
        BlockState s = kinStairs().setValue(StairBlock.FACING, Direction.fromDelta(-r[4], 0, -r[5])).setValue(StairBlock.HALF, Half.BOTTOM);
        for (int lane = 0; lane <= 1; lane++) for (int e = 0; e <= r[9] + 3; e++) {
            int x = r[2] + r[4] * e + r[6] * lane, z = r[3] + r[5] * e + r[7] * lane, y = e == 0 ? under(r[8]) : (r[8] + 1) / 2 - e - 1;
            if (!o.in(x, z) || y <= o.ground(x, z)) continue;
            o.put(x, y, z, e == 0 ? step(r[8]) : s);
            for (int c = 1; c <= 3; c++) o.clear(x, y + c, z);
            if (e == 0 || e % 3 == 0) o.down(x, y - 1, z, fence);
        }
    }

    private BlockState kinStairs() { return Wood.kin(wood.planks(), "_stairs", Blocks.OAK_STAIRS).defaultBlockState(); }

    // ---- gates ----
    private void gate(FortPlan.Node n) {
        FortPlan.Loop l = p.loops.get(n.loop());
        boolean over = l.deck[n.at()];
        int f = n.floor(), S = l.h2[n.at()] / 2, thick = l.stage >= 3 ? 1 : 0;
        for (int k = -FortPlan.OPEN; k <= FortPlan.OPEN; k++) for (int q = -4; q <= 4; q++) {
            int x = n.x() - n.nz() * k + n.nx() * q, z = n.z() + n.nx() * k + n.nz() * q;
            if (!o.in(x, z)) continue;
            int g = o.ground(x, z), y = Math.max(f - 1 - Math.max(0, Math.abs(q) - 2), Math.min(f - 1 + Math.max(0, Math.abs(q) - 2), g));   // level under the gate, easing off to the ground on both sides
            if (Math.abs(q) > 2 && Math.abs(g - (f - 1)) > 4) continue;
            for (int e = 1; e <= WagonGate.MAIN_H; e++) o.clear(x, y + e, z);
            if (Math.abs(q) <= 2 || Math.abs(k) <= 1) o.down(x, y, z, Blocks.DIRT.defaultBlockState());
            if (Math.abs(k) <= 2 || Math.abs(q) <= 2) o.put(x, y, z, Blocks.DIRT_PATH.defaultBlockState());
        }
        int side = FortPlan.OPEN + 1, top = over ? S + 2 : f + 6;
        for (int k : new int[]{-side, side}) {
            for (int q = 0; q <= thick; q++) down(at(n, k, q)[0], top - 2 * q, at(n, k, q)[1], log);
            put(at(n, k, 0)[0], top + 1, at(n, k, 0)[1], fence);
        }
        if (!over) for (int k = -side; k <= side; k++) { int[] c = at(n, k, 0); put(c[0], f + WagonGate.MAIN_H, c[1], beam(n.nz() != 0)); }
        for (int k = -2; k <= 2; k += 4) put(at(n, k, 0)[0], f + WagonGate.MAIN_H - 1, at(n, k, 0)[1], Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        if (!over || l.stage < 4 || n.loop() == 1) return;
        for (int k : new int[]{-side, side}) {                                       // a roof over the walkway above the gate, ridge along the wall
            for (int y = S; y <= S + 3; y++) for (int q : new int[]{0, -3}) put(at(n, k, q)[0], y, at(n, k, q)[1], log);
            down(at(n, k, -3)[0], S - 1, at(n, k, -3)[1], log);
        }
        for (int k = -side; k <= side; k++) { int[] c = at(n, k, -3); put(c[0], S - 1, c[1], beam(n.nz() != 0)); if (Math.abs(k) < side && Math.floorMod(k, 2) == 0) put(c[0], S, c[1], fence); }
        Direction out = Direction.fromDelta(n.nx(), 0, n.nz());
        for (int k = -side - 1; k <= side + 1; k++) for (int q = -5; q <= 2; q++) {
            int e = q >= -1 ? 2 - q : q + 5, y = S + 3 + e;                           // 0 1 2 3 | 3 2 1 0
            int[] c = at(n, k, q);
            put(c[0], y, c[1], stair(q >= -1 ? out.getOpposite() : out));
            if (Math.abs(k) == side) for (int v = S + 4; v < y; v++) put(c[0], v, c[1], planks);
        }
    }

    private int[] at(FortPlan.Node n, int k, int q) { return new int[]{n.x() - n.nz() * k + n.nx() * q, n.z() + n.nx() * k + n.nz() * q}; }
    private BlockState stair(Direction up) { return wood.roof().defaultBlockState().setValue(StairBlock.FACING, up).setValue(StairBlock.HALF, Half.BOTTOM); }

    /** A four-sided roof whose eaves lie half blocks from the middle at y. */
    private void roof(int x, int y, int z, int half) {
        for (int r = half, e = 0; r >= 0; r--, e++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            BlockState s = r == 0 ? wood.ridge().defaultBlockState() : Math.abs(dz) == r ? stair(dz < 0 ? Direction.SOUTH : Direction.NORTH) : stair(dx < 0 ? Direction.EAST : Direction.WEST);
            put(x + dx, y + e, z + dz, s);
        }
    }

    /** Mast with a ladder on the side that looks into the village, from the ground up to where one stands at {@code top}. */
    private void ladder(FortPlan.Node n, int top) {
        down(n.x(), top - 1, n.z(), log);
        int nx = n.nx() == 0 && n.nz() == 0 ? 0 : n.nx(), nz = n.nx() == 0 && n.nz() == 0 ? 1 : n.nz(), x = n.x() - nx, z = n.z() - nz;
        if (!o.in(x, z)) return;
        BlockState s = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.fromDelta(-nx, 0, -nz));
        for (int y = o.ground(x, z) + 1; y < top; y++) o.put(x, y, z, s);
    }

    // ---- towers ----
    /** Joined to the wall: closed towards the outside up to the walkway, open below on the inside, a platform one storey higher. */
    private void tower(FortPlan.Node n) {
        FortPlan.Loop l = p.loops.get(n.loop());
        int F = n.floor(), up = F + 4, h = 2;
        boolean deck = l.deck[n.at()], roofed = l.stage >= 4 || p.noise(n.x(), n.z()) % 2 == 0;
        for (int dx = -h; dx <= h; dx++) for (int dz = -h; dz <= h; dz++) {
            int x = n.x() + dx, z = n.z() + dz, i = p.nearest(n.loop(), x, z);
            boolean corner = Math.abs(dx) == h && Math.abs(dz) == h, rim = Math.abs(dx) == h || Math.abs(dz) == h;
            boolean line = i >= 0 && p.away(n.loop(), x, z) == 0, out = !p.inside(n.loop(), x, z);
            if (corner && p.onDeck(l, n.loop(), x, z)) {                                // this post would stand in the middle of the walkway: a gap to pass
                down(x, F - 1, z, log);
                for (int y = F + 2; y <= up + 3; y++) put(x, y, z, log);
                clear(x, F, z); clear(x, F + 1, z);
            } else if (corner) down(x, up + 3, z, log);
            else if (out && rim || line && rim) down(x, out ? F : F - 2, z, log);
            else if (line && !deck) down(x, F - 2, z, log);
            if (!corner) { put(x, F - 1, z, planks); put(x, up - 1, z, planks); }
            if (!corner && deck) for (int y = F; y < up - 1; y++) if (!(rim && out && y == F)) clear(x, y, z);
        }
        ring(n.x(), up - 1, n.z(), h + 1, wood.slab().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        ring(n.x(), up, n.z(), h + 1, fence);
        if (roofed) roof(n.x(), up + 4, n.z(), h + 1);
        else for (int dx = -h; dx <= h; dx += 2 * h) for (int dz = -h; dz <= h; dz += 2 * h) put(n.x() + dx, up + 4, n.z() + dz, fence);
        ladder(n, up);
        put(n.x(), up, n.z(), Blocks.LANTERN.defaultBlockState());
    }

    private void ring(int x, int y, int z, int r, BlockState s) {
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (Math.max(Math.abs(dx), Math.abs(dz)) == r) put(x + dx, y, z + dz, s);
    }

    /** Log walls to the ground, an upper storey that leans out on every side with loopholes, a high four-sided roof. The walkway runs through it. */
    private void blockhouse(FortPlan.Node n) {
        FortPlan.Loop l = p.loops.get(n.loop());
        int F = n.floor(), h = 3, H = 4;
        for (int dx = -h; dx <= h; dx++) for (int dz = -h; dz <= h; dz++) {
            int x = n.x() + dx, z = n.z() + dz, m = Math.max(Math.abs(dx), Math.abs(dz));
            boolean door = dx * n.nx() + dz * n.nz() == -h && Math.abs(dx * n.nz() + dz * n.nx()) == 0;
            if (m == h && !door) down(x, F - 2, z, log);
            if (door && o.in(x, z)) { int g = o.ground(x, z); for (int y = g + 3; y <= F - 2; y++) o.put(x, y, z, log); o.clear(x, g + 1, z); o.clear(x, g + 2, z); }
            if (m < h && o.in(x, z)) for (int y = o.ground(x, z) + 1; y < F - 1; y++) o.clear(x, y, z);
        }
        for (int dx = -H; dx <= H; dx++) for (int dz = -H; dz <= H; dz++) {
            int x = n.x() + dx, z = n.z() + dz, m = Math.max(Math.abs(dx), Math.abs(dz));
            put(x, F - 1, z, m == H ? beam(Math.abs(dz) == H) : planks);
            boolean corner = Math.abs(dx) == H && Math.abs(dz) == H;
            if (m < H) { for (int y = F; y <= F + 2; y++) clear(x, y, z); continue; }
            boolean way = false;                                                   // the walkway comes in here
            if (!corner) for (int[] e : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = x + e[0], c = z + e[1];
                if (Math.max(Math.abs(a - n.x()), Math.abs(c - n.z())) <= H) continue;
                int i = p.nearest(n.loop(), a, c);
                if (i >= 0 && l.deck[i] && p.inside(n.loop(), a, c) && !taken(n.loop(), a, c) && p.away(n.loop(), a, c) > 0 && p.away(n.loop(), a, c) <= 5) way = true;
            }
            for (int y = F; y <= F + 2; y++) {
                if (way && y < F + 2) clear(x, y, z);
                else if (y == F + 1 && !corner && Math.floorMod(dx + dz, 2) == 0) clear(x, y, z);       // loopholes
                else put(x, y, z, corner ? log : beam(Math.abs(dz) == H));
            }
        }
        roof(n.x(), F + 3, n.z(), H + 1);
        ladder(n, F);
        put(n.x(), F, n.z(), Blocks.LANTERN.defaultBlockState());
    }

    /** On its own four legs: a platform {@code high} above the ground under a roof. */
    private void lookout(FortPlan.Node n, int high, int h) {
        int f = n.floor() + high;
        for (int dx = -h; dx <= h; dx++) for (int dz = -h; dz <= h; dz++) {
            int x = n.x() + dx, z = n.z() + dz;
            boolean corner = Math.abs(dx) == h && Math.abs(dz) == h, rim = Math.abs(dx) == h || Math.abs(dz) == h;
            if (corner) { down(x, f + 3, z, log); continue; }
            put(x, f - 1, z, planks);
            if (rim) for (int y = n.floor() + 3; y < f - 1; y += 4) put(x, y, z, beam(Math.abs(dz) == h));      // braces
            if (rim && h > 2) put(x, n.floor() + 7, z, beam(Math.abs(dz) == h));
        }
        ring(n.x(), f - 1, n.z(), h + 1, wood.slab().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        ring(n.x(), f, n.z(), h + 1, fence);
        roof(n.x(), f + 4, n.z(), h + 1);
        ladder(n, f);
        put(n.x(), f, n.z(), Blocks.LANTERN.defaultBlockState());
    }

    /** What lies about in the fort's yard. */
    private void yard(FortPlan.Node n) {
        BlockState[] kit = {Blocks.HAY_BLOCK.defaultBlockState(), Blocks.BARREL.defaultBlockState(), Blocks.CAMPFIRE.defaultBlockState(), planks, Blocks.BARREL.defaultBlockState(), Blocks.HAY_BLOCK.defaultBlockState()};
        for (int k = 0; k < kit.length; k++) {
            double a = k * Math.PI / 3 + 0.5;
            int x = n.x() + (int) Math.round(6 * Math.cos(a)), z = n.z() + (int) Math.round(6 * Math.sin(a));
            if (o.in(x, z) && !p.onStairs(x, z, 1)) o.put(x, o.ground(x, z) + 1, z, kit[k]);
        }
    }
}
