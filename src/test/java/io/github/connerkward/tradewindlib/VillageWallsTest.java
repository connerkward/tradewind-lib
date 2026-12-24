package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** MM-D628 / MM-D629: the shared village wall planner and the closed ring through the canal towns' WallLayout. */
class VillageWallsTest {
    static List<int[]> houses() {
        List<int[]> b = new ArrayList<>();
        for (int x = 0; x < 60; x += 12) for (int z = 0; z < 48; z += 12) b.add(new int[]{x, z, x + 7, z + 7});
        return b;
    }

    @Test void outlierStaysOutside() {
        List<int[]> b = houses();
        b.add(new int[]{400, 20, 407, 27});                      // a farm far down the road
        var ring = VillageWalls.plan(b, List.of());
        assertNotNull(ring);
        assertEquals(1, ring.dropped(), "the lone outlier is left outside");
        assertTrue(ring.width() < 90, "the ring does not stretch to it: " + ring.width());
    }

    @Test void aGrownTownMayHaveALongerWall() {
        List<int[]> b = new ArrayList<>();
        for (int x = 0; x < 180; x += 12) for (int z = 0; z < 60; z += 12) b.add(new int[]{x, z, x + 7, z + 7});
        assertNull(VillageWalls.plan(b, List.of()), "too long for world generation");
        assertNotNull(VillageWalls.plan(b, List.of(), VillageWalls.MAX_SIDE_GROWN));
    }

    @Test void aLongStableAcrossTheLineIsTakenIn() {
        List<int[]> b = houses();
        int[] stable = {24, 44, 34, 110};                        // its middle is far out, its near end is where the wall would run
        b.add(stable);
        assertFalse(VillageWalls.trimOutliers(b).contains(stable), "by distance alone it is an outlier");
        var ring = VillageWalls.plan(b, List.of());
        assertNotNull(ring);
        assertEquals(110 + VillageWalls.MARGIN, ring.oz() + ring.vB(), "the wall goes round it");
        b.set(b.size() - 1, new int[]{24, 44, 34, 240});         // too long for any wall: the village keeps its own
        assertNotNull(VillageWalls.plan(b, List.of()));
    }

    @Test void gatesWhereStreetsLeaveAndMainGateIsWagonSized() {
        List<int[]> streets = List.of(new int[]{-10, 20, 20, 24}, new int[]{50, 20, 70, 24}, new int[]{24, -12, 28, 6});
        var ring = VillageWalls.plan(houses(), streets);
        assertNotNull(ring);
        assertEquals(3, ring.gates());
        int[] t = new int[ring.cells().length / 3];
        byte[] ty = new byte[t.length];
        for (int i = 0; i < t.length; i++) ty[i] = (byte) ring.cells()[3 * i + 2];
        long gateCells = 0; for (byte x : ty) if (x == WallRing.GATE) gateCells++;
        assertEquals(WagonGate.MAIN_W + 2 * WagonGate.ENTRY_W, gateCells, "one main gate, two entry gates");
    }

    @Test void aStreetRunningAlongTheWallOpensNoGateButOneCrossingItDoes() {
        List<int[]> streets = new ArrayList<>();
        for (int z = 6; z < 39; z += 11) streets.add(new int[]{44, z, 58, z + 10});            // beside the east wall line (x 58): boxes end on it
        streets.add(new int[]{-10, 20, 20, 24});                                               // one that crosses the west line
        var ring = VillageWalls.plan(houses(), streets);
        assertNotNull(ring);
        assertEquals(1, ring.gates(), "only the street that crosses the wall gets a gate");
        streets.add(new int[]{50, 8, 70, 12});                                                 // a street that crosses the east line, beside the others
        assertEquals(2, VillageWalls.plan(houses(), streets).gates());
    }

    @Test void roadRunsNeedTwoColumns() {
        boolean[] on = {false, true, false, true, true, true, false, true};
        var r = WallRoads.runs(on, 2);
        assertEquals(1, r.size());
        assertArrayEquals(new int[]{3, 3}, r.get(0));
    }

    @Test void noStreetStillGetsAMainGate() {
        var ring = VillageWalls.plan(houses(), List.of());
        long gate = 0;
        for (int i = 2; i < ring.cells().length; i += 3) if (ring.cells()[i] == WallRing.GATE) gate++;
        assertEquals(WagonGate.MAIN_W, gate);
    }

    @Test void wallsStayOnGroundBelowZero() {
        var ring = VillageWalls.plan(houses(), List.of());
        WallLayout l = new WallLayout(ring.cells(), true);
        l.plan(2, (a, b) -> true);
        int[] target = new int[l.n], lowest = new int[l.n];
        java.util.Arrays.fill(target, -55); java.util.Arrays.fill(lowest, -57);
        for (int y : l.heights(target, lowest)) assertEquals(-55, y);
    }

    @Test void closedRingIsOneLoopWithFourTowersAndStairs() {
        var ring = VillageWalls.plan(houses(), List.of(new int[]{-10, 20, 20, 24}, new int[]{24, 40, 28, 70}));
        WallLayout l = new WallLayout(ring.cells(), true);
        int perimeter = 2 * (ring.width() + ring.depth()) - 4;
        assertEquals(perimeter, l.n, "the path walks the whole ring once");
        assertEquals(4, l.towers.size());
        l.plan(2, (a, b) -> true);
        assertTrue(l.flights.stream().anyMatch(f -> f[3] == WallLayout.GATE_FLIGHT), "gates get stairs");
        int[] target = new int[l.n], lowest = new int[l.n];
        java.util.Arrays.fill(target, 70);
        int[] h = l.heights(target, lowest);
        for (int i = 0; i < l.n; i++) assertTrue(Math.abs(h[i] - h[(i + 1) % l.n]) <= 1 || l.covered[i] || l.covered[(i + 1) % l.n], "no cliff at cell " + i);
        // every non-corner cell has an outward normal, the front row included
        for (int i = 0; i < l.n; i++) assertTrue(l.du[i] != 0 || l.dv[i] != 0, "normal at " + i);
    }

    @Test void rollIsDeterministicAndSpread() {
        assertEquals(WallGen.roll(291, 3, 4), WallGen.roll(291, 3, 4));
        int below = 0;
        for (int i = 0; i < 2000; i++) if (WallGen.roll(291, i, -i * 3) < 0.25) below++;
        assertTrue(below > 400 && below < 600, "uniform: " + below);
        assertEquals(2, WallGen.choose(0.1, 0.3, 0.3)); assertEquals(1, WallGen.choose(0.4, 0.3, 0.3)); assertEquals(0, WallGen.choose(0.7, 0.3, 0.3));
    }

    @Test void everyGapOfAPalisadeIsFound() {
        int[] cells = WallRing.closedRing(0, 60, 0, 40, java.util.List.of(new int[] {1, 30, 7}, new int[] {3, 12, 5}));
        var runs = WallRing.gateRuns(cells, 60, 40);
        assertEquals(2, runs.size());
        assertArrayEquals(new int[] {30, 40, 0, 1}, runs.get(0));
        assertArrayEquals(new int[] {60, 12, 1, 0}, runs.get(1));
    }
}
