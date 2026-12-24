// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Hillside town walls (MM-187): the wall follows the ground, stops at cliffs, hugs the houses. */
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

    @Test void neverTallerOnASlope() {
        CurtainPlan p = CurtainPlan.of(HOUSES, List.of(), (x, z) -> 64 + (int) Math.floor(z * 0.6)); // 45 blocks of rise over the town
        for (int i = 0; i < p.cells.size(); i++) if (!p.open[i]) {
            int h = p.top[i] - p.ground[i];
            boolean gate = false; for (CurtainPlan.Gate g : p.gates) gate |= p.apart(g.at(), i) <= 7;
            assertTrue(gate || h >= CurtainPlan.HEIGHT - 1 && h <= CurtainPlan.MOST, "height " + h + " at " + i);
        }
        assertTrue(p.watch >= 0 && p.ground[p.watch] > 100, "watchtower at the top of the town");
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

    @Test void aGatehouseStandsOnASlopeButNotOnACliffside() {
        List<int[]> road = List.of(new int[] {-20, 13, 60, 15});
        assertTrue(CurtainPlan.of(HOUSES, road, (x, z) -> 64 + z * 2 / 3).gates.stream().anyMatch(CurtainPlan.Gate::house), "two in three: towers on their own footings");
        CurtainPlan p = CurtainPlan.of(HOUSES, road, (x, z) -> 64 + 2 * z);
        assertTrue(p.gates.stream().noneMatch(CurtainPlan.Gate::house), "the hill would bury the wall walk");
        assertFalse(p.gates.isEmpty());
    }
}
