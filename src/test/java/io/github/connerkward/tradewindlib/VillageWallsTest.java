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

    @Test void aStoneWallStopsAtTheWater() {
        var ring = VillageWalls.plan(houses(), List.of(new int[]{-10, 20, 20, 24}));
        assertNotNull(ring);
        var lay = new WallLayout(ring.cells(), true);
        lay.plan(2, (a, b) -> false);                                      // no ground stairs: every plain cell can carry a shore tower
        boolean[] dry = new boolean[lay.n];
        assertArrayEquals(dry, lay.leftOut(dry), "dry all round: nothing changes");
        assertTrue(lay.shoreTowers(lay.leftOut(dry)).isEmpty());

        boolean[] wet = new boolean[lay.n];                                // a lake over one corner, and a brook six cells further on
        int corner = lay.towers.get(1);
        for (int i = corner - 3; i <= corner + 1; i++) wet[i] = true;
        wet[corner + 9] = true;
        boolean[] out = lay.leftOut(wet);
        for (int i = 0; i < lay.n; i++) if (wet[i] || lay.inFootprint(corner, lay.u[i], lay.v[i])) assertTrue(out[i], "no wall in water, no half tower");
        for (int i = corner - 3; i <= corner + 9; i++) assertTrue(out[i], "the scrap between lake and brook goes too: " + i);
        assertFalse(out[corner - 4]); assertFalse(out[corner + 10]);
        assertEquals(java.util.Set.of(corner - 5, corner + 11), new java.util.HashSet<>(lay.shoreTowers(out)), "a tower at each end");

        boolean[] g = new boolean[lay.n];
        int gate = 0; while (lay.type[gate] != TownWallPiece.GATE) gate++;
        g[gate] = true;
        out = lay.leftOut(g);
        for (int i = gate; lay.type[i] == TownWallPiece.GATE; i++) assertTrue(out[i], "no half gate");
        boolean[] all = new boolean[lay.n]; java.util.Arrays.fill(all, true);
        assertArrayEquals(all, lay.leftOut(all));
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

    /** MM-615: grass scattered in a road does not hide it, one block is no road, and a road alongside the wall asks for no gate. */
    @Test void aRoadComesInThroughItsGrassAndNotAlongside() {
        boolean[] on = new boolean[60];
        for (int t : new int[]{5, 7, 8, 20, 30, 33}) on[t] = true;
        for (int t = 40; t < 56; t++) on[t] = true;
        var r = WallRoads.arrivals(on);
        assertEquals(2, r.size());
        assertArrayEquals(new int[]{5, 4}, r.get(0));
        assertArrayEquals(new int[]{30, 4}, r.get(1));
    }

    @Test void thePassageStepsByOne() {
        for (int thick : new int[]{1, 3}) for (int diff = -(thick + 2); diff <= thick + 2; diff++) {
            int steps = thick + 3, y = 70;
            for (int i = 1; i <= steps; i++) { int f = WallRoads.floorAt(70, 70 + diff, i, steps); assertTrue(Math.abs(f - y) <= 1, "thickness " + thick + ", " + diff); y = f; }
            assertEquals(70 + diff, y);
        }
    }

    @Test void theRoadIsLedRoundWaterToTheStreet() {
        // a street along z = 10; a pond between it and the gate at (0, 0), open only at x = 6
        java.util.function.IntBinaryOperator ground = (x, z) -> z == 5 && x != 6 ? Integer.MIN_VALUE : 64;
        var way = WallRoads.lead(0, 0, ground, (x, z) -> z == 10);
        assertEquals(16, way.size());
        assertArrayEquals(new int[]{0, 0}, way.get(0));
        assertEquals(9, way.get(way.size() - 1)[1]);
        assertTrue(way.stream().anyMatch(c -> c[0] == 6 && c[1] == 5));
        assertNull(WallRoads.lead(0, 0, (x, z) -> z == 5 ? Integer.MIN_VALUE : 64, (x, z) -> z == 10), "no way round");
        assertNull(WallRoads.lead(0, 0, (x, z) -> z >= 5 ? 66 : 64, (x, z) -> z == 10), "a bank of two blocks");
        assertNull(WallRoads.lead(0, 0, (x, z) -> 64, (x, z) -> z == WallRoads.LEAD + 1), "too far");
        assertTrue(WallRoads.lead(0, 0, (x, z) -> 64, (x, z) -> true).isEmpty(), "on the street already");
    }

    /** A road that stops beside the gate is led on to it, once (MM-666). */
    @Test
    void aRoadBesideTheGateIsLedToIt() {
        java.util.Set<Long> road = new java.util.HashSet<>();
        for (int z = 6; z <= 14; z++) for (int x = -1; x <= 1; x++) road.add(net.minecraft.world.level.ChunkPos.asLong(x, z));    // the gate's own
        for (int z = 6; z <= 40; z++) for (int x = 8; x <= 10; x++) road.add(net.minecraft.world.level.ChunkPos.asLong(x, z));    // stops at its tower
        road.add(net.minecraft.world.level.ChunkPos.asLong(-4, 8));                                                              // a stray block
        java.util.function.IntBinaryOperator ground = (x, z) -> z < 6 ? Integer.MIN_VALUE : 64 + (z > 20 ? 1 : 0);
        java.util.function.BiPredicate<Integer, Integer> on = (x, z) -> z >= 6 && road.contains(net.minecraft.world.level.ChunkPos.asLong(x, z));
        var way = WallRoads.toRoad(0, 6, ground, on);
        assertTrue(way != null && way.size() == 8, "" + (way == null ? null : way.size()));
        for (int[] c : way) road.add(net.minecraft.world.level.ChunkPos.asLong(c[0], c[1]));
        assertNull(WallRoads.toRoad(0, 6, ground, on), "led there already");
    }

    /** What a road is told to keep off covers a gate's towers and leaves the way through free. */
    @Test
    void roadsKeepOffTheTowersOfAGate() {
        FortPlanTest.boot();
        for (int style : new int[]{TownGate.TWIN, TownGate.TWIN_ROOFED, TownGate.TALL}) for (int e = 0; e <= 1; e++) for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            java.util.Map<Long, net.minecraft.world.level.block.state.BlockState> put = new java.util.HashMap<>();
            var land = new TownGate.Land() {
                @Override public net.minecraft.world.level.block.state.BlockState get(int x, int y, int z) { return put.getOrDefault(net.minecraft.core.BlockPos.asLong(x, y, z), (y <= 64 ? net.minecraft.world.level.block.Blocks.STONE : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState()); }
                @Override public void set(int x, int y, int z, net.minecraft.world.level.block.state.BlockState s) { put.put(net.minecraft.core.BlockPos.asLong(x, y, z), s); }
                @Override public int surface(int x, int z, int top) { return 64; }
                @Override public void join(int x, int y, int z) {}
            };
            TownGate.gatehouse(land, 100, 64, 200, n[0], n[1], Curtain.Mat.of("minecraft:village/plains"), style, e, 71);
            int[][] off = TownGate.flanks(100, 200, n[0], n[1], style, e);
            int bare = 0;
            for (var b : put.entrySet()) {
                var q = net.minecraft.core.BlockPos.of(b.getKey());
                int along = Math.abs((q.getX() - 100) * n[1] + (q.getZ() - 200) * n[0]);
                boolean in = false;
                for (int[] o : off) in |= q.getX() >= o[0] && q.getX() <= o[2] && q.getZ() >= o[1] && q.getZ() <= o[3];
                if (along <= 2 + e) assertFalse(in, "the way through at " + q);
                else if (q.getY() > 64 && b.getValue().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, q) && !in) bare++;
            }
            assertEquals(0, bare, "style " + style + " wider by " + e + ": masonry a road could cut");
        }
    }

    /** Where a road that meets a corner of the wall gets its gate (MM-666). */
    @Test
    void aRoadAtACornerGetsTheNextFreePlace() {
        assertEquals(5, WallRoads.beside(40, 0, new boolean[41], t -> false));
        assertEquals(35, WallRoads.beside(40, 40, new boolean[41], t -> false));
        assertEquals(29, WallRoads.beside(40, 40, new boolean[41], t -> t > 31), "past the tower");
        boolean[] road = new boolean[41]; road[8] = road[9] = true;
        assertEquals(-1, WallRoads.beside(40, 0, road, t -> false), "one comes in there already");
        assertEquals(35, WallRoads.beside(40, 40, road, t -> false), "not at this end");
        boolean[] stray = new boolean[77]; stray[9] = true;
        assertEquals(11, WallRoads.beside(76, 0, stray, t -> t <= 8), "one lone column past the corner tower is no road (MM-410)");
        boolean[] along = new boolean[41]; java.util.Arrays.fill(along, true);
        assertEquals(-1, WallRoads.beside(40, 0, along, t -> false), "a road that runs along the wall");
        assertEquals(9, WallRoads.cornerEnd(76, 0, t -> t <= 8), "as far as the tower");
        assertEquals(9, WallRoads.cornerEnd(76, 76, t -> t >= 68));
        assertEquals(WallRoads.END, WallRoads.cornerEnd(76, 0, t -> false));
        assertEquals(WallRoads.END + 8, WallRoads.cornerEnd(76, 0, t -> true), "no further than a tower reaches");
        assertEquals(-1, WallRoads.beside(9, 0, new boolean[10], t -> false), "too short");
        assertEquals(-1, WallRoads.beside(40, 0, new boolean[41], t -> true));
    }
}
