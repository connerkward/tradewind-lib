package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StreetWaysTest {
    /** Vanilla's straight_02: 16 x 16, its path in the second column. */
    private static int[] straight(int x, int z) { return StreetWays.with(new int[] {x, z, x + 15, z + 15}, List.of(new int[] {x + 1, z, 0, -1}, new int[] {x + 1, z + 15, 0, 1})); }

    @Test void theLineIsWhereThePathRuns() {
        List<int[]> l = StreetWays.lines(List.of(straight(100, 200)));
        assertEquals(2, l.size());
        for (int[] s : l) assertArrayEquals(new int[] {100, 200, 102, 215}, s);
        // a turn (corner_01): in from the west at z 8, out to the north at x 7, each half way in
        l = StreetWays.lines(List.of(StreetWays.with(new int[] {0, 0, 15, 15}, List.of(new int[] {0, 8, -1, 0}, new int[] {7, 0, 0, -1}))));
        assertArrayEquals(new int[] {0, 7, 7, 9}, l.get(0));
        assertArrayEquals(new int[] {6, 0, 8, 7}, l.get(1));
        int[] box = {0, 0, 15, 15};
        assertSame(box, StreetWays.lines(List.of(box)).get(0), "a street that carries no lines is its box");
    }

    @Test void housesAndLampsBesideTheStreetAreNotItsEnds() {
        assertTrue(StreetWays.street("minecraft:street", "minecraft:street", "minecraft:village/plains/streets"));
        assertTrue(StreetWays.street("minecraft:street", "minecraft:street", "minecraft:empty"));
        assertFalse(StreetWays.street("minecraft:empty", "minecraft:building_entrance", "minecraft:village/plains/houses"));
        assertFalse(StreetWays.street("minecraft:street", "minecraft:building_entrance", "minecraft:village/plains/houses"));
    }

    @Test void everyWallHasItsGateOnThePath() {
        List<int[]> houses = List.of(new int[] {0, 0, 9, 9}, new int[] {50, 0, 59, 9}, new int[] {0, 50, 9, 59}, new int[] {50, 50, 59, 59});
        int[] street = straight(24, 52);             // out to the south, its path at x 25; the middle of the piece is x 31
        var ring = VillageWalls.plan(houses, List.of(street));
        int lo = 999, hi = -999;
        for (int i = 0; i + 2 < ring.cells().length; i += 3) if (ring.cells()[i + 2] == WallRing.GATE) { lo = Math.min(lo, ring.ox() + ring.cells()[i]); hi = Math.max(hi, ring.ox() + ring.cells()[i]); }
        assertEquals(25, (lo + hi) / 2, "flat stone wall: gate at x " + lo + ".." + hi);

        CurtainPlan c = CurtainPlan.of(houses, CurtainPlan.lines(List.of(street)), (x, z) -> 64);
        assertTrue(c.gates.stream().map(g -> c.cells.get(g.at())).anyMatch(k -> k.nz() == 1 && k.x() == 25), "climbing wall");

        FortPlan f = FortPlan.of(houses, List.of(street), List.of(), new FortPlan.Land() {
            public int ground(int x, int z) { return 64; }
            public boolean wet(int x, int z) { return false; }
        }, 2, false, new int[] {-100, -100, 160, 160}, 5);
        assertTrue(f.nodes.stream().anyMatch(n -> n.kind() == FortPlan.GATE && n.nz() == 1 && n.x() == 25), "round palisade");
    }

    /** Seed 12, 48 -1584: the gate stood in the middle of the north wall with no street anywhere near it. */
    @Test void aVillageWhoseStreetsEndInsideHasItsGateAtTheNearestEnd() {
        List<int[]> houses = List.of(new int[] {0, 0, 9, 9}, new int[] {70, 0, 79, 9}, new int[] {0, 70, 9, 79}, new int[] {70, 70, 79, 79});
        int[] south = straight(24, 56), east = StreetWays.with(new int[] {60, 33, 75, 48}, List.of(new int[] {60, 41, -1, 0}, new int[] {75, 41, 1, 0}));
        assertEquals("1 25", gate(houses, List.of(south)));
        assertEquals("3 41", gate(houses, List.of(south, east)), "the one that ends nearest");
        List<int[]> more = new java.util.ArrayList<>(houses);
        more.add(new int[] {77, 37, 79, 45});
        assertEquals("1 25", gate(more, List.of(south, east)), "a house stands before the nearest");
    }

    private static String gate(List<int[]> houses, List<int[]> streets) {
        var ring = VillageWalls.plan(houses, streets);
        assertEquals(1, ring.gates());
        int n = 0, u = 0, v = 0;
        for (int i = 0; i + 2 < ring.cells().length; i += 3) if (ring.cells()[i + 2] == WallRing.GATE) { n++; u += ring.cells()[i]; v += ring.cells()[i + 1]; }
        u /= n; v /= n;
        return v == 0 ? "0 " + (ring.ox() + u) : v == ring.vB() ? "1 " + (ring.ox() + u) : u == 0 ? "2 " + (ring.oz() + v) : "3 " + (ring.oz() + v);
    }
}
