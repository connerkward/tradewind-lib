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

        private static Block kin(Block b, String from, String to, Block or) {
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

    private static boolean soft(BlockState s) { return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.getBlock() instanceof net.minecraft.world.level.block.BushBlock; }

    /** The ground block of a column (trees and plants looked through); MIN_VALUE under water or in a chunk that is not loaded. */
    static int surface(ServerLevel level, int x, int z) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return Integer.MIN_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > level.getMinBuildHeight(); y--) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (!s.getFluidState().isEmpty()) return Integer.MIN_VALUE;
            if (!soft(s)) return y;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean road(BlockState s) { return WallRoads.road(s) || TownWallPiece.natural(s) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MOSSY_COBBLESTONE); }

    private static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Stone from y down to firm ground. */
    private static void footing(ServerLevel l, int x, int y, int z, Block stone) {
        for (int n = 0; n < 24; n++, y--) { if (!soft(l.getBlockState(new BlockPos(x, y, z)))) return; set(l, x, y, z, stone.defaultBlockState()); }
    }

    private static Direction dir(int dx, int dz) { return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH; }

    // ---- the wall ----

    static void build(ServerLevel level, CurtainPlan p, Mat m) {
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
        for (CurtainPlan.Gate g : p.gates) {
            CurtainPlan.Cell c = p.cells.get(g.at());
            if (g.house()) gatehouse(level, c.x() - c.nx(), p.ground[g.at()], c.z() - c.nz(), c.nx(), c.nz(), m, TWIN);
            else arch(level, c.x() - c.nx(), p.ground[g.at()], c.z() - c.nz(), c.nx(), c.nz(), m);
        }
    }

    /** The lowest rung is left out: a player hops on, but a strolling villager no longer walks into the ladder, climbs it and is stuck on the wall (mobs cannot go down one). */
    private static final int LADDER_FROM = 2;

    /** Five blocks square, one block proud of the wall, crenellated; the watchtower stands five higher under a roof. A ladder inside the wall leads up to the walk beside it. */
    private static void tower(ServerLevel level, CurtainPlan p, int t, Mat m, boolean watch) {
        int n = p.cells.size();
        CurtainPlan.Cell c = p.cells.get(t), q = c.corner() ? p.cells.get(Math.floorMod(t - 1, n)) : null;
        int cx = c.x() - c.nx() - (q == null ? 0 : q.nx()), cz = c.z() - c.nz() - (q == null ? 0 : q.nz()), T = p.top[t];
        for (int k = -2; k <= 2; k++) { int j = Math.floorMod(t + k, n); if (!p.open[j]) T = Math.max(T, p.top[j]); }
        int top = T + (watch ? 8 : 3);
        for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
            int x = cx + a, z = cz + b;
            boolean rim = Math.abs(a) == 2 || Math.abs(b) == 2, corner = Math.abs(a) == 2 && Math.abs(b) == 2;
            for (int y = top + 5; y > top; y--) if (soft(level.getBlockState(new BlockPos(x, y, z)))) set(level, x, y, z, AIR);
            for (int y = top; y >= T - 5; y--) set(level, x, y, z, m.stone().defaultBlockState());
            footing(level, x, T - 6, z, m.stone());
            if (!rim) continue;
            if (watch && m.timber()) { if (corner) for (int y = 1; y <= 3; y++) set(level, x, top + y, z, m.log().defaultBlockState()); else set(level, x, top + 1, z, m.stone().defaultBlockState()); }
            else { set(level, x, top + 1, z, m.stone().defaultBlockState()); if ((a + b) % 2 == 0) set(level, x, top + 2, z, m.stone().defaultBlockState()); }
        }
        if (watch && m.timber()) hip(level, cx, top + 4, cz, 3, 3, m);
        set(level, cx, top + 1, cz, Blocks.LANTERN.defaultBlockState());
        for (int k = 4; k <= 6; k++) for (int s = -1; s <= 1; s += 2) { // the ladder: on the wall's inner face, where the walk is level
            int i = Math.floorMod(t + s * k, n);
            CurtainPlan.Cell w = p.cells.get(i);
            if (p.open[i] || w.nx() != c.nx() || w.nz() != c.nz() || p.fromCorner(i) < 3) continue;
            int x = w.x() - w.nx() * 3, z = w.z() - w.nz() * 3, g = surface(level, x, z);
            if (g == Integer.MIN_VALUE || g >= p.top[i]) continue;
            for (int y = g + LADDER_FROM; y <= p.top[i]; y++) set(level, x, y, z, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, dir(-w.nx(), -w.nz())));
            return;
        }
    }

    /** A hipped roof whose eaves are {@code rx}, {@code rz} blocks from the middle. */
    private static void hip(ServerLevel level, int cx, int y, int cz, int rx, int rz, Mat m) {
        for (int r = 0; rx - r >= 0 && rz - r >= 0; r++) for (int a = -(rx - r); a <= rx - r; a++) for (int b = -(rz - r); b <= rz - r; b++) {
            boolean ex = Math.abs(a) == rx - r, ez = Math.abs(b) == rz - r;
            if (!ex && !ez) continue;
            BlockState s = rx - r == 0 || rz - r == 0 ? m.roofSlab().defaultBlockState() : m.roofStairs().defaultBlockState().setValue(StairBlock.FACING, ez ? dir(0, -b) : dir(-a, 0));
            set(level, cx + a, y + r, cz + b, s);
        }
    }

    // ---- gates ----

    /** Lays the road through a gate: the blocks of the street where it has them, else a path. */
    private static void floor(ServerLevel level, int x, int F, int z) {
        BlockState g = level.getBlockState(new BlockPos(x, F, z));
        if (!WallRoads.road(g)) set(level, x, F, z, Blocks.DIRT_PATH.defaultBlockState());
        for (int y = F - 1, n = 0; n < 6 && soft(level.getBlockState(new BlockPos(x, y, z))); n++, y--) set(level, x, y, z, Blocks.DIRT.defaultBlockState());
    }

    /** Looks of a town gate: two round-fronted towers with battlements, the same under peaked roofs, or one tall tower with a timber top storey. */
    static final int TWIN = 0, TWIN_ROOFED = 1, TALL = 2;

    /** A gate's own axes: {@code k} along the wall, {@code d} outward from the wall's middle. */
    private record Frame(ServerLevel level, int cx, int cz, int nx, int nz) {
        int x(int k, int d) { return cx - nz * k + nx * d; }
        int z(int k, int d) { return cz + nx * k + nz * d; }
        void put(int k, int d, int y, BlockState s) { set(level, x(k, d), y, z(k, d), s); }
        BlockState at(int k, int d, int y) { return level.getBlockState(new BlockPos(x(k, d), y, z(k, d))); }
        /** The direction of a step of (dk, dd) in these axes. */
        Direction to(int dk, int dd) { return dir(-nz * dk + nx * dd, nx * dk + nz * dd); }
        BlockState stair(Block b, int dk, int dd, boolean top) { return b.defaultBlockState().setValue(StairBlock.FACING, to(dk, dd)).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM); }
    }

    /**
     * A gate of a stone wall, its middle at (cx, cz) in the middle of the wall, floor at F, looking out along (nx, nz). A building, as real town gates are: the road goes
     * through a deep arch five wide between projecting masses, under a drawn-up portcullis, past two open gate leaves; a chamber over it carries the wall walk. Every
     * part stands on its own footing, so it fits a slope.
     */
    static void gatehouse(ServerLevel level, int cx, int F, int cz, int nx, int nz, Mat m, int style) {
        Frame f = new Frame(level, cx, cz, nx, nz);
        int W = F + CurtainPlan.GATE_WALK, side = style == TALL ? 5 : 9, back = style == TALL ? -3 : -2, front = style == TALL ? 3 : 4;
        BlockState stone = m.stone().defaultBlockState();
        for (int k = -side - 1; k <= side + 1; k++) for (int d = back - 1; d <= front + 1; d++) for (int y = W + 1; y <= W + 18; y++) if (!f.at(k, d, y).isAir()) f.put(k, d, y, AIR);
        // the body: solid up to the wall walk, the way through it left open
        for (int k = -side; k <= side; k++) for (int d = back; d <= front; d++) {
            if (!mass(style, k, d)) continue;
            boolean way = Math.abs(k) <= 2;
            for (int y = F + 1; y <= W; y++) f.put(k, d, y, way && y < W ? AIR : stone);
            if (way) floor(level, f.x(k, d), F, f.z(k, d)); else footing(level, f.x(k, d), F, f.z(k, d), m.stone());
        }
        int in = back, out = style == TALL ? 3 : 2;
        for (int d : new int[] {in, out}) {                       // the arch, stepped to a point, on both faces
            for (int s = -1; s <= 1; s += 2) { f.put(2 * s, d, F + 5, f.stair(m.dressedStairs(), s, 0, true)); f.put(2 * s, d, F + 6, m.dressed().defaultBlockState()); f.put(s, d, F + 6, f.stair(m.dressedStairs(), s, 0, true)); }
        }
        for (int k = -2; k <= 2; k++) for (int y = F + 5; y <= F + 6; y++) if (y == F + 6 || Math.abs(k) < 2) f.put(k, out - 1, y, Blocks.IRON_BARS.defaultBlockState()); // the portcullis, drawn up behind the arch
        for (int k = -2; k <= 2; k++) for (int y = F + 5; y <= F + 6; y++) joinBars(level, new BlockPos(f.x(k, out - 1), y, f.z(k, out - 1)));
        if (style == TALL) tall(f, W, m); else for (int s = -1; s <= 1; s += 2) flank(f, s, F, W, m, style == TWIN_ROOFED);
        if (style != TALL) chamber(f, W, m);
        for (int k = -side; k <= side; k++) for (int d = -1; d <= 0; d++) for (int y = W + 1; y <= W + 2; y++) f.put(k, d, y, AIR); // the wall walk goes through
        if (m.timber()) {                                         // the gate leaves, folded back against the walls on the town side
            Block leaf = Mat.kin(m.planks(), "_planks", "_trapdoor", Blocks.OAK_TRAPDOOR);
            for (int s = -1; s <= 1; s += 2) for (int d = in - 2; d < in; d++) for (int y = F + 1; y <= F + 4; y++)
                if (soft(f.at(2 * s, d, y))) f.put(2 * s, d, y, leaf.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, f.to(-s, 0)).setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true));
        }
        for (int s = -1; s <= 1; s += 2) for (int d : new int[] {in - 1, out + 1}) { // a lantern on a bracket either side, both faces
            if (!soft(f.at(3 * s, d, F + 5))) continue;
            f.put(3 * s, d, F + 5, m.timber() ? m.fence().defaultBlockState() : m.stoneSlab().defaultBlockState());
            BlockPos at = new BlockPos(f.x(3 * s, d), F + 5, f.z(3 * s, d));
            level.setBlock(at, Block.updateFromNeighbourShapes(level.getBlockState(at), level, at), 2);
            f.put(3 * s, d, F + 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
        // up to the walk: a ladder in a shaft, from a doorway on the town side
        int shaft = style == TALL ? 4 : 5;
        for (int y = F + 1; y <= W; y++) f.put(shaft, back + 1, y, y < F + LADDER_FROM ? AIR : Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, f.to(0, -1)));
        for (int y = F + 1; y <= F + 2; y++) f.put(shaft, back, y, AIR);
        ramp(f, F, out + 1, 1); ramp(f, F, in - 1, -1);
        approach(level, cx, F, cz, nx, nz, out + 1, 2);
    }

    /** Is (k, d) part of the gate's ground plan? The twin towers are round, seven across, and stand out from the wall. */
    private static boolean mass(int style, int k, int d) { return style == TALL || Math.abs(k) <= 3 && d <= 2 || part(Math.abs(k), d); }

    /** The round of a twin tower, its middle at k 6, d 1. */
    private static boolean part(int k, int d) { return (k - 6) * (k - 6) + (d - 1) * (d - 1) <= 10; }

    /** One of the twin towers from the wall walk up: a room with arrow slits, a corbelled top, and battlements or a peaked roof; a battered foot below. */
    private static void flank(Frame f, int s, int F, int W, Mat m, boolean roofed) {
        BlockState stone = m.stone().defaultBlockState();
        int top = W + 5;
        for (int k = 3; k <= 9; k++) for (int d = -2; d <= 4; d++) {
            if (!part(k, d)) continue;
            boolean rim = !(part(k + 1, d) && part(k - 1, d) && part(k, d + 1) && part(k, d - 1));
            for (int y = W + 1; y <= top; y++) f.put(k * s, d, y, y == top ? m.dressed().defaultBlockState() : rim ? stone : AIR);
        }
        for (int y : new int[] {F + 4, W + 2}) for (int h = 0; h < 2; h++) for (int d = 3; d <= 4; d++) f.put(6 * s, d, y + h, AIR);   // arrow slits
        for (int k = 2; k <= 10; k++) for (int d = -3; d <= 5; d++) {   // everything one block out: the corbels, the parapet on them, the foot
            if (part(k, d)) continue;
            int dk = 0, dd = 0;
            if (part(k + 1, d)) dk = 1; else if (part(k - 1, d)) dk = -1; else if (part(k, d + 1)) dd = 1; else if (part(k, d - 1)) dd = -1; else continue;
            f.put(k * s, d, top, f.stair(m.dressedStairs(), dk * s, dd, true));
            if (!roofed) { f.put(k * s, d, top + 1, stone); if (((k + d) & 1) == 0) f.put(k * s, d, top + 2, stone); }
            if (k > 3 && d > 1 && soft(f.at(k * s, d, F + 1)) && !soft(f.at(k * s, d, F))) f.put(k * s, d, F + 1, f.stair(m.stoneStairs(), dk * s, dd, false));
        }
        if (roofed) peak(f, 6 * s, 1, top + 1, 4, 4, m);
        else f.put(6 * s, 1, top + 1, Blocks.LANTERN.defaultBlockState());
    }

    /** The room over the way between the twin towers: slits outward, a corbelled gallery with battlements over the arch. */
    private static void chamber(Frame f, int W, Mat m) {
        BlockState stone = m.stone().defaultBlockState();
        for (int k = -2; k <= 2; k++) {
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
    private static void tall(Frame f, int W, Mat m) {
        BlockState stone = m.stone().defaultBlockState(), plank = m.planks().defaultBlockState(), log = m.log().defaultBlockState();
        for (int k = -5; k <= 5; k++) for (int d = -3; d <= 3; d++) {
            boolean rim = Math.abs(k) == 5 || Math.abs(d) == 3;
            for (int y = W + 1; y <= W + 5; y++) f.put(k, d, y, rim || y == W + 5 ? stone : AIR);
            if (Math.abs(d) == 3 && Math.abs(k) == 3) for (int y = W + 2; y <= W + 3; y++) f.put(k, d, y, AIR);
        }
        for (int k = -6; k <= 6; k++) for (int d = -4; d <= 4; d++) {
            boolean ek = Math.abs(k) == 6, ed = Math.abs(d) == 4;
            if (!ek && !ed) { f.put(k, d, W + 6, plank); continue; }
            if (!(ek && ed)) f.put(k, d, W + 5, f.stair(m.stoneStairs(), ek ? -Integer.signum(k) : 0, ek ? 0 : -Integer.signum(d), true));
            f.put(k, d, W + 6, m.timber() ? axis(m.log(), f.to(ed ? 1 : 0, ed ? 0 : 1).getAxis()) : stone);
            boolean post = ek && ed || ed && Math.abs(k) == 2 || ek && d == 0;
            for (int y = W + 7; y <= W + 9; y++) f.put(k, d, y, post ? log : y == W + 8 && (ed ? Math.abs(k) == 4 || k == 0 : Math.abs(d) == 2) ? (m.timber() ? Blocks.GLASS_PANE.defaultBlockState() : AIR) : plank);
        }
        for (int k = -6; k <= 6; k++) for (int d = -4; d <= 4; d++) if (Math.abs(k) == 6 || Math.abs(d) == 4) joinBars(f.level, new BlockPos(f.x(k, d), W + 8, f.z(k, d)));
        peak(f, 0, 0, W + 10, 7, 5, m);
    }

    /** A steep hipped roof, eaves {@code rk}, {@code rd} from its middle: every other course is a full block, so it rises more than it runs. Flat behind a parapet where houses use no wood. */
    private static void peak(Frame f, int k0, int d0, int y, int rk, int rd, Mat m) {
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

    /** Grades the road from a gate's floor to the land, a step a block at most, five wide: earth under it where the land falls away, a cutting where it rises. Level land is not touched. */
    private static void ramp(Frame f, int F, int from, int way) {
        int y = F;
        for (int n = 0, d = from; n < 14; n++, d += way) {
            int g = surface(f.level, f.x(0, d), f.z(0, d));
            if (g == Integer.MIN_VALUE || !road(f.at(0, d, g)) || g == y) return;
            y = g < y ? y - 1 : y + 1;
            for (int k = -2; k <= 2; k++) {
                int h = surface(f.level, f.x(k, d), f.z(k, d));
                if (h == Integer.MIN_VALUE || !road(f.at(k, d, h))) continue;
                for (int q = h; q > y; q--) f.put(k, d, q, AIR);
                for (int q = Math.min(h, y); q < y; q++) f.put(k, d, q, Blocks.DIRT.defaultBlockState());
                for (int q = y + 1; q <= y + 4; q++) if (soft(f.at(k, d, q)) && !f.at(k, d, q).isAir()) f.put(k, d, q, AIR);
                f.put(k, d, y, Blocks.DIRT_PATH.defaultBlockState());
            }
        }
    }

    private static BlockState axis(Block b, Direction.Axis a) { BlockState s = b.defaultBlockState(); return s.hasProperty(RotatedPillarBlock.AXIS) ? s.setValue(RotatedPillarBlock.AXIS, a) : s; }
    private static void joinBars(ServerLevel level, BlockPos p) { BlockState s = level.getBlockState(p); if (s.is(Blocks.IRON_BARS) || s.is(Blocks.GLASS_PANE)) level.setBlock(p, Block.updateFromNeighbourShapes(s, level, p), 2); }

    /** The road up to a gate, {@code half} to each side, from {@code from} blocks out for five blocks, inside and outside, on natural ground only. */
    private static void approach(ServerLevel level, int cx, int F, int cz, int nx, int nz, int from, int half) {
        for (int s = -1; s <= 1; s += 2) for (int k = -half; k <= half; k++) for (int d = from, last = F; d < from + (s < 0 ? CurtainPlan.REACH : 5); d++) { // on the town side as far as the street
            int x = cx - nz * k + nx * d * s, z = cz + nx * k + nz * d * s, g = surface(level, x, z);
            if (g == Integer.MIN_VALUE || Math.abs(g - last) > 3) break;
            last = g;
            if (d >= from + 5 && (Math.abs(k) > 1 || WallRoads.road(level.getBlockState(new BlockPos(x, g, z))))) break;
            BlockState at = level.getBlockState(new BlockPos(x, g, z));
            if (!road(at)) break;
            if (!WallRoads.road(at)) set(level, x, g, z, Blocks.DIRT_PATH.defaultBlockState());
            if (!level.getBlockState(new BlockPos(x, g + 1, z)).isAir()) set(level, x, g + 1, z, AIR);
        }
    }

    /** A plain arch, three wide and four high, where the ground is too steep for a gatehouse: a stone frame a block proud of the wall, a lantern over it. */
    static void arch(ServerLevel level, int cx, int F, int cz, int nx, int nz, Mat m) {
        for (int k = -2; k <= 2; k++) for (int d = -2; d <= 2; d++) {
            int x = cx - nz * k + nx * d, z = cz + nx * k + nz * d;
            if (Math.abs(k) == 2) { if (Math.abs(d) == 2) { for (int y = F + 1; y <= F + 5; y++) set(level, x, y, z, m.log().defaultBlockState()); footing(level, x, F, z, m.stone()); } continue; }
            for (int y = F + 1; y <= F + 4; y++) set(level, x, y, z, AIR);
            if (Math.abs(d) == 2) set(level, x, F + 5, z, axis(m.log(), nz != 0 ? Direction.Axis.X : Direction.Axis.Z));
            floor(level, x, F, z);
        }
        for (int s = -2; s <= 2; s += 4) set(level, cx + nx * s, F + 4, cz + nz * s, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        approach(level, cx, F, cz, nx, nz, 3, 1);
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
        approach(level, cx, F, cz, nx, nz, 1, 1);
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
                    if (CurtainPlan.gateFits(F, lo, hi)) gatehouse(level, cx, F, cz, nx, nz, m, TWIN); else arch(level, cx, F, cz, nx, nz, m);
                    made++;
                }
                start = Integer.MIN_VALUE; before = y;
            }
        }
        return made;
    }
}
