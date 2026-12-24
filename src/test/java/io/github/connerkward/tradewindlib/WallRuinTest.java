package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Walls of razed villages (MM-629). */
class WallRuinTest {
    @BeforeAll
    static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    /** No datapack is loaded here, so no block tags. */
    private static boolean log(BlockState s) { return s.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS); }

    @Test
    void everyLineHasABreachAndStubsAtItsGates() {
        double all = 0; int cells = 0;
        for (int t = 0; t < 2000; t++) {
            int n = 40 + t % 260;
            boolean[] gate = new boolean[n];
            for (int i = n / 2; i < n / 2 + 5; i++) gate[i] = true;
            double[] s = WallRuin.shares(t * 7919L, n, t % 2 == 0, gate);
            int low = 0;
            for (int i = 0; i < n; i++) {
                assertTrue(s[i] >= 0 && s[i] < 1, "share " + s[i]);
                if (gate[i]) { assertEquals(0, s[i]); continue; }
                if (s[i] < 0.13) low++;
                all += s[i]; cells++;
            }
            assertTrue(s[n / 2 - 1] >= WallRuin.STUB && s[n / 2 + 5] >= WallRuin.STUB, "no stub beside the gate");
            if (n > 60) assertTrue(low >= 1, "no breach in a line of " + n + ", case " + t);
            assertArrayEquals(s, WallRuin.shares(t * 7919L, n, t % 2 == 0, gate));
        }
        System.out.printf("share kept %.2f%n", all / cells);
        assertTrue(all / cells > 0.4 && all / cells < 0.75);
    }

    @Test
    void aRuinedPalisadeStandsOnTheGroundAndLeavesItsGatesOpen() {
        long whole = 0, left = 0; int made = 0;
        for (int t = 0; t < 200; t++) {
            Random r = new Random(500 + t);
            FortPlanTest.Hills l = new FortPlanTest.Hills(r.nextDouble() * 1.3, r.nextDouble() * 6, r.nextDouble() * 6, r.nextInt(160) - 80, r.nextInt(160) - 80, r.nextInt(40));
            List<int[]> houses = FortPlanTest.village(r, 6 + r.nextInt(20), 14 + r.nextInt(16), l), streets = FortPlanTest.streets(16 + 16 * r.nextInt(4));
            if (houses.size() < 3) continue;
            FortPlan p = FortPlan.of(houses, streets, List.of(), l, 1 + t % 4, true, FortPlanTest.BOUNDS, t);
            if (p == null) continue;
            made++;
            FortPlanTest.Patch a = new FortPlanTest.Patch(l, streets), b = new FortPlanTest.Patch(l, streets);
            FortBuild.Wood w = FortBuild.Wood.of(Blocks.OAK_LOG);
            FortBuild.build(p, w, a);
            FortRuin f = new FortRuin(p, b, t);
            FortBuild.build(p, w, f);
            f.finish();
            whole += a.blocks.values().stream().filter(s -> !s.is(Blocks.DIRT) && !s.is(Blocks.DIRT_PATH)).count();
            for (var e : b.blocks.entrySet()) {
                BlockState s = e.getValue();
                if (s.is(Blocks.DIRT) || s.is(Blocks.DIRT_PATH)) continue;
                left++;
                assertTrue(log(s) || s.getBlock() instanceof net.minecraft.world.level.block.FenceBlock, "left in the ruin: " + s);
                var q = net.minecraft.core.BlockPos.of(e.getKey());
                assertTrue(q.getY() == l.ground(q.getX(), q.getZ()) + 1 || b.blocks.containsKey(q.below().asLong()), "hangs in the air: " + s + " at " + q + ", case " + t);
            }
            for (FortPlan.Node n : p.nodes) if (n.kind() == FortPlan.GATE) for (int k = -1; k <= 1; k++) for (int q = -1; q <= 1; q++) for (int y = n.floor(); y < n.floor() + 9; y++) {
                BlockState s = b.blocks.get(FortPlanTest.Patch.k(n.x() - n.nz() * k + n.nx() * q, y, n.z() + n.nx() * k + n.nz() * q));
                assertTrue(s == null || !log(s), "a post in the gateway, case " + t);
            }
        }
        System.out.println("ruined palisades " + made + ": " + left + " of " + whole + " blocks left");
        assertTrue(made > 120 && left > whole * 0.12 && left < whole * 0.7);
    }

    /** Every block of a castle or great tower hangs together with the ground: the pointed roofs had an empty course in them (MM-637). */
    @Test
    void noPartOfACastleFloats() {
        int seen = 0;
        for (int t = 0; t < 24; t++) {
            CastlePlanTest.Town a = new CastlePlanTest.Town(t, 0.3 + t % 4 * 0.2, 18, 26, true, 2);
            if (a.ring == null || a.nodes.isEmpty()) continue;
            a.build();
            Masonry mas = new Masonry("plains", 0.3, 0.1, 0.02, 3, 7);
            for (int k = 0; k < a.nodes.size(); k++) {
                CastlePlan.Node n = a.nodes.get(k);
                a.blocks.clear();
                CastleBuild.build(n, a.tops[k], a.lines[k], mas, FortBuild.Wood.of("plains"), false, a);
                java.util.Set<Long> loose = new java.util.HashSet<>();
                java.util.ArrayDeque<net.minecraft.core.BlockPos> todo = new java.util.ArrayDeque<>();
                a.blocks.forEach((q, b) -> { if (!b.isAir()) { var at = net.minecraft.core.BlockPos.of(q); if (at.getY() <= Math.max(n.floor(), a.ground(at.getX(), at.getZ())) + 1) todo.add(at); else loose.add(q); } });
                while (!todo.isEmpty()) { var q = todo.poll(); for (var d : net.minecraft.core.Direction.values()) if (loose.remove(q.relative(d).asLong())) todo.add(q.relative(d)); }
                StringBuilder w = new StringBuilder(); for (long q : loose) w.append(net.minecraft.core.BlockPos.of(q).toShortString()).append("=").append(a.blocks.get(q).getBlock()).append("; ");
                assertTrue(loose.isEmpty(), w + " " + loose.size() + " blocks float, one at " + (loose.isEmpty() ? "" : net.minecraft.core.BlockPos.of(loose.iterator().next())) + " of " + n + ", case " + t);
                seen++;
            }
        }
        assertTrue(seen > 20, "castles and towers looked at: " + seen);
    }

    @Test
    void aRuinedCastleIsMasonryOnTheGround() {
        int castles = 0, great = 0; long whole = 0, left = 0;
        for (int t = 0; t < 120; t++) {
            CastlePlanTest.Town a = new CastlePlanTest.Town(t, 0.3 + t % 4 * 0.2, 18, 26, true, 2), b = new CastlePlanTest.Town(t, 0.3 + t % 4 * 0.2, 18, 26, true, 2);
            if (a.ring == null || a.nodes.isEmpty()) continue;
            a.build(); b.build();
            Masonry mas = new Masonry("plains", 0.3, 0.1, 0.02, 3, 7);
            for (int k = 0; k < a.nodes.size(); k++) {
                CastlePlan.Node n = a.nodes.get(k);
                if (n.kind() == CastlePlan.CASTLE) castles++; else great++;
                a.blocks.clear(); b.blocks.clear();
                CastleBuild.build(n, a.tops[k], a.lines[k], mas, FortBuild.Wood.of("plains"), false, a);
                CastleRuin r = new CastleRuin(n, b, t);
                CastleBuild.build(n, a.tops[k], a.lines[k], mas, FortBuild.Wood.of("plains"), false, r);
                r.finish();
                whole += a.blocks.entrySet().stream().filter(e -> !e.getValue().isAir() && net.minecraft.core.BlockPos.of(e.getKey()).getY() > n.floor()).count();
                for (var e : b.blocks.entrySet()) {
                    var q = net.minecraft.core.BlockPos.of(e.getKey());
                    BlockState s = e.getValue();
                    if (s.isAir() || q.getY() <= n.floor() || s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT_PATH)) continue;
                    left++;
                    assertTrue(RuinRules.isStone(RuinRules.family(RuinBlocks.idOf(s))), "left in the ruin: " + s);
                    if (q.getY() > n.floor() + 1) { BlockState u = b.blocks.get(q.below().asLong()); assertTrue(u != null && !u.isAir(), "hangs in the air: " + s + " at " + q + ", case " + t); }
                }
            }
        }
        System.out.println("ruined castles " + castles + ", great towers " + great + ": " + left + " of " + whole + " blocks left");
        assertTrue(castles > 10 && great > 20 && left > whole * 0.15 && left < whole * 0.7);
    }

    /** With FORT_OUT=<folder>: the four stages in ruins. */
    @Test
    void lookAtIt() throws Exception {
        String dir = System.getenv("FORT_OUT");
        if (dir == null) return;
        FortPlanTest.Hills l = new FortPlanTest.Hills(0.55, 1, 2, -62, 30, 26);
        List<int[]> houses = new ArrayList<>(FortPlanTest.village(new Random(7), 16, 20, l)), streets = FortPlanTest.streets(48);
        for (int stage = 1; stage <= 4; stage++) {
            FortPlan p = FortPlan.of(houses, streets, List.of(), l, stage, stage >= 2, FortPlanTest.BOUNDS, 5);
            FortPlanTest.Patch w = new FortPlanTest.Patch(l, streets);
            FortRuin f = new FortRuin(p, w, 5);
            FortBuild.build(p, FortBuild.Wood.of(Blocks.OAK_LOG), f);
            f.finish();
            int[] b = p.box();
            for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) for (int y = l.ground(x, z), g = y; y > g - 3; y--)
                w.blocks.putIfAbsent(FortPlanTest.Patch.k(x, y, z), (y < g ? Blocks.DIRT : w.road(x, z) ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK).defaultBlockState());
            FortPlanTest.write(w.blocks, java.nio.file.Path.of(dir, "ruin" + stage + ".nbt"));
        }
    }
}
