// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Hillside town walls (MM-187, MM-529): level stretches between towers, no wall at cliffs, close round the houses. */
class CurtainPlanTest {
    /** An L of houses: the south-east quarter is empty. */
    private static final List<int[]> HOUSES = List.of(new int[] {0, 0, 9, 9}, new int[] {20, 0, 29, 9}, new int[] {40, 0, 49, 9}, new int[] {60, 0, 69, 9},
            new int[] {0, 20, 9, 29}, new int[] {0, 40, 9, 49}, new int[] {0, 60, 9, 69}, new int[] {18, 20, 27, 29});

    @Test void cutsTheEmptyCornerAway() {
        CurtainPlan p = CurtainPlan.of(HOUSES, List.of(), (x, z) -> 64);
        assertTrue(p.cells.stream().filter(CurtainPlan.Cell::corner).count() > 4, "not a plain rectangle");
        for (CurtainPlan.Cell c : p.cells) for (int[] h : HOUSES) assertFalse(c.x() >= h[0] - 3 && c.x() <= h[2] + 3 && c.z() >= h[1] - 3 && c.z() <= h[3] + 3, "clear of the houses");
        for (int i = 0; i < p.cells.size(); i++) {
            CurtainPlan.Cell a = p.cells.get(i), b = p.cells.get((i + 1) % p.cells.size());
            assertEquals(1, Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z()), "one closed line");
        }
    }

    private static final List<int[]> BLOCK = List.of(new int[] {0, 0, 99, 99});

    @Test void aWallAndNoDamOnASlope() {
        for (double slope : new double[] {0, 0.1, 0.2, 0.3, 0.45, 0.6}) {
            CurtainPlan p = CurtainPlan.of(HOUSES, List.of(), (x, z) -> 64 + (int) Math.floor(z * slope));
            for (int i = 0; i < p.cells.size(); i++) if (!p.open[i]) {
                int h = p.top[i] - p.ground[i];
                boolean gate = false; for (CurtainPlan.Gate g : p.gates) gate |= p.apart(g.at(), i) <= 13;
                assertTrue(gate || h >= CurtainPlan.LOW && h <= CurtainPlan.LEVEL + CurtainPlan.LOW, "slope " + slope + ": height " + h + " at " + i);
            }
            if (slope > 0.2) assertTrue(p.watch >= 0 && p.cells.get(p.watch).z() < 90 && p.top[p.watch] == p.towers.stream().mapToInt(t -> p.top[t]).max().orElse(0), "the strongest tower at the top of the town");
        }
    }

    /** Conner, 2026-12-24: "stone towers are too frequent on this wall." */
    @Test void aTowerAboutEveryFiftyBlocks() {
        for (double slope : new double[] {0, 0.1, 0.2, 0.3, 0.5}) {
            CurtainPlan p = CurtainPlan.of(BLOCK, List.of(new int[] {50, 90, 52, 140}), (x, z) -> 64 + (int) Math.floor(z * slope));
            assertTrue(p.towers.size() >= 6 && p.towers.size() <= 9, "slope " + slope + ": " + p.towers.size() + " towers on " + p.cells.size() + " blocks");
            for (int a : p.towers) for (int b : p.towers) if (a != b) assertTrue(p.apart(a, b) >= 20, "slope " + slope + ": towers " + p.apart(a, b) + " apart");
        }
    }

    @Test void theWalkIsLevelBetweenTowers() {
        CurtainPlan p = CurtainPlan.of(BLOCK, List.of(new int[] {50, 90, 52, 140}), (x, z) -> 64 + z / 8);
        int n = p.cells.size(), steps = 0;
        for (int i = 0; i < n; i++) {
            if (p.top[i] == p.top[(i + 1) % n]) continue;
            final int at = i;
            boolean tower = p.towers.stream().anyMatch(t -> p.apart(t, at) <= 1), gate = p.gates.stream().anyMatch(g -> p.apart(g.at(), at) <= 24);
            assertTrue(tower || gate, "a step in the open at " + i);
            if (!tower) { steps++; assertEquals(1, Math.abs(p.top[i] - p.top[(i + 1) % n]), "stairs to the gate"); }
        }
        assertTrue(steps < 20);
    }

    @Test void aPostOnTheLineLiftsNothing() {
        CurtainPlan p = CurtainPlan.of(BLOCK, List.of(), (x, z) -> x % 17 == 0 || z % 19 == 0 ? 70 : 64);
        for (int i = 0; i < p.cells.size(); i++) assertTrue(p.top[i] <= 71, "top " + p.top[i] + " at " + i);
    }

    @Test void aTowerJoinsTheWallsOnBothSides() {
        CurtainPlan p = CurtainPlan.of(HOUSES, List.of(), (x, z) -> 64 + z / 4);
        for (int t : p.towers) {
            CurtainPlan.Cell c = p.cells.get(t), q = p.cells.get(Math.floorMod(t - 1, p.cells.size()));
            int r = t == p.watch ? CurtainPlan.STRONG : CurtainPlan.TOWER;
            assertNotEquals(Integer.MIN_VALUE, p.walk(t, c.ax(), c.az(), r), "on from " + c);
            assertNotEquals(Integer.MIN_VALUE, p.walk(t, -q.ax(), -q.az(), r), "back from " + c);
        }
    }

    @Test void aCliffNeedsNoWall() {
        CurtainPlan p = CurtainPlan.of(HOUSES, List.of(), (x, z) -> z < -7 ? 40 : 64);
        for (int i = 0; i < p.cells.size(); i++) if (p.cells.get(i).nz() == -1 && p.cells.get(i).z() == -6) assertTrue(p.open[i]);
        assertTrue(p.towers.stream().anyMatch(t -> p.open[(t + 1) % p.cells.size()] || p.open[Math.floorMod(t - 1, p.cells.size())]), "a tower where the wall stops");
    }

    @Test void gatehouseWhereTheStreetLeaves() {
        CurtainPlan p = CurtainPlan.of(HOUSES, List.of(new int[] {-20, 13, 60, 15}), (x, z) -> 64);
        assertTrue(p.gates.stream().anyMatch(g -> g.house() && p.cells.get(g.at()).x() == -6 && p.cells.get(g.at()).z() == 14));
        for (int t : p.towers) for (CurtainPlan.Gate g : p.gates) assertTrue(p.apart(t, g.at()) >= 10);
    }

    @Test void noCornerStandsOnARoad() {
        // roads out to the south at the edge of the town and through the empty quarter
        for (int x = -4; x <= 72; x += 4) {
            CurtainPlan p = CurtainPlan.of(HOUSES, List.of(new int[] {x - 1, 12, x + 1, 110}), (a, b) -> 64);
            final int at = x;
            assertTrue(p.gates.stream().anyMatch(g -> g.house() && p.cells.get(g.at()).x() == at && p.cells.get(g.at()).nz() == 1), "gatehouse in the south wall for the road at " + x);
        }
    }

    @Test void aStreetThatEndsShortStillGetsItsGate() {
        CurtainPlan p = CurtainPlan.of(HOUSES, List.of(new int[] {13, 30, 15, 62}), (a, b) -> 64);
        assertTrue(p.gates.stream().anyMatch(g -> p.cells.get(g.at()).x() == 14 && p.cells.get(g.at()).z() >= 75));
        // the same street with a house across its end leads nowhere
        List<int[]> more = new java.util.ArrayList<>(HOUSES); more.add(new int[] {11, 64, 18, 69});
        CurtainPlan q = CurtainPlan.of(more, List.of(new int[] {13, 30, 15, 62}), (a, b) -> 64);
        assertTrue(q.gates.stream().noneMatch(g -> q.cells.get(g.at()).x() == 14 && q.cells.get(g.at()).z() >= 75));
    }

    @Test void streetsThatOnlyEndNearTheWallShareOneGateASide() {
        // three streets ending short of the south wall: one gate; a road that crosses it always has its own
        List<int[]> ends = List.of(new int[] {13, 30, 15, 62}, new int[] {33, 30, 35, 62}, new int[] {53, 30, 55, 62});
        List<int[]> one = List.of(new int[] {10, 10, 60, 60});
        assertEquals(1, south(CurtainPlan.of(one, ends, (a, b) -> 64)));
        List<int[]> nearer = List.of(ends.get(0), new int[] {33, 30, 35, 65}, ends.get(2));
        CurtainPlan p = CurtainPlan.of(one, nearer, (a, b) -> 64);
        assertTrue(p.gates.stream().anyMatch(g -> p.cells.get(g.at()).x() == 34 && p.cells.get(g.at()).nz() == 1), "the street that comes nearest gets it");
        assertEquals(2, south(CurtainPlan.of(one, List.of(ends.get(0), new int[] {33, 30, 35, 90}, new int[] {53, 30, 55, 90}), (a, b) -> 64)));
    }

    private static long south(CurtainPlan p) { return p.gates.stream().filter(g -> p.cells.get(g.at()).nz() == 1).count(); }

    @Test void noTwoGatehousesSideBySide() {
        CurtainPlan p = CurtainPlan.of(BLOCK, List.of(new int[] {40, 90, 42, 140}, new int[] {62, 90, 64, 140}), (x, z) -> 64);
        assertEquals(2, south(p));
        assertEquals(1, p.gates.stream().filter(g -> g.house() && p.cells.get(g.at()).nz() == 1).count());
    }

    @Test void aGatehouseStandsOnASlopeButNotOnACliffside() {
        List<int[]> road = List.of(new int[] {-20, 13, 60, 15});
        assertTrue(CurtainPlan.of(HOUSES, road, (x, z) -> 64 + z * 2 / 3).gates.stream().anyMatch(CurtainPlan.Gate::house), "two in three: towers on their own footings");
        CurtainPlan p = CurtainPlan.of(HOUSES, road, (x, z) -> 64 + 2 * z);
        assertTrue(p.gates.stream().noneMatch(CurtainPlan.Gate::house), "the hill would bury the wall walk");
        assertFalse(p.gates.isEmpty());
    }

    /** MM-580: a country road is there first. It crosses at a slant; no corner, tower or gatehouse stands on it. */
    @Test void letsACountryRoadThrough() {
        for (double slope : new double[] {0, 0.3, 0.6, 1, -0.5, -1.4}) for (int off = -10; off <= 80; off += 6) {
            List<int[]> road = new java.util.ArrayList<>();
            for (double x = -120; x <= 190; x += 1 / Math.max(1, Math.abs(slope))) road.add(new int[] {(int) Math.round(x), (int) Math.round(off + (x - 30) * slope)});
            CurtainPlan p = CurtainPlan.of(HOUSES, List.of(new int[] {-20, 13, 60, 15}), road, (x, z) -> 64);
            String at = "slope " + slope + " off " + off;
            boolean through = false;
            for (int i = 0; i < p.cells.size(); i++) {
                CurtainPlan.Cell c = p.cells.get(i);
                if (CurtainPlan.onRoad(c.x(), c.z(), road)) { through = true; assertTrue(p.road[i] || p.open[i], at + ": wall across the road at " + c); }
                if (c.corner()) assertFalse(CurtainPlan.onRoad(c.x(), c.z(), road), at + ": a corner on the road at " + c);
            }
            for (int t : p.towers) { CurtainPlan.Cell c = p.cells.get(t); for (int a = -3; a <= 3; a++) for (int b = -4; b <= 2; b++)
                assertFalse(CurtainPlan.onRoad(c.x() + c.ax() * a + c.nx() * b, c.z() + c.az() * a + c.nz() * b, road), at + ": a tower on the road at " + c); }
            for (CurtainPlan.Gate g : p.gates) assertFalse(p.road[g.at()], at + ": gate and road in one place");
            for (int[] r : p.roadRuns()) assertTrue(r[1] >= 6 && r[1] <= CurtainPlan.ROAD_RUN, at + ": opening " + r[1] + " wide");
            if (slope == 0.6 && off > 10 && off < 60) assertTrue(through && !p.roadRuns().isEmpty(), at + ": it must cross the wall");
        }
    }

    /** A generated village's street pieces are squares: one that leaves through the wall gets its gate whichever way it goes out. */
    @Test void aSquareStreetPieceGetsItsGate() {
        for (int[] out : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int x = 40 + out[0] * 45, z = 40 + out[1] * 45;
            CurtainPlan p = CurtainPlan.of(List.of(new int[] {0, 0, 80, 80}), CurtainPlan.lines(List.of(new int[] {x - 8, z - 8, x + 7, z + 7})), (a, b) -> 64);
            assertTrue(p.gates.stream().map(g -> p.cells.get(g.at())).anyMatch(c -> c.nx() == out[0] && c.nz() == out[1] && Math.abs(c.x() - x) <= 8 && Math.abs(c.z() - z) <= 8), "no gate for a street to " + out[0] + " " + out[1]);
        }
    }
}
