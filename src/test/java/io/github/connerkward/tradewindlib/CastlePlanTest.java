package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Castles and great towers in a stone wall (MM-635): where they go, and that one can walk into and over them. */
class CastlePlanTest {
    @BeforeAll
    static void boot() { FortPlanTest.boot(); }

    /** A stone wall with its strongpoints, as {@link TownWallPiece} puts it together, on made-up ground. */
    static final class Town implements CastleBuild.Out {
        final Map<Long, BlockState> blocks = new HashMap<>();
        final FortPlanTest.Hills land;
        final List<int[]> houses, streets;
        VillageWalls.Ring ring; WallLayout lay; List<CastlePlan.Node> nodes = List.of(); int[] tops, h, lines; int ground;

        Town(long seed, double steep, int n, int spread, boolean castle, int towers) {
            Random r = new Random(seed);
            land = new FortPlanTest.Hills(steep, r.nextDouble() * 6, r.nextDouble() * 6, r.nextInt(160) - 80, r.nextInt(160) - 80, r.nextInt(30));
            houses = FortPlanTest.village(r, n, spread, land); streets = FortPlanTest.streets(48);
            ring = VillageWalls.plan(houses, streets, VillageWalls.MAX_SIDE);
            if (ring == null) return;
            lay = new WallLayout(ring.cells(), true);
            List<Integer> g = new ArrayList<>();
            for (int i = 0; i < lay.n; i++) g.add(land.ground(ring.ox() + lay.u[i], ring.oz() + lay.v[i]));
            g.sort(null); ground = g.get(g.size() / 2);
            nodes = CastlePlan.of(lay, ring.ox(), ring.oz(), ground, houses, streets, land, castle, towers, seed);
            with(List.of());
        }

        /** These too stand in the wall. */
        void with(List<CastlePlan.Node> more) {
            nodes = new ArrayList<>(nodes); nodes.addAll(more);
            lay = new WallLayout(ring.cells(), true);
            lay.plan(2, (a, b) -> {
                for (CastlePlan.Node q : nodes) if (q.holds(ring.ox() + a, ring.oz() + b, 3)) return false;
                return FortPlan.free(houses, ring.ox() + a, ring.oz() + b, 1);
            });
            int[] target = new int[lay.n], low = new int[lay.n];
            for (int i = 0; i < lay.n; i++) {
                target[i] = Math.max(ground + 5, Math.min(ground + 10, Math.max(ground, land.ground(ring.ox() + lay.u[i] + 3 * lay.du[i], ring.oz() + lay.v[i] + 3 * lay.dv[i])) + 6));
                low[i] = lay.type[i] == TownWallPiece.GATE ? ground + 7 : ground + 5;
            }
            tops = new int[nodes.size()]; lines = new int[nodes.size()];
            h = CastlePlan.heights(lay, ring.ox(), ring.oz(), target, low, nodes, tops);
        }

        void build() {
            boolean[] held = CastlePlan.held(lay, ring.ox(), ring.oz(), nodes);
            Masonry mas = new Masonry("plains", 0.3, 0.1, 0.02, 3, 7); this.mas = mas;
            for (int i = 0; i < lay.n; i++) {
                if (held[i]) { for (int k = 0; k < nodes.size(); k++) if (nodes.get(k).holds(wx(i, 0), wz(i, 0), 0)) lines[k] = nodes.get(k).out(wx(i, 0), wz(i, 0)); continue; }
                for (int d = 0; d < 3; d++) {
                    int x = wx(i, d), z = wz(i, d);
                    boolean gate = lay.type[i] == TownWallPiece.GATE;
                    for (int y = h[i]; y >= Math.min(ground, ground(x, z)) - 2; y--) if (!gate || y > ground + 5 || y <= ground) put(x, y, z, stone(mas.full, x, y, z));
                    if (d == 2 && Math.floorMod(lay.u[i] + lay.v[i], 2) == 0) put(x, h[i] + 1, z, stone(mas.full, x, h[i] + 1, z));
                }
            }
            for (int t : lay.towers) for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) for (int y = h[t] + 2; y >= ground - 4; y--) put(wx(t, 1) + a, y, wz(t, 1) + b, mas.full.defaultBlockState());
            for (int k = 0; k < nodes.size(); k++) {
                CastlePlan.Node q = nodes.get(k);
                if (q.kind() == CastlePlan.GATE) TownGate.gatehouse(gateLand(), q.x(), q.floor(), q.z(), q.nx(), q.nz(), Curtain.Mat.of("minecraft:village/plains"), q.way()[0], q.way()[1], tops[k]);
                else CastleBuild.build(q, tops[k], lines[k], mas, FortBuild.Wood.of("plains"), false, this);
            }
        }
        private TownGate.Land gateLand() {
            return new TownGate.Land() {
                @Override public BlockState get(int x, int y, int z) { return at(x, y, z); }
                @Override public void set(int x, int y, int z, BlockState s) { put(x, y, z, s); }
                @Override public int surface(int x, int z, int top) { int y = Math.min(top, ground(x, z) + 32); while (Curtain.soft(at(x, y, z))) y--; return y; }
                @Override public void join(int x, int y, int z) {}
            };
        }

        private Masonry mas;
        int wx(int i, int d) { return ring.ox() + lay.u[i] + d * lay.du[i]; }
        int wz(int i, int d) { return ring.oz() + lay.v[i] + d * lay.dv[i]; }

        @Override public boolean in(int x, int z) { return true; }
        @Override public int ground(int x, int z) { return land.ground(x, z); }
        @Override public void put(int x, int y, int z, BlockState s) { blocks.put(BlockPos.asLong(x, y, z), s); }
        @Override public BlockState stone(Block b, int x, int y, int z) { return mas.weather(b.defaultBlockState(), x, y, z, ground + 1, Integer.MAX_VALUE); }

        BlockState at(int x, int y, int z) {
            BlockState s = blocks.get(BlockPos.asLong(x, y, z));
            return s != null ? s : (y <= ground(x, z) ? Blocks.STONE : Blocks.AIR).defaultBlockState();
        }
        private static boolean thin(BlockState s) { return s.isAir() || s.is(Blocks.LADDER) || s.is(Blocks.SPRUCE_DOOR) || s.is(Blocks.LANTERN) || s.is(Blocks.RED_CARPET); }
        boolean stand(int x, int y, int z) {
            BlockState under = at(x, y - 1, z);
            return thin(at(x, y, z)) && thin(at(x, y + 1, z)) && (at(x, y, z).is(Blocks.LADDER) || !thin(under) && !under.is(Blocks.WATER) && !(under.getBlock() instanceof net.minecraft.world.level.block.FenceBlock));
        }
        /** Everywhere one gets on foot, a block up or down at a time, and by ladder. */
        Set<Long> walk(int x, int y, int z, int reach) {
            Set<Long> seen = new HashSet<>(); ArrayDeque<int[]> q = new ArrayDeque<>();
            for (int k = 6; k >= -6; k--) if (stand(x, y + k, z)) { q.add(new int[]{x, y + k, z}); seen.add(BlockPos.asLong(x, y + k, z)); break; }
            while (!q.isEmpty()) {
                int[] c = q.poll();
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {0, 0}}) for (int e = -1; e <= 1; e++) {
                    int a = c[0] + d[0], b = c[1] + e, f = c[2] + d[1];
                    if (Math.abs(a - x) > reach || Math.abs(f - z) > reach || !stand(a, b, f)) continue;
                    if (d[0] == 0 && d[1] == 0 && !at(a, b, f).is(Blocks.LADDER) && !at(a, c[1], f).is(Blocks.LADDER)) continue;
                    if (e == 1 && !thin(at(c[0], c[1] + 2, c[2])) || e == -1 && !thin(at(a, b + 2, f))) continue;
                    if (seen.add(BlockPos.asLong(a, b, f))) q.add(new int[]{a, b, f});
                }
            }
            return seen;
        }
    }

    @Test
    void castlesStandClearAndCanBeWalked() {
        int walls = 0, castles = 0, towers = 0, lost = 0;
        Map<String, Integer> why = new java.util.TreeMap<>();
        for (int t = 0; t < 300; t++) {
            Random r = new Random(t);
            Town w = new Town(t, r.nextDouble() * 1.4, 8 + r.nextInt(20), 16 + r.nextInt(16), true, 2);
            if (w.ring == null) continue;
            walls++;
            w.build();
            assertArrayEquals(CastlePlan.save(w.nodes), CastlePlan.save(CastlePlan.load(CastlePlan.save(w.nodes))));
            for (int i = 0; i < w.lay.n; i++) assertTrue(Math.abs(w.h[i] - w.h[(i + 1) % w.lay.n]) <= 1, "a step in the walk, town " + t);
            for (int k = 0; k < w.nodes.size(); k++) {
                CastlePlan.Node n = w.nodes.get(k);
                boolean castle = n.kind() == CastlePlan.CASTLE;
                if (castle) castles++; else towers++;
                for (int[] b : w.houses) assertFalse(b[0] <= n.x() + n.half() + 3 && b[2] >= n.x() - n.half() - 3 && b[1] <= n.z() + n.half() + 3 && b[3] >= n.z() - n.half() - 3, "house in the castle, town " + t);
                int half = n.half(), out = castle ? half + 7 : half + 6;
                Set<Long> seen = w.walk(n.px(0, -out), n.floor(), n.pz(0, -out), 2 * half + 8);
                int F = n.floor(), T = w.tops[k], L = w.lines[k];
                Map<String, int[]> goals = new java.util.LinkedHashMap<>();
                goals.put("wall left", new int[]{-half - 2, T + 1, L}); goals.put("wall right", new int[]{half + 2, T + 1, L});
                if (castle) {
                    goals.put("yard", new int[]{0, F + 1, -5}); goals.put("hall", new int[]{1, F + 1, 7}); goals.put("keep top", new int[]{1, Math.max(F + 21, T + 10) + 1, 4});
                    goals.put("back walk", new int[]{0, T + 1, 12}); goals.put("front walk", new int[]{0, T + 1, -12});
                    int gi = 0;
                    for (int[] g : CastleBuild.guards(n, T)) {                                  // MM-645: a guard has a floor under it and can get about
                        assertTrue(w.stand(g[0], g[1], g[2]), "guard " + gi + " stands in something or on nothing, town " + t);
                        if (!seen.contains(BlockPos.asLong(g[0], g[1], g[2]))) { lost++; why.merge("guard " + gi, 1, Integer::sum); }
                        gi++;
                    }
                    int[] c = CastleBuild.chest(n), d = {CastleBuild.chestFacing(n).getStepX(), CastleBuild.chestFacing(n).getStepZ()};
                    assertTrue(w.at(c[0], c[1], c[2]).isAir() && w.at(c[0], c[1] + 1, c[2]).isAir() && !w.at(c[0], c[1] - 1, c[2]).isAir(), "no room for the chest, town " + t);
                    if (!seen.contains(BlockPos.asLong(c[0] + d[0], c[1], c[2] + d[1]))) { lost++; why.merge("chest", 1, Integer::sum); }
                    for (int a : new int[]{-13, 13}) for (int b : new int[]{-13, 13}) goals.put("tower " + a + " " + b, new int[]{a, T + 6, b});
                } else goals.put("top", new int[]{0, T + 7, 0});
                for (var g : goals.entrySet()) {
                    int[] c = g.getValue();
                    if (seen.contains(BlockPos.asLong(n.px(c[0], c[2]), c[1], n.pz(c[0], c[2])))) continue;
                    lost++; why.merge((castle ? "castle: " : "tower: ") + g.getKey(), 1, Integer::sum);
                }
            }
        }
        System.out.println("map castles: walls " + walls + ", castles " + castles + ", towers " + towers + ", places not reached " + lost + " " + why);
        assertTrue(castles > walls / 4 && towers > walls / 4);
        assertEquals(0, lost, why.toString());
    }

    @Test
    void lookAtIt() throws Exception {
        String dir = System.getenv("FORT_OUT");
        if (dir == null) return;
        int k = 0;
        for (int t = 0; t < 200 && k < 2; t++) {
            Town w = new Town(1000 + t, 0.5, 18, 22, true, 2);
            if (w.ring == null || w.nodes.size() < 3) continue;
            w.build();
            for (int[] h : w.houses) for (int x = h[0]; x <= h[2]; x++) for (int z = h[1]; z <= h[3]; z++) for (int y = 1; y <= 5; y++) w.put(x, w.ground(h[0], h[1]) + y, z, (y == 5 ? Blocks.SPRUCE_PLANKS : Blocks.WHITE_TERRACOTTA).defaultBlockState());
            for (int x = w.ring.ox() - 34; x <= w.ring.ox() + w.ring.width() + 34; x++) for (int z = w.ring.oz() - 34; z <= w.ring.oz() + w.ring.depth() + 34; z++) {
                int g = w.ground(x, z);
                boolean road = false; for (int[] s : w.streets) road |= x >= s[0] && x <= s[2] && z >= s[1] && z <= s[3];
                for (int y = g; y > g - 4; y--) w.blocks.putIfAbsent(BlockPos.asLong(x, y, z), (y < g ? Blocks.DIRT : road ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK).defaultBlockState());
                for (int y = g + 1; y < 62; y++) w.blocks.putIfAbsent(BlockPos.asLong(x, y, z), Blocks.WATER.defaultBlockState());
            }
            w.blocks.values().removeIf(BlockState::isAir);
            FortPlanTest.write(w.blocks, java.nio.file.Path.of(dir, "castle" + ++k + ".nbt"));
            CastlePlan.Node n = w.nodes.get(0);
            w.blocks.keySet().removeIf(q -> { BlockPos p = BlockPos.of(q); return !n.holds(p.getX(), p.getZ(), 12); });
            FortPlanTest.write(w.blocks, java.nio.file.Path.of(dir, "ward" + k + ".nbt"));
        }
    }
}
