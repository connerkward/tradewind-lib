package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The gatehouses in the stone wall a village is generated with (MM-522): the builder is the one of grown towns, {@link TownGate}. */
class TownGateTest {
    @BeforeAll
    static void boot() { FortPlanTest.boot(); }

    private static List<CastlePlan.Node> gates(CastlePlanTest.Town w, int look) {
        return CastlePlan.gates(w.lay, w.ring.ox(), w.ring.oz(), w.houses, w.nodes, w.land, look);
    }

    @Test
    void wagonsPassAndTheWallWalkGoesThrough() {
        int all = 0, built = 0, lost = 0;
        Map<String, Integer> why = new java.util.TreeMap<>();
        for (int t = 0; t < 200; t++) {
            Random r = new Random(t);
            CastlePlanTest.Town w = new CastlePlanTest.Town(t, r.nextDouble() * 1.4, 8 + r.nextInt(20), 16 + r.nextInt(16), t % 3 == 0, t % 2);
            if (w.ring == null) continue;
            all += w.ring.gates();
            int look = t % 2 == 0 ? TownGate.TWIN_ROOFED : TownGate.TALL;
            List<CastlePlan.Node> gates = gates(w, look);
            assertEquals(CastlePlan.gates(w.lay, w.ring.ox(), w.ring.oz(), w.houses, List.of(), w.land, look).size(), gates.size(), "a strongpoint in a gatehouse's place, town " + t);
            w.with(gates);
            w.build();
            for (int i = 0; i < w.lay.n; i++) assertTrue(Math.abs(w.h[i] - w.h[(i + 1) % w.lay.n]) <= 1, "a step in the walk, town " + t);
            for (CastlePlan.Node n : gates) {
                built++;
                int F = n.floor(), side = n.half(), pass = 2 + n.way()[1], T = w.tops[w.nodes.indexOf(n)];
                assertTrue(T >= F + CurtainPlan.GATE_WALK);
                for (CastlePlan.Node o : w.nodes) if (o != n) assertTrue(Math.max(Math.abs(o.x() - n.x()), Math.abs(o.z() - n.z())) > o.half() + side, "two in one place, town " + t);
                for (int d = -2; d <= 2; d++) for (int k = -pass; k <= pass; k++) for (int y = 1; y <= (Math.abs(k) == pass || n.way()[1] == 0 ? 4 : WagonGate.MAIN_H); y++)
                    assertTrue(w.at(n.px(k, d), F + y, n.pz(k, d)).isAir(), "in the way, town " + t + " " + n + " at " + k + "," + d + "," + y + ": " + w.at(n.px(k, d), F + y, n.pz(k, d)));
                Set<Long> seen = w.walk(n.px(0, -3), F, n.pz(0, -3), side + 12);
                boolean out = false;
                for (int y = F - 8; y <= F + 8; y++) out |= seen.contains(BlockPos.asLong(n.px(0, 8), y, n.pz(0, 8)));
                if (!out) { lost++; why.merge("out", 1, Integer::sum); }
                Map<String, int[]> goals = Map.of("left", new int[]{-side - 2, T + 1, 0}, "right", new int[]{side + 2, T + 1, 0});
                for (var g : goals.entrySet()) {
                    int[] c = g.getValue();
                    if (seen.contains(BlockPos.asLong(n.px(c[0], c[2]), c[1], n.pz(c[0], c[2])))) continue;
                    lost++; why.merge(g.getKey() + (look == TownGate.TALL ? " tall" : " twin"), 1, Integer::sum);
                }
            }
        }
        System.out.println("gatehouses: " + built + " over " + all + " gates, places not reached " + lost + " " + why);
        assertTrue(built > all / 2, built + " of " + all);
        assertEquals(0, lost, why.toString());
    }

    /** A chunk builds only the gates whose reach touches it, so nothing may be put outside; and what stands is on the ground the wall says it takes. */
    @Test
    void nothingOutsideItsReach() {
        for (int look : new int[]{TownGate.TWIN_ROOFED, TownGate.TALL}) for (int e = 0; e < 2; e++) for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (double steep : new double[]{0, 0.6, 1.2}) {
            FortPlanTest.Hills land = new FortPlanTest.Hills(steep, 1, 2, 500, 500, 0);
            Map<BlockPos, BlockState> put = new java.util.HashMap<>();
            int F = land.ground(0, 0);
            TownGate.gatehouse(new TownGate.Land() {
                @Override public BlockState get(int x, int y, int z) { return put.getOrDefault(new BlockPos(x, y, z), (y <= land.ground(x, z) ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState()); }
                @Override public void set(int x, int y, int z, BlockState s) { put.put(new BlockPos(x, y, z), s); }
                @Override public int surface(int x, int z, int top) { int y = Math.min(top, land.ground(x, z) + 32); while (Curtain.soft(get(x, y, z))) y--; return y; }
                @Override public void join(int x, int y, int z) {}
            }, 0, F, 0, d[0], d[1], Curtain.Mat.of("minecraft:village/plains"), look, e, F + CurtainPlan.GATE_WALK);
            int[] r = TownGate.reach(0, 0, d[0], d[1], look, e), g = TownGate.footprint(0, 0, d[0], d[1], look, e);
            for (var p : put.entrySet()) {
                int x = p.getKey().getX(), z = p.getKey().getZ();
                assertTrue(x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3], "outside its reach: " + p);
                if (p.getValue().is(Blocks.COBBLESTONE)) assertTrue(x >= g[0] && x <= g[2] && z >= g[1] && z <= g[3], "outside its ground: " + p);
            }
        }
    }

    @Test
    void savedAndLoadedTheSame() {
        CastlePlan.Node n = new CastlePlan.Node(CastlePlan.GATE, 5, -7, 0, 1, 70, new int[]{TownGate.TALL, 1});
        CastlePlan.Node m = CastlePlan.load(CastlePlan.save(List.of(n))).get(0);
        assertEquals(CastlePlan.GATE, m.kind());
        assertArrayEquals(n.way(), m.way());
        assertEquals(6, m.half());
    }
}
