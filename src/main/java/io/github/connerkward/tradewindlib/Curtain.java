// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Builds a {@link CurtainPlan} round a standing town, and the gates of its walls. Every gate looks like a gate from afar: a timber-framed gatehouse with a roof
 * over a stone arch in a stone wall, a log frame with lanterns in a palisade. One material per part, those the biome's village houses are built of
 * (tradewind/infra_vernacular.json, MM-D474); no mixes.
 */
final class Curtain {
    private Curtain() {}

    /** What the parts are made of. {@code timber} false = the biome's houses use no wood (desert): the frame is stone too. */
    record Mat(Block stone, Block stoneStairs, Block stoneSlab, Block log, Block planks, Block roofStairs, Block roofSlab, Block fence, boolean timber) {
        /** The mason's better stone for arches and corbels: bricks of the wall's own stone; the wall's stone itself where there is no such pair. */
        Block dressed() { return stone == Blocks.COBBLESTONE || stone == Blocks.MOSSY_COBBLESTONE ? Blocks.STONE_BRICKS : stone; }
        Block dressedStairs() { return dressed() == stone ? stoneStairs : Blocks.STONE_BRICK_STAIRS; }

        static Mat of(String structure) {
            String s = structure.substring(structure.indexOf(':') + 1);
            JsonObject biomes = null;
            try (var in = Curtain.class.getResourceAsStream("/tradewind/infra_vernacular.json")) {
                biomes = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("biomes");
            } catch (java.io.IOException | RuntimeException e) { TradewindLib.LOGGER.warn("village wall: infra_vernacular.json unreadable: {}", e.toString()); }
            JsonObject roles = null;
            if (biomes != null) {
                String key = "plains";
                for (String k : biomes.keySet()) if (s.contains(k) || k.equals("snowy") && s.contains("snow")) key = k;
                roles = biomes.getAsJsonObject(key).getAsJsonObject("roles");
            }
            Block stone = role(roles, "foundation", "block", Blocks.COBBLESTONE);
            if (stone.defaultBlockState().is(BlockTags.LOGS) || stone.defaultBlockState().is(BlockTags.PLANKS)) return wood(roles, Blocks.COBBLESTONE, Blocks.COBBLESTONE_STAIRS, Blocks.COBBLESTONE_SLAB); // houses on wooden footings: a wall still needs stone
            return wood(roles, stone, role(roles, "foundation", "stairs", Blocks.COBBLESTONE_STAIRS), role(roles, "foundation", "slab", Blocks.COBBLESTONE_SLAB));
        }

        /** The same with the wood this town's own houses show: their commonest logs, planks and wooden stairs. */
        Mat of(ServerLevel level, List<int[]> houses) {
            if (!timber) return this;
            java.util.Map<Block, Integer> logs = new java.util.HashMap<>(), boards = new java.util.HashMap<>(), roofs = new java.util.HashMap<>();
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (int[] h : houses) for (int x = h[0]; x <= h[2]; x += 2) for (int z = h[1]; z <= h[3]; z++) {
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                for (int y = top; y > top - 10; y--) {
                    BlockState b = level.getBlockState(q.set(x, y, z));
                    if (b.is(BlockTags.LOGS)) logs.merge(b.getBlock(), 1, Integer::sum);
                    else if (b.is(BlockTags.PLANKS)) boards.merge(b.getBlock(), 1, Integer::sum);
                    else if (b.is(BlockTags.WOODEN_STAIRS)) roofs.merge(b.getBlock(), 1, Integer::sum);
                }
            }
            Block l = most(logs, log), p = most(boards, planks), rs = most(roofs, roofStairs);
            return new Mat(stone, stoneStairs, stoneSlab, l, p, rs, kin(rs, "_stairs", "_slab", roofSlab), kin(p, "_planks", "_fence", fence), true);
        }

        private static Block most(java.util.Map<Block, Integer> seen, Block or) {
            return seen.entrySet().stream().filter(e -> e.getValue() >= 20).max(java.util.Comparator.<java.util.Map.Entry<Block, Integer>>comparingInt(java.util.Map.Entry::getValue).thenComparing(e -> BuiltInRegistries.BLOCK.getKey(e.getKey()).toString())).map(java.util.Map.Entry::getKey).orElse(or);
        }

        static Block kin(Block b, String from, String to, Block or) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            Block k = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath().replace(from, to)));
            return k == Blocks.AIR || k == b ? or : k;
        }

        private static Mat wood(JsonObject roles, Block stone, Block stairs, Block slab) {
            Block log = role(roles, "frame", "block", null), planks = role(roles, "trim", "block", null), roof = role(roles, "roof", "stairs", null), roofSlab = role(roles, "roof", "slab", null), fence = role(roles, "frame", "fence", null);
            boolean timber = log != null && log.defaultBlockState().is(BlockTags.LOGS);
            if (!timber) return new Mat(stone, stairs, slab, stone, stone, stairs, slab, null, false);
            return new Mat(stone, stairs, slab, log, planks == null ? Blocks.OAK_PLANKS : planks, roof == null ? stairs : roof, roofSlab == null ? slab : roofSlab, fence == null ? Blocks.OAK_FENCE : fence, true);
        }

        private static Block role(JsonObject roles, String role, String shape, Block or) {
            if (roles == null || !roles.has(role) || !roles.get(role).isJsonObject() || !roles.getAsJsonObject(role).has(shape) || roles.getAsJsonObject(role).get(shape).isJsonNull()) return or;
            Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(roles.getAsJsonObject(role).get(shape).getAsString()));
            return b == Blocks.AIR ? or : b;
        }
    }

    // ---- ground ----

    static boolean soft(BlockState s) { return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.getBlock() instanceof net.minecraft.world.level.block.BushBlock; }

    /** The ground block of a column (trees and plants looked through); MIN_VALUE under water or in a chunk that is not loaded. */
    static int surface(ServerLevel level, int x, int z) { return surface(level, x, z, Integer.MAX_VALUE); }
    private static int surface(ServerLevel level, int x, int z, int top) { return surface(WallSite.of(level), x, z, top); }
    static int surface(WallSite level, int x, int z) { return surface(level, x, z, Integer.MAX_VALUE); }

    /** The same from {@code top} down: before a gate its own overhang is no ground (in the desert it is of the same stone as the land, and was cut away as a hill). */
    private static int surface(WallSite level, int x, int z, int top) {
        if (!level.has(x, z)) return Integer.MIN_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = Math.min(top, level.height(x, z)); y > level.minY(); y--) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (!s.getFluidState().isEmpty()) return Integer.MIN_VALUE;
            if (!soft(s)) return y;
        }
        return Integer.MIN_VALUE;
    }

    static boolean road(BlockState s) { return WallRoads.road(s) || TownWallPiece.natural(s) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MOSSY_COBBLESTONE); }

    private static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    private static void set(WallSite l, int x, int y, int z, BlockState s) { l.set(new BlockPos(x, y, z), s); }
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Stone from y down to firm ground. */
    private static void footing(WallSite l, int x, int y, int z, Block stone) {
        for (int n = 0; n < 24; n++, y--) { if (!soft(l.getBlockState(new BlockPos(x, y, z)))) return; set(l, x, y, z, stone.defaultBlockState()); }
    }

    private static void footing(ServerLevel l, int x, int y, int z, Block stone) { footing(WallSite.of(l), x, y, z, stone); }

    static Direction dir(int dx, int dz) { return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH; }

    /** A finished world, for {@link TownGate}. */
    static TownGate.Land land(ServerLevel level) {
        TownGate.Land site = land(WallSite.of(level));
        return new TownGate.Land() {
            @Override public BlockState get(int x, int y, int z) { return site.get(x, y, z); }
            @Override public void set(int x, int y, int z, BlockState s) { site.set(x, y, z, s); }
            @Override public int surface(int x, int z, int top) { return site.surface(x, z, top); }
            @Override public void join(int x, int y, int z) { BlockPos p = new BlockPos(x, y, z); level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), 2); }
        };
    }

    /** Any site of a wall. Nothing is joined there: the caller sees to it. */
    static TownGate.Land land(WallSite level) {
        return new TownGate.Land() {
            @Override public BlockState get(int x, int y, int z) { return level.getBlockState(new BlockPos(x, y, z)); }
            @Override public void set(int x, int y, int z, BlockState s) { Curtain.set(level, x, y, z, s); }
            @Override public int surface(int x, int z, int top) { return Curtain.surface(level, x, z, top); }
            @Override public void join(int x, int y, int z) {}
        };
    }

    // ---- the wall ----

    static void build(ServerLevel level, CurtainPlan p, Mat m) { build(WallSite.of(level), p, m, (cx, F, cz, nx, nz) -> TownGate.gatehouse(land(level), cx, F, cz, nx, nz, m, TownGate.look(m), 0, F + CurtainPlan.GATE_WALK)); }

    /** The same on any site; {@code house} builds the gatehouses. Null: no gate is built, its opening stays bare, for the wall of a razed village. */
    static void build(WallSite level, CurtainPlan p, Mat m, WallSite.Gatehouse house) {
        int n = p.cells.size();
        for (int i = 0; i < n; i++) {
            if (p.open[i]) continue;
            CurtainPlan.Cell c = p.cells.get(i);
            int T = p.top[i], up = p.top[(i + 1) % n], down = p.top[Math.floorMod(i - 1, n)];
            for (int d = 0; d < 3; d++) {
                int x = c.x() - c.nx() * d, z = c.z() - c.nz() * d;
                for (int y = T + 4; y > T; y--) if (soft(level.getBlockState(new BlockPos(x, y, z)))) set(level, x, y, z, AIR);
                for (int y = T; y >= T - 5; y--) set(level, x, y, z, m.stone().defaultBlockState());
                footing(level, x, T - 6, z, m.stone());
                if (d == 0) { // the parapet, a merlon on every other block
                    set(level, x, T + 1, z, m.stone().defaultBlockState());
                    if (i % 2 == 0) set(level, x, T + 2, z, m.stone().defaultBlockState());
                } else if (up == T + 1 && !p.open[(i + 1) % n]) set(level, x, T + 1, z, m.stoneStairs().defaultBlockState().setValue(StairBlock.FACING, dir(c.ax(), c.az())));
                else if (down == T + 1 && !p.open[Math.floorMod(i - 1, n)]) set(level, x, T + 1, z, m.stoneStairs().defaultBlockState().setValue(StairBlock.FACING, dir(-c.ax(), -c.az())));
            }
            if (c.corner()) for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) { // the inside of a corner, where the two runs meet
                CurtainPlan.Cell q = p.cells.get(Math.floorMod(i - 1, n));
                int x = c.x() - c.nx() * a - q.nx() * b, z = c.z() - c.nz() * a - q.nz() * b;
                for (int y = T; y >= T - 5; y--) set(level, x, y, z, m.stone().defaultBlockState());
                footing(level, x, T - 6, z, m.stone());
            }
        }
        for (int t : p.towers) tower(level, p, t, m, t == p.watch);
        if (house != null) for (CurtainPlan.Gate g : p.gates) {
            CurtainPlan.Cell c = p.cells.get(g.at());
            if (g.house()) house.build(c.x() - c.nx(), p.ground[g.at()], c.z() - c.nz(), c.nx(), c.nz());
            else arch(level, c.x() - c.nx(), p.ground[g.at()], c.z() - c.nz(), c.nx(), c.nz(), m);
        }
    }

    /** Where one goes through the ruined wall: the ground at each cell of a gate, five wide where a gatehouse stood and three at an arch; MIN_VALUE everywhere else. */
    static int[] ways(CurtainPlan p) {
        int n = p.cells.size();
        int[] way = new int[n];
        java.util.Arrays.fill(way, Integer.MIN_VALUE);
        for (CurtainPlan.Gate g : p.gates) for (int r = g.house() ? 2 : 1, k = -r; k <= r; k++) way[Math.floorMod(g.at() + k, n)] = p.ground[g.at()];
        return way;
    }

    /**
     * What a raze leaves of this wall: for every column of it {x, z, lowest block that may go, highest block as built, blocks kept from the lowest up}. Below the lowest the
     * masonry holds up the hillside and stays. {@code share}: the part of the wall's height kept at each cell ({@link WallRuin#shares}). Pure.
     */
    static java.util.Collection<int[]> left(CurtainPlan p, double[] share, long seed) {
        java.util.Map<Long, int[]> cols = new java.util.LinkedHashMap<>();
        int n = p.cells.size();
        int[] way = ways(p);
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < n; i++) { // the insides of corners first: the wall itself goes over them
            CurtainPlan.Cell c = p.cells.get(i), q = p.cells.get(Math.floorMod(i - 1, n));
            if (p.open[i] || pass == 0 && !c.corner()) continue;
            for (int a = 0; a < 3; a++) for (int b = 0; b < (pass == 0 ? 3 : 1); b++) {
                int x = c.x() - c.nx() * a - q.nx() * b, z = c.z() - c.nz() * a - q.nz() * b, low = way[i] == Integer.MIN_VALUE ? p.top[i] - 5 : Math.min(p.top[i] - 5, way[i] + 1);
                cols.put(net.minecraft.world.level.ChunkPos.asLong(x, z), new int[] {x, z, low, p.top[i] + 2, way[i] == Integer.MIN_VALUE ? WallRuin.kept(seed, x, z, share[i], 8) : 0});
            }
        }
        for (int t : p.towers) {
            CurtainPlan.Cell c = p.cells.get(t), before = p.cells.get(Math.floorMod(t - 1, n));
            boolean watch = t == p.watch;
            int R = watch ? CurtainPlan.STRONG : CurtainPlan.TOWER, cx = p.middle(t)[0], cz = p.middle(t)[1];
            int up = p.walk(t, c.ax(), c.az(), R), down = p.walk(t, -before.ax(), -before.az(), R);
            if (up == Integer.MIN_VALUE) up = down == Integer.MIN_VALUE ? p.top[t] : down;
            if (down == Integer.MIN_VALUE) down = up;
            int floor = Math.min(up, down), low = floor - 5, high = Math.max(up, down) + (watch ? 10 : 6);
            double part = WallRuin.tower(seed, cx, cz);
            for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
                if (!round(a, b, R)) continue;
                int kept = WallRuin.kept(seed, cx + a, cz + b, part, high - low + 1);
                boolean door = a == c.ax() * R && b == c.az() * R || a == -before.ax() * R && b == -before.az() * R;
                if (!rim(a, b, R) || door) kept = Math.min(kept, 6);          // the rooms stand open: no floor or lintel is left hanging
                else if (a == 0 || b == 0) kept = Math.min(kept, Math.max(up, down) + 2 - low);   // nor a stone over an arrow slit
                cols.put(net.minecraft.world.level.ChunkPos.asLong(cx + a, cz + b), new int[] {cx + a, cz + b, low, high, kept});
            }
        }
        return cols.values();
    }

    /** The lowest rung is left out: a player hops on, but a strolling villager no longer walks into the ladder, climbs it and is stuck on the wall (mobs cannot go down one). */
    static final int LADDER_FROM = 2;

    /** Is (a, b) in a round of this radius? */
    private static boolean round(int a, int b, int r) { return r >= 0 && a * a + b * b <= r * r + r * 0.6; }
    private static boolean rim(int a, int b, int r) { return round(a, b, r) && !(round(a + 1, b, r) && round(a - 1, b, r) && round(a, b + 1, r) && round(a, b - 1, r)); }

    /**
     * A round tower. The wall walk goes through a room in it; where the walk is higher on one side a ladder joins the two floors, and another goes up to the battlements. The
     * strongest is wider, a storey higher and roofed. A ladder on the town side of the wall beside it leads up to the walk.
     */
    private static void tower(WallSite level, CurtainPlan p, int t, Mat m, boolean watch) {
        int n = p.cells.size(), R = watch ? CurtainPlan.STRONG : CurtainPlan.TOWER;
        CurtainPlan.Cell c = p.cells.get(t), before = p.cells.get(Math.floorMod(t - 1, n));
        int[] at = p.middle(t);
        int cx = at[0], cz = at[1], ux = c.ax(), uz = c.az(), vx = -before.ax(), vz = -before.az();
        int up = p.walk(t, ux, uz, R), down = p.walk(t, vx, vz, R);
        boolean doorU = up != Integer.MIN_VALUE, doorV = down != Integer.MIN_VALUE;
        if (!doorU) up = doorV ? down : p.top[t];
        if (!doorV) down = up;
        if (down > up) { int k = ux; ux = vx; vx = k; k = uz; uz = vz; vz = k; k = up; up = down; down = k; boolean d = doorU; doorU = doorV; doorV = d; } // u: the higher side
        int sx = c.corner() ? -vx : c.nx(), sz = c.corner() ? -vz : c.nz();   // a wall with no door in it
        int deck = up + (watch ? 8 : 4);
        BlockState stone = m.stone().defaultBlockState();
        for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
            if (!round(a, b, R)) continue;
            int x = cx + a, z = cz + b;
            boolean rim = rim(a, b, R), ledge = a * ux + b * uz >= 1;
            for (int y = deck + 7; y > deck; y--) if (soft(level.getBlockState(new BlockPos(x, y, z)))) set(level, x, y, z, AIR);
            for (int y = down - 5; y <= deck; y++) set(level, x, y, z, rim && y == deck - 1 ? m.dressed().defaultBlockState() : rim || y <= (ledge ? up : down) || y == deck || y == up + 4 ? stone : AIR);
            footing(level, x, down - 6, z, m.stone());
            if (rim) { set(level, x, deck + 1, z, stone); if (!(watch && m.timber()) && ((a + b) & 1) == 0) set(level, x, deck + 2, z, stone); }
        }
        // three high: the walk outside may be a stair
        if (doorU) for (int y = up + 1; y <= up + 3; y++) set(level, cx + ux * R, y, cz + uz * R, AIR);
        if (doorV) for (int y = down + 1; y <= down + 3; y++) set(level, cx + vx * R, y, cz + vz * R, AIR);
        for (int y = down + LADDER_FROM; y <= up; y++) set(level, cx, y, cz, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, dir(-ux, -uz)));
        for (int y = up + LADDER_FROM; y <= deck; y++) set(level, cx + ux + sx * (R - 1), y, cz + uz + sz * (R - 1), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, dir(-sx, -sz)));
        for (int y = up + 2; y < deck; y += 4) for (int h = 0; h < 2; h++) set(level, cx + sx * R, y + h, cz + sz * R, AIR); // arrow slits
        for (int y = up + 3; y < deck; y += 4) set(level, cx - sx, y, cz - sz, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        set(level, cx, deck + 1, cz, Blocks.LANTERN.defaultBlockState());
        if (watch && m.timber()) cone(level, cx, deck, cz, R, m);
        for (int k = R + 2; k <= R + 6; k++) for (int s = -1; s <= 1; s += 2) { // the ladder: on the wall's inner face
            int i = Math.floorMod(t + s * k, n);
            CurtainPlan.Cell w = p.cells.get(i);
            if (p.open[i] || p.road[i] || w.nx() != c.nx() || w.nz() != c.nz() || p.fromCorner(i) < 3) continue;
            int x = w.x() - w.nx() * 3, z = w.z() - w.nz() * 3, g = surface(level, x, z);
            if (!level.has(x, z) || level.getBlockState(new BlockPos(x, p.top[i], z)).is(Blocks.LADDER)) return; // another pass builds it, or has
            if (g == Integer.MIN_VALUE || g >= p.top[i]) continue;
            for (int y = g + LADDER_FROM; y <= p.top[i]; y++) set(level, x, y, z, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, dir(-w.nx(), -w.nz())));
            return;
        }
    }

    /** The strongest tower's roof: posts on the parapet, and a round roof that rises more than it runs. */
    private static void cone(WallSite level, int cx, int deck, int cz, int R, Mat m) {
        for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) if (rim(a, b, R) && (Math.abs(a) == Math.abs(b) || a == 0 || b == 0)) for (int y = 2; y <= 3; y++) set(level, cx + a, deck + y, cz + b, m.log().defaultBlockState());
        for (int r = R + 1, y = deck + 4; r >= 0; r--, y++) {
            for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
                if (!round(a, b, r) || round(a, b, r - 1)) continue;
                set(level, cx + a, y, cz + b, r == 0 ? m.roofSlab().defaultBlockState() : m.roofStairs().defaultBlockState().setValue(StairBlock.FACING, Math.abs(a) >= Math.abs(b) ? dir(-a, 0) : dir(0, -b)));
            }
            if (r > 1 && r % 2 == 0) { y++; for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) if (rim(a, b, r - 1)) set(level, cx + a, y, cz + b, m.planks().defaultBlockState()); }
        }
    }

    // ---- gates ----

    /** Lays the road through a gate: the blocks of the street where it has them, else a path. */
    private static void floor(ServerLevel level, int x, int F, int z) { floor(WallSite.of(level), x, F, z); }
    private static void floor(WallSite level, int x, int F, int z) {
        BlockState g = level.getBlockState(new BlockPos(x, F, z));
        if (!WallRoads.road(g)) set(level, x, F, z, Blocks.DIRT_PATH.defaultBlockState());
        for (int y = F - 1, n = 0; n < 6 && soft(level.getBlockState(new BlockPos(x, y, z))); n++, y--) set(level, x, y, z, Blocks.DIRT.defaultBlockState());
    }

    static BlockState axis(Block b, Direction.Axis a) { BlockState s = b.defaultBlockState(); return s.hasProperty(RotatedPillarBlock.AXIS) ? s.setValue(RotatedPillarBlock.AXIS, a) : s; }
    private static void joinBars(ServerLevel level, BlockPos p) { BlockState s = level.getBlockState(p); if (s.is(Blocks.IRON_BARS) || s.is(Blocks.GLASS_PANE)) level.setBlock(p, Block.updateFromNeighbourShapes(s, level, p), 2); }

    /** A plain arch, three wide and four high, where the ground is too steep for a gatehouse: a stone frame a block proud of the wall, a lantern over it. */
    static void arch(ServerLevel level, int cx, int F, int cz, int nx, int nz, Mat m) { arch(WallSite.of(level), cx, F, cz, nx, nz, m); }
    static void arch(WallSite level, int cx, int F, int cz, int nx, int nz, Mat m) {
        for (int k = -2; k <= 2; k++) for (int d = -2; d <= 2; d++) {
            int x = cx - nz * k + nx * d, z = cz + nx * k + nz * d;
            if (Math.abs(k) == 2) { if (Math.abs(d) == 2) { for (int y = F + 1; y <= F + 5; y++) set(level, x, y, z, m.log().defaultBlockState()); footing(level, x, F, z, m.stone()); } continue; }
            for (int y = F + 1; y <= F + 4; y++) set(level, x, y, z, AIR);
            if (Math.abs(d) == 2) set(level, x, F + 5, z, axis(m.log(), nz != 0 ? Direction.Axis.X : Direction.Axis.Z));
            floor(level, x, F, z);
        }
        for (int s = -2; s <= 2; s += 4) set(level, cx + nx * s, F + 4, cz + nz * s, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        TownGate.approach(land(level), cx, F, cz, nx, nz, 3, 1);
    }

    /** The gate of a palisade: two tall posts and a beam over the road, a lantern hanging either side. */
    static void timberGate(ServerLevel level, int cx, int F, int cz, int nx, int nz, Mat m) {
        for (int k = -3; k <= 3; k++) {
            int x = cx - nz * k, z = cz + nx * k;
            if (Math.abs(k) == 3) { for (int y = F + 1; y <= F + 7; y++) set(level, x, y, z, m.log().defaultBlockState()); footing(level, x, F, z, m.log()); set(level, x, F + 8, z, m.roofSlab().defaultBlockState()); continue; }
            for (int y = F + 1; y <= F + 5; y++) set(level, x, y, z, AIR);
            set(level, x, F + 6, z, axis(m.log(), nz != 0 ? Direction.Axis.X : Direction.Axis.Z));
            if (Math.abs(k) <= 1) floor(level, x, F, z);
        }
        for (int k = -2; k <= 2; k += 4) set(level, cx - nz * k, F + 5, cz + nx * k, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        TownGate.approach(land(level), cx, F, cz, nx, nz, 1, 1);
    }

    /** Takes this column of a palisade gate's frame away: a beam along the line with nothing but a lantern under it, or a post of six logs or more under a slab. A house's column is neither. True when it took something. */
    static boolean removeFrame(ServerLevel level, int x, int z, Direction.Axis along) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, top = y;
        if (level.getBlockState(new BlockPos(x, y, z)).is(BlockTags.WOODEN_SLABS)) y--;
        BlockState s = level.getBlockState(new BlockPos(x, y, z));
        if (!s.is(BlockTags.LOGS) || !s.hasProperty(RotatedPillarBlock.AXIS)) return false;
        if (s.getValue(RotatedPillarBlock.AXIS) == along) {
            boolean lantern = level.getBlockState(new BlockPos(x, y - 1, z)).is(Blocks.LANTERN);
            for (int k = lantern ? 2 : 1; k <= 4; k++) if (!level.getBlockState(new BlockPos(x, y - k, z)).isAir()) return false;
            if (lantern) set(level, x, y - 1, z, AIR);
            set(level, x, y, z, AIR);
            return true;
        }
        int n = 0;
        while (n < 24 && level.getBlockState(new BlockPos(x, y - n, z)).is(BlockTags.LOGS)) n++;
        if (n < 6 || top == y || !road(level.getBlockState(new BlockPos(x, y - n, z)))) return false;
        for (int k = top; k > y - n; k--) set(level, x, k, z, AIR);
        return true;
    }

    /** Takes a palisade gate's frame down again (posts, beam, lanterns, caps on the seven columns of its line). */
    static void removePalisadeGate(ServerLevel level, int x, int z, int nx, int nz) {
        for (int k = -3; k <= 3; k++) {
            int cx = x - nz * k, cz = z + nx * k;
            if (level.getChunkSource().getChunkNow(cx >> 4, cz >> 4) == null) continue;
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, cx, cz), n = 0; n < 14; n++, y--) {
                BlockState s = level.getBlockState(q.set(cx, y, cz));
                if (s.isAir()) continue;
                if (!s.is(BlockTags.LOGS) && !s.is(Blocks.LANTERN) && !s.is(BlockTags.WOODEN_SLABS)) break;
                level.setBlock(q, AIR, 2);
            }
        }
    }

    /**
     * Closes a rectangular palisade: a framed gate where a road (or a planned gate, {@code planned} as {@link WallRing#gateRuns} gives them) goes through a hole in it, posts in
     * every other hole. Water, buildings and chunks that are not loaded are left alone. Returns the gates built.
     */
    static int finishPalisade(ServerLevel level, int[] ring, List<int[]> planned, Mat m) {
        int made = 0;
        BlockState log = m.log().defaultBlockState(), cap = (m.fence() == null ? Blocks.OAK_FENCE : m.fence()).defaultBlockState();
        for (int side = 0; side < 4; side++) {
            boolean alongX = side < 2;
            int len = alongX ? ring[2] : ring[3], nx = alongX ? 0 : side == 2 ? -1 : 1, nz = alongX ? side == 0 ? -1 : 1 : 0;
            int lx = ring[0] + (side == 3 ? ring[2] : 0), lz = ring[1] + (side == 1 ? ring[3] : 0);
            boolean[] hole = new boolean[len + 1], road = new boolean[len + 1];
            for (int t = 1; t < len; t++) {
                int x = lx + (alongX ? t : 0), z = lz + (alongX ? 0 : t), y = surface(level, x, z);
                if (y == Integer.MIN_VALUE) continue;
                BlockState top = level.getBlockState(new BlockPos(x, y, z));
                if (top.is(BlockTags.FENCES) && level.getBlockState(new BlockPos(x, y - 1, z)).is(BlockTags.LOGS)) { log = level.getBlockState(new BlockPos(x, y - 1, z)); cap = top.getBlock().defaultBlockState(); continue; }
                hole[t] = WallRoads.road(top) || TownWallPiece.natural(top) || top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.PODZOL) || top.is(Blocks.COBBLESTONE) || top.is(Blocks.MOSSY_COBBLESTONE);
                for (int d = -1; d <= 1 && hole[t]; d++) {
                    int s = surface(level, x + nx * d, z + nz * d);
                    road[t] |= s != Integer.MIN_VALUE && WallRoads.road(level.getBlockState(new BlockPos(x + nx * d, s, z + nz * d)));
                }
            }
            for (int[] g : planned) if (g[2] == nx && g[3] == nz) { int t = alongX ? g[0] : g[1]; if (t > 0 && t < len) hole[t] = road[t] = true; }
            for (int t = 1; t < len; t++) {
                if (!road[t]) continue;
                int last = t;
                for (int k = t + 1; k <= Math.min(len - 1, t + 6); k++) if (road[k]) last = k;
                int mid = Math.max(4, Math.min(len - 4, (t + last) / 2)), x = lx + (alongX ? mid : 0), z = lz + (alongX ? 0 : mid);
                for (int k = -3; k <= 3; k++) removePost(level, x + (alongX ? k : 0), z + (alongX ? 0 : k));
                if (palisadeGate(level, x, z, nx, nz, m, true)) { made++; for (int k = Math.max(1, mid - 3); k <= Math.min(len - 1, mid + 3); k++) hole[k] = false; }
                t = Math.max(last, mid + 3);
            }
            for (int t = 1; t < len; t++) {
                int x = lx + (alongX ? t : 0), z = lz + (alongX ? 0 : t), y = hole[t] ? surface(level, x, z) : Integer.MIN_VALUE;
                if (y != Integer.MIN_VALUE) for (int k = 1; k <= 4; k++) set(level, x, y + k, z, k == 4 ? cap : log);
            }
        }
        return made;
    }

    /** Takes one post of a palisade away: a fence on logs. */
    private static void removePost(ServerLevel level, int x, int z) {
        int y = surface(level, x, z);
        if (y == Integer.MIN_VALUE || !level.getBlockState(new BlockPos(x, y, z)).is(BlockTags.FENCES)) return;
        set(level, x, y, z, AIR);
        for (int k = 1; k <= 3 && level.getBlockState(new BlockPos(x, y - k, z)).is(BlockTags.LOGS); k++) set(level, x, y - k, z, AIR);
    }

    /** Does a palisade gate's beam run within eight blocks along this line? */
    private static boolean beamNear(ServerLevel level, int x, int F, int z, int nx, int nz) {
        for (int k = -8; k <= 8; k++) for (int y = F + 2; y <= F + 10; y++) {
            BlockState s = level.getBlockState(new BlockPos(x - nz * k, y, z + nx * k));
            if (s.is(BlockTags.LOGS) && s.hasProperty(RotatedPillarBlock.AXIS) && s.getValue(RotatedPillarBlock.AXIS) == (nz != 0 ? Direction.Axis.X : Direction.Axis.Z)) return true;
        }
        return false;
    }

    /** A palisade gate on the line at (x, z) when the ground allows and none stands there; {@code gap}: the line is known to be open here, so no road need show and it stands on the line's own ground, however steep. */
    static boolean palisadeGate(ServerLevel level, int x, int z, int nx, int nz, Mat m, boolean gap) {
        int in = surface(level, x - nx * 2, z - nz * 2), out = surface(level, x + nx * 2, z + nz * 2);
        if (gap) in = out = surface(level, x, z);
        if (in == Integer.MIN_VALUE || out == Integer.MIN_VALUE || Math.abs(in - out) > 3 || !gap && !road(level.getBlockState(new BlockPos(x - nx * 2, in, z - nz * 2)))) return false;
        if (beamNear(level, x, (in + out) / 2, z, nx, nz)) return false;
        timberGate(level, x, (in + out) / 2, z, nx, nz, m);
        return true;
    }

    /**
     * Gives every street that meets a standing wall its gate. The wall is found along the street's own line, so it may have any outline. A crossing that is open already
     * is left alone, except that a palisade's bare gap gets its frame. Returns the gates built.
     */
    static int openStreets(ServerLevel level, int[] ring, List<int[]> streets, Mat m) {
        int made = 0;
        boolean palisade = ring[4] == 1;
        for (int[] s : streets) {
            boolean ax = s[2] - s[0] > s[3] - s[1];
            int line = ax ? (s[1] + s[3]) / 2 : (s[0] + s[2]) / 2, from = (ax ? s[0] : s[1]) - 2, to = (ax ? s[2] : s[3]) + 2;
            if (palisade) {
                for (int side = 0; side < 2; side++) {
                    int w = ax ? ring[0] + (side == 0 ? 0 : ring[2]) : ring[1] + (side == 0 ? 0 : ring[3]), lo = ax ? ring[1] : ring[0], hi = lo + (ax ? ring[3] : ring[2]);
                    if (w < from + 1 || w > to - 1 || line < lo + 5 || line > hi - 5) continue;
                    int x = ax ? w : line, z = ax ? line : w, nx = ax ? (side == 0 ? -1 : 1) : 0, nz = ax ? 0 : side == 0 ? -1 : 1;
                    if (!palisadeGate(level, x, z, nx, nz, m, false)) continue;
                    made++;
                }
                continue;
            }
            int start = Integer.MIN_VALUE, before = Integer.MIN_VALUE;
            for (int a = from; a <= to; a++) {
                int x = ax ? a : line, z = ax ? line : a, y = surface(level, x, z);
                if (y == Integer.MIN_VALUE) { start = before = Integer.MIN_VALUE; continue; }
                boolean wall = before != Integer.MIN_VALUE && y >= before + 4 && !road(level.getBlockState(new BlockPos(x, y, z))) || before != Integer.MIN_VALUE && y >= before + 4 && m.stone() == level.getBlockState(new BlockPos(x, y, z)).getBlock();
                if (wall) { if (start == Integer.MIN_VALUE) start = a; continue; }
                if (start != Integer.MIN_VALUE && a - start <= 4 && Math.abs(y - before) <= 3) {
                    int mid = (start + a - 1) / 2, F = before, cx = ax ? mid : line, cz = ax ? line : mid, centre = ax ? ring[0] + ring[2] / 2 : ring[1] + ring[3] / 2, out = mid >= centre ? 1 : -1;
                    int nx = ax ? out : 0, nz = ax ? 0 : out, lo = F, hi = F;
                    if (soft(level.getBlockState(new BlockPos(cx, F + 1, cz))) && soft(level.getBlockState(new BlockPos(cx, F + 2, cz))) || !level.getBlockState(new BlockPos(cx, F + 1, cz)).is(m.stone())) { start = Integer.MIN_VALUE; before = y; continue; } // open already, or not our wall
                    for (int k = -9; k <= 9; k += 3) for (int d = -5; d <= 5; d += 10) { int g = surface(level, cx - nz * k + nx * d, cz + nx * k + nz * d); if (g == Integer.MIN_VALUE) g = F + 99; lo = Math.min(lo, g); hi = Math.max(hi, g); }
                    if (CurtainPlan.gateFits(F, lo, hi)) TownGate.gatehouse(land(level), cx, F, cz, nx, nz, m, TownGate.look(m), 0, F + CurtainPlan.GATE_WALK); else arch(level, cx, F, cz, nx, nz, m);
                    made++;
                }
                start = Integer.MIN_VALUE; before = y;
            }
        }
        return made;
    }

    /**
     * Lets country roads through a standing wall: the road keeps its line, its width and its ground, and gets a gate of its own ({@link #roadGate}); where there is no room for
     * its towers the wall over it becomes the lintel of an opening five high, on a beam.
     * A palisade loses its posts there and gets two tall ones and a beam. {@code roads}: middle lines, a point {x, z} for every block, in order. What is open is left alone,
     * so it may be asked again whenever a road has come. Returns the openings made.
     */
    static int openRoads(ServerLevel level, int[] ring, List<int[]> roads, Mat m) {
        int x0 = ring[0] - 6, z0 = ring[1] - 6, x1 = ring[0] + ring[2] + 6, z1 = ring[1] + ring[3] + 6, made = 0;
        if (ring[4] == 1) return openPalisade(level, ring, roads, m);
        int[] last = null, from = null;
        int F = Integer.MIN_VALUE, start = -1;
        for (int i = 0; i < roads.size(); i++) {
            int[] p = roads.get(i);
            if (last != null && Math.max(Math.abs(p[0] - last[0]), Math.abs(p[1] - last[1])) > 2) { F = Integer.MIN_VALUE; start = -1; } // another road
            last = p;
            int y = p[0] < x0 || p[0] > x1 || p[1] < z0 || p[1] > z1 ? Integer.MIN_VALUE : surface(level, p[0], p[1]);
            if (y == Integer.MIN_VALUE) { F = Integer.MIN_VALUE; start = -1; continue; }
            if (F != Integer.MIN_VALUE && y >= F + 4) { if (start < 0) start = i; continue; }
            if (start >= 0 && i - start <= 12 && Math.abs(y - F) <= 3) {
                int[] mid = roads.get((start + i - 1) / 2);
                int floor = Math.max(F, y);
                if (level.getBlockState(new BlockPos(mid[0], floor + 2, mid[1])).is(m.stone())) {
                    if (!roadGate(level, roads.subList(Math.max(0, start - 12), Math.min(roads.size(), i + 12)), mid, floor, ring, m)) carve(level, roads.subList(Math.max(0, start - 4), Math.min(roads.size(), i + 4)), floor, m);
                    made++;
                }
            }
            start = -1; F = y;
        }
        return made;
    }

    /** Widest opening a road's gate spans. */
    private static final int GATE_SPAN = 16;

    /**
     * The gate of a country road, square to the wall whatever the road's slant: a stepped arch as wide as the road needs, a raised portcullis behind it, a corbelled gallery with
     * battlements over it, and a pair of like towers hard against its sides, each with a room the wall walk goes through and a steep roof. Paved between its sides where the road
     * leaves ground bare. False, and nothing touched, where the wall is too low or something else stands in the towers' place.
     */
    private static boolean roadGate(ServerLevel level, List<int[]> way, int[] mid, int F, int[] ring, Mat m) {
        java.util.function.BiPredicate<Integer, Integer> wall = (x, z) -> level.getBlockState(new BlockPos(x, F + 2, z)).is(m.stone());
        int[] len = new int[4], dx = {1, -1, 0, 0}, dz = {0, 0, 1, -1};
        for (int q = 0; q < 4; q++) while (len[q] < 14 && wall.test(mid[0] + dx[q] * (len[q] + 1), mid[1] + dz[q] * (len[q] + 1))) len[q]++;
        boolean ax = len[0] + len[1] > len[2] + len[3];                // the wall runs along x
        int thick = ax ? len[2] + len[3] : len[0] + len[1];
        if (thick != 2) return false;
        int cx = ax ? mid[0] : mid[0] + (len[0] - len[1]) / 2, cz = ax ? mid[1] + (len[2] - len[3]) / 2 : mid[1]; // the middle of its thickness
        int out = ax ? (cz >= ring[1] + ring[3] / 2 ? 1 : -1) : cx >= ring[0] + ring[2] / 2 ? 1 : -1;
        TownGate.Frame f = new TownGate.Frame(land(level), cx, cz, ax ? 0 : out, ax ? out : 0);
        int a = 99, b = -99;
        for (int k = -14; k <= 14; k++) for (int d = -2; d <= 2; d++) if (CurtainPlan.onRoad(f.x(k, d), f.z(k, d), way)) { a = Math.min(a, k); b = Math.max(b, k); }
        int w = b - a + 1;
        if (w < 5 || w > GATE_SPAN) return false;
        int T = F + 2;
        while (T < F + 14 && f.at(0, 0, T + 1).is(m.stone())) T++;
        if (T < F + 6 || T > F + 11) return false;
        for (int k = a - 5; k <= b + 5; k++) for (int d = -2; d <= 2; d++) {
            BlockState s = f.at(k, d, F + 2);
            boolean stone = s.is(m.stone());
            if (Math.abs(d) < 2 ? !stone : !stone && !soft(s) && !s.is(Blocks.LADDER)) return false;
            if (Math.abs(d) == 2 && surface(level, f.x(k, d), f.z(k, d)) == Integer.MIN_VALUE) return false;
        }
        BlockState stone = m.stone().defaultBlockState(), dressed = m.dressed().defaultBlockState();
        for (int s = -1; s <= 1; s += 2) gateTower(f, (s < 0 ? a : b) + 3 * s, T, m);
        int crown = Math.min(T - 1, F + 7), step = w >= 10 ? 2 : 1;       // the arch: open up to the crown, a block lower at each step towards the sides
        for (int d = -2; d <= 2; d++) {
            int road = Integer.MIN_VALUE;                                  // the road's own height in this row; a road that climbs keeps its slope
            for (int k = a; k <= b; k++) for (int y = F, n = 0; n < 5; n++, y--) if (WallRoads.road(f.at(k, d, y))) { road = Math.max(road, y); break; }
            for (int k = a; k <= b; k++) {
                int x = f.x(k, d), z = f.z(k, d), side = Math.min(k - a, b - k), open = crown - (side < step ? 2 : side < 2 * step ? 1 : 0), g = road == Integer.MIN_VALUE ? F : road;
                for (int y = F, n = 0; n < 5; n++, y--) if (WallRoads.road(f.at(k, d, y))) { g = y; break; }
                if (!WallRoads.road(f.at(k, d, g))) { f.put(k, d, g, stone); footing(level, x, g - 1, z, m.stone()); }
                if (Math.abs(d) == 2) { for (int y = g + 1; y <= T; y++) if (!f.at(k, d, y).isAir()) f.put(k, d, y, AIR); continue; }
                for (int y = g + 1; y <= open; y++) f.put(k, d, y, AIR);
                for (int y = open + 1; y <= T; y++) f.put(k, d, y, d != 0 && y <= crown + 1 ? dressed : stone);
                boolean last = side == step - 1 || side == 2 * step - 1;
                if (last && 2 * side + 1 < w && d != 0) f.put(k, d, open + 1, f.stair(m.dressedStairs(), k - a < b - k ? -1 : 1, 0, true)); // an upturned stair rounds each step off
            }
        }
        for (int k = a; k <= b; k++) for (int y = crown - 1; y <= crown; y++) if (f.at(k, 0, y).isAir()) f.put(k, 0, y, Blocks.IRON_BARS.defaultBlockState()); // the portcullis, drawn up behind the arch
        for (int k = a; k <= b; k++) for (int y = crown - 1; y <= crown; y++) joinBars(level, new BlockPos(f.x(k, 0), y, f.z(k, 0)));
        for (int k = a; k <= b; k++) {                                     // the gallery over it, a block proud of the wall
            for (int d = -1; d <= 1; d++) for (int y = T + 1; y <= T + 4; y++) f.put(k, d, y, AIR);
            f.put(k, 2, T, f.stair(m.dressedStairs(), 0, -1, true));
            f.put(k, 2, T + 1, stone);
            if (Math.min(k - a, b - k) % 2 == 0) f.put(k, 2, T + 2, stone);
            f.put(k, 1, T + 1, m.stoneSlab().defaultBlockState());         // a step to look out from
            f.put(k, -1, T + 1, m.fence() == null ? stone : m.fence().defaultBlockState());
        }
        if (m.fence() != null) for (int k = a; k <= b; k++) { BlockPos p = new BlockPos(f.x(k, -1), T + 1, f.z(k, -1)); level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), 2); }
        for (int s = -1; s <= 1; s += 2) for (int d : new int[] {-3, 3}) { // a lantern on a bracket either side, both faces
            int k = (s < 0 ? a : b) + s;
            if (!soft(f.at(k, d, F + 5)) || !soft(f.at(k, d, F + 4))) continue;
            BlockPos at = new BlockPos(f.x(k, d), F + 5, f.z(k, d));
            f.put(k, d, F + 5, m.fence() == null ? m.stoneSlab().defaultBlockState() : m.fence().defaultBlockState());
            level.setBlock(at, Block.updateFromNeighbourShapes(level.getBlockState(at), level, at), 2);
            f.put(k, d, F + 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
        return true;
    }

    /** One of a road gate's towers, five square, its middle in the wall's: solid up to the wall walk at T, over that a room with slits the walk goes through, corbels and a steep roof. */
    private static void gateTower(TownGate.Frame f, int k0, int T, Mat m) {
        BlockState stone = m.stone().defaultBlockState();
        for (int k = -3; k <= 3; k++) for (int d = -3; d <= 3; d++) for (int y = T + 1; y <= T + 14; y++) if (!f.at(k0 + k, d, y).isAir() && (Math.abs(k) < 3 || soft(f.at(k0 + k, d, y)))) f.put(k0 + k, d, y, AIR);
        for (int k = -2; k <= 2; k++) for (int d = -2; d <= 2; d++) {
            boolean rim = Math.abs(k) == 2 || Math.abs(d) == 2, corner = Math.abs(k) == 2 && Math.abs(d) == 2, door = Math.abs(k) == 2 && d == 0, slit = Math.abs(d) == 2 && k == 0;
            for (int y = T - 5; y <= T; y++) f.put(k0 + k, d, y, corner ? m.dressed().defaultBlockState() : stone);
            TownGate.footing(f.level(), f.x(k0 + k, d), T - 6, f.z(k0 + k, d), m.stone());
            for (int y = T + 1; y <= T + 4; y++) f.put(k0 + k, d, y, y == T + 4 ? stone : !rim || door && y < T + 3 || slit && y > T + 1 && y < T + 4 ? AIR : corner ? m.dressed().defaultBlockState() : stone);
        }
        for (int y : new int[] {T - 3, T - 2}) f.put(k0, 2, y, AIR);      // an arrow slit in the front
        for (int k = -3; k <= 3; k++) for (int d = -3; d <= 3; d++) {
            boolean ek = Math.abs(k) == 3, ed = Math.abs(d) == 3;
            if (ek != ed) f.put(k0 + k, d, T + 4, f.stair(m.dressedStairs(), ek ? -Integer.signum(k) : 0, ek ? 0 : -Integer.signum(d), true));
        }
        f.put(k0, 0, T + 3, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        TownGate.peak(f, k0, 0, T + 5, 3, 3, m);
    }

    /** Cuts the way of a road, its floor at most at F, out of a stone wall. */
    private static void carve(ServerLevel level, List<int[]> way, int F, Mat m) {
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (int[] p : way) { x0 = Math.min(x0, p[0]); z0 = Math.min(z0, p[1]); x1 = Math.max(x1, p[0]); z1 = Math.max(z1, p[1]); }
        java.util.Set<Long> cut = new java.util.HashSet<>();
        for (int x = x0 - 4; x <= x1 + 4; x++) for (int z = z0 - 4; z <= z1 + 4; z++) {
            if (!CurtainPlan.onRoad(x, z, way) || !level.getBlockState(new BlockPos(x, F + 2, z)).is(m.stone())) continue;
            cut.add(BlockPos.asLong(x, 0, z));
            int g = F;
            while (g > F - 4 && level.getBlockState(new BlockPos(x, g, z)).is(m.stone()) && !WallRoads.road(level.getBlockState(new BlockPos(x, g, z)))) g--; // the wall's own footing under a road that drops
            for (int y = g + 1; y <= F + 5; y++) set(level, x, y, z, AIR);
        }
        for (long l : cut) {                                      // the beam it rests on, and its brackets at the sides
            int x = BlockPos.getX(l), z = BlockPos.getZ(l);
            boolean w = cut.contains(BlockPos.asLong(x - 1, 0, z)), e = cut.contains(BlockPos.asLong(x + 1, 0, z)), n = cut.contains(BlockPos.asLong(x, 0, z - 1)), s = cut.contains(BlockPos.asLong(x, 0, z + 1));
            boolean stoneW = level.getBlockState(new BlockPos(x - 1, F + 4, z)).is(m.stone()), stoneE = level.getBlockState(new BlockPos(x + 1, F + 4, z)).is(m.stone());
            boolean stoneN = level.getBlockState(new BlockPos(x, F + 4, z - 1)).is(m.stone()), stoneS = level.getBlockState(new BlockPos(x, F + 4, z + 1)).is(m.stone());
            boolean alongX = Math.abs(way.get(way.size() - 1)[1] - way.get(0)[1]) > Math.abs(way.get(way.size() - 1)[0] - way.get(0)[0]);
            if (soft(level.getBlockState(new BlockPos(x, F + 7, z))) && soft(level.getBlockState(new BlockPos(x, F + 6, z)))) continue; // no wall over it: a merlon's foot
            set(level, x, F + 6, z, axis(m.log(), alongX ? Direction.Axis.X : Direction.Axis.Z));
            Direction to = !w && stoneW ? Direction.WEST : !e && stoneE ? Direction.EAST : !n && stoneN ? Direction.NORTH : !s && stoneS ? Direction.SOUTH : null;
            if (to != null && to.getAxis() == (alongX ? Direction.Axis.X : Direction.Axis.Z)) set(level, x, F + 5, z, m.dressedStairs().defaultBlockState().setValue(StairBlock.FACING, to).setValue(StairBlock.HALF, Half.TOP));
        }
    }

    private static int openPalisade(ServerLevel level, int[] ring, List<int[]> roads, Mat m) {
        int made = 0;
        for (int side = 0; side < 4; side++) {
            boolean ax = side < 2;
            int len = ax ? ring[2] : ring[3], lx = ring[0] + (side == 3 ? ring[2] : 0), lz = ring[1] + (side == 1 ? ring[3] : 0);
            boolean[] on = new boolean[len + 1];
            List<int[]> close = roads.stream().filter(p -> ax ? Math.abs(p[1] - lz) < 5 : Math.abs(p[0] - lx) < 5).toList();
            for (int t = 1; t < len; t++) on[t] = CurtainPlan.onRoad(lx + (ax ? t : 0), lz + (ax ? 0 : t), close);
            for (int[] r : WallRoads.runs(on, 3)) {
                int F = Integer.MIN_VALUE, end = r[0] + r[1] - 1; boolean posts = false, wet = false;
                for (int t = r[0]; t <= end; t++) {
                    int x = lx + (ax ? t : 0), z = lz + (ax ? 0 : t), y = surface(level, x, z);
                    if (y == Integer.MIN_VALUE) { wet = true; break; }
                    BlockState top = level.getBlockState(new BlockPos(x, y, z));
                    posts |= (top.is(BlockTags.FENCES) || top.is(BlockTags.WOODEN_SLABS)) && level.getBlockState(new BlockPos(x, y - 1, z)).is(BlockTags.LOGS); // the palisade itself, or a post of a gate that is too narrow or beside the road
                }
                if (wet || !posts) continue;
                boolean[] frame = new boolean[len + 1];
                for (int t = Math.max(1, r[0] - 7); t <= Math.min(len - 1, end + 7); t++) frame[t] = removeFrame(level, lx + (ax ? t : 0), lz + (ax ? 0 : t), ax ? Direction.Axis.X : Direction.Axis.Z);
                for (int t = r[0]; t <= end; t++) { removePost(level, lx + (ax ? t : 0), lz + (ax ? 0 : t)); F = Math.max(F, surface(level, lx + (ax ? t : 0), lz + (ax ? 0 : t))); }
                BlockState cap = (m.fence() == null ? Blocks.OAK_FENCE : m.fence()).defaultBlockState();
                for (int t = 1; t < len; t++) if (frame[t] && (t < r[0] - 1 || t > end + 1)) for (int k = 1, x = lx + (ax ? t : 0), z = lz + (ax ? 0 : t), y = surface(level, x, z); k <= 4; k++) set(level, x, y + k, z, k == 4 ? cap : m.log().defaultBlockState()); // closed again where the old gate was
                made++;
                if (r[1] > 14 || r[0] < 3 || end > len - 3) continue;
                for (int t = r[0] - 1; t <= r[0] + r[1]; t++) {
                    int x = lx + (ax ? t : 0), z = lz + (ax ? 0 : t);
                    boolean post = t == r[0] - 1 || t == r[0] + r[1];
                    if (post) { removePost(level, x, z); for (int y = F + 1; y <= F + 7; y++) set(level, x, y, z, m.log().defaultBlockState()); footing(level, x, F, z, m.log()); set(level, x, F + 8, z, m.roofSlab().defaultBlockState()); }
                    else set(level, x, F + 6, z, axis(m.log(), ax ? Direction.Axis.X : Direction.Axis.Z));
                    if (t == r[0] || t == r[0] + r[1] - 1) set(level, x, F + 5, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
                }
            }
        }
        return made;
    }
}
