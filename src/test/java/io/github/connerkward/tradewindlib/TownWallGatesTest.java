package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** MM-270: what a gate of a walled canal town leaves open once the corner towers stand. */
class TownWallGatesTest {
    /** {u, v0, open cells, cells the plan gave it} of every gate run of the two side walls. */
    static List<int[]> sideGates(Plan p) {
        WallLayout l = new WallLayout(WallRing.ringCells(p));
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < l.n; i++) {
            if (l.type[i] != WallRing.GATE || l.v[i] == p.vEnd + 1) continue;
            int j = i, open = 0;
            for (; j < l.n && l.type[j] == WallRing.GATE && l.u[j] == l.u[i]; j++) if (!l.covered[j]) open++;
            out.add(new int[] {l.u[i], Math.min(l.v[i], l.v[j - 1]), open, j - i});
            i = j - 1;
        }
        return out;
    }

    @Test void everySideGateLeavesRoomForAWagonBesideTheCornerTower() {
        for (int river : new int[] {6, 14, 24, 40}) for (int off = -16; off <= 16; off++) {
            int[] bank = new int[10];
            bank[0] = bank[1] = bank[8] = bank[9] = off;                       // the natural bank beyond the town, off from the town's own
            Plan p = Plan.layout(bank, river);
            if (river == 24 && off == 8) assertEquals(2, sideGates(p).stream().mapToInt(g -> g[2]).min().orElse(0), "the fault this test is for is gone from the bare plan");
            p.widenQuayEnds();
            List<int[]> gates = sideGates(p);
            assertTrue(gates.size() >= 4, "gates " + gates.size());
            for (int[] g : gates) assertTrue(g[2] >= WagonGate.ENTRY_W, "river " + river + " bank " + off + ": gate at u " + g[0] + " v q+" + (g[1] - p.q) + " leaves " + g[2] + " of " + g[3]);
        }
    }

    @Test void onlyLotCellsAtTheTwoEndsBecomeStreet() {
        Plan a = Plan.layout(new int[10], 24), b = Plan.layout(new int[10], 24);
        b.widenQuayEnds();
        int n = 0;
        for (int i = 0; i < a.cells.length; i++) if (a.cells[i] != b.cells[i]) { n++; assertEquals(Plan.LOT, a.cells[i]); assertEquals(Plan.STREET, b.cells[i]); }
        assertEquals(24, n);
    }

    /** MM-680: four blocks from the gate to the bank path, wherever on the bank that lies; over water it is built, on land it is a path. */
    @Test void theWaterfrontGatesReachTheBankPath() {
        for (int off = -16; off <= 16; off++) for (int shore : new int[] {0, 60, 70}) {
            int[] bank = new int[10];
            bank[0] = bank[1] = bank[8] = bank[9] = off;
            Plan p = Plan.layout(bank, 24);
            p.widenQuayEnds();
            p.waysOut((u, v) -> Math.abs(u) < shore);                        // open water beside the town, up to this column
            String at = "bank " + off + ", shore " + shore;
            for (int side = -1; side <= 1; side += 2) {
                int gate = side < 0 ? -Plan.HALF : Plan.HALF - 1, last = side < 0 ? Plan.U0 : Plan.U1 - 1;
                boolean[] seen = new boolean[Plan.NU * Plan.NV];
                java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
                q.add(new int[] {Math.min(gate, gate + 3 * side), p.q + 2});
                boolean out = false;
                while (!q.isEmpty()) {                                       // a 3-wide wagon slides from the gate to the edge of the plan, never over water
                    int[] c = q.poll();
                    if (!Plan.in(c[0], c[1]) || !Plan.in(c[0] + 2, c[1] + 2) || seen[Plan.idx(c[0], c[1])]) continue;
                    seen[Plan.idx(c[0], c[1])] = true;
                    boolean fits = true;
                    for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) {
                        byte t = p.get(c[0] + a, c[1] + b);
                        fits &= t == Plan.STREET || t == Plan.PATH && Math.abs(c[0] + a) >= shore;
                    }
                    if (!fits) continue;
                    out |= Math.abs(c[0]) >= 74;
                    for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) q.add(new int[] {c[0] + d[0], c[1] + d[1]});
                }
                assertTrue(out, at + ", side " + side);
            }
        }
    }

    @Test void aBankWithNoLandInReachKeepsItsPath() {
        Plan a = Plan.layout(new int[10], 24), b = Plan.layout(new int[10], 24);
        b.waysOut((u, v) -> true);
        for (int u = Plan.U0; u < Plan.U1; u++) for (int v = Plan.V0; v < Plan.V1; v++) if (u < -Plan.HALF - Plan.WAY_OUT || u >= Plan.HALF + Plan.WAY_OUT) assertEquals(a.get(u, v), b.get(u, v));
    }

    @Test void aHighGateComesDownToTheStreetInHalfSteps() {
        assertEquals(0, WallRing.innerSteps(63, 63).length);
        assertArrayEquals(new int[] {131, 130, 129, 128, 127}, WallRing.innerSteps(66, 63));     // 65.5 down to 63.5, the street is 63
    }
}
