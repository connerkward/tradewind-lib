package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuayLandingsTest {
    @Test
    void everyStraightEdgeGetsLandingsWithAStairBehind() {
        int[] bank = new int[10];
        java.util.Arrays.fill(bank, 20);
        Plan p = Plan.layout(bank, 24);
        int landings = 0, stairs = 0, edgeStreet = 0;
        for (int u = -Plan.HALF - 40; u <= Plan.HALF + 40; u++) for (int v = -80; v <= 160; v++) {
            byte t = p.get(u, v);
            if (t != Plan.STREET && t != Plan.LOT) continue;
            boolean edge = false;
            for (int[] d : QuayLandings.DIRS) edge |= Plan.isWater(p.get(u + d[0], v + d[1]));
            if (edge && t == Plan.STREET) edgeStreet++;
            int k = QuayLandings.landingDir(p, u, v);
            if (k >= 0) {
                landings++;
                int[] d = QuayLandings.DIRS[k];
                assertTrue(Plan.isWater(p.get(u + d[0], v + d[1])), "a landing block touches water");
                int s = QuayLandings.stepDir(p, u - d[0], v - d[1]);
                assertEquals(k ^ 1, s, "the stair behind it rises away from the water");
            }
            if (QuayLandings.stepDir(p, u, v) >= 0) stairs++;
        }
        java.util.Map<Byte, Integer> byType = new java.util.TreeMap<>();
        for (int u = -Plan.HALF - 40; u <= Plan.HALF + 40; u++) for (int v = -80; v <= 160; v++) {
            byte t = p.get(u, v);
            if (Plan.isWater(t) || t == Plan.NONE) continue;
            boolean edge = false;
            for (int[] d : QuayLandings.DIRS) edge |= Plan.isWater(p.get(u + d[0], v + d[1]));
            if (edge) byType.merge(t, 1, Integer::sum);
        }
        System.out.println("edge cells by plan type (3 STREET 4 LOT 5 MARKET 6 PIER 7 LANDING 8 STAIR 9 PATH 11 BRIDGE): " + byType);
        assertTrue(edgeStreet > 100, "the plan has street quays: " + edgeStreet);
        assertEquals(landings, stairs, "one stair per landing block");
        assertTrue(landings >= edgeStreet / 12, "a landing about every 4 edge cells or better: " + landings + " of " + edgeStreet);
        System.out.println("quay landings: " + landings + " blocks on " + edgeStreet + " street edge cells");
    }
}
