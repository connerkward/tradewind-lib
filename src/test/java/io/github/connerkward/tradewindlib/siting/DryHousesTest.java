// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib.siting;

import static org.junit.jupiter.api.Assertions.*;

import io.github.connerkward.tradewindlib.siting.DryHouses.Piece;
import java.util.List;
import org.junit.jupiter.api.Test;

/** MM-626: land villages leave out the houses that would stand on water. The world here: ground at 65, a lake 4 deep (top block 62, bed 58) from x = 40 on. */
class DryHousesTest {
    static final TerrainView LAKE = view(40, 1000);

    static TerrainView view(int from, int to) {
        return new TerrainView() {
            @Override public int ground(int x, int z) { return x >= from && x <= to ? 58 : 65; }
            @Override public int surface(int x, int z) { return x >= from && x <= to ? 62 : 65; }
            @Override public int sea() { return 63; }
        };
    }
    static Piece house(int x, int y, String name) { return new Piece(x, y, 0, x + 9, y + 8, 9, "single[left[ctov:village/plains/" + name + "]]", false); }
    static Piece street(int x0, int x1) { return new Piece(x0, 63, 11, x1, 66, 13, "single[left[ctov:village/plains/roads/straight]]", true); }
    static final Piece CENTRE = new Piece(-20, 65, 0, -5, 75, 20, "single[left[ctov:village/plains/town_center]]", false);

    @Test void theHouseInTheLakeGoesTheOnesOnLandStay() {
        boolean[] out = DryHouses.leaveOut(List.of(CENTRE, house(10, 65, "house/big_1"), house(29, 65, "house/big_2"), house(45, 63, "house/med_1")), LAKE, 0.15);
        assertArrayEquals(new boolean[]{false, false, false, true}, out);
    }

    @Test void theFootprintRulesLetThatVillageThrough() {   // the hole: about 13% of the box is wet, under every footprint limit, with a whole house in the lake
        Grid g = Grid.sample(LAKE, Footprint.of(-60, 0, 54, 80, 8, 200));
        SiteSpec spec = new SiteSpec(40, 0.25, 0, 63, 0.30, 0.05, 10, 0.30);
        assertEquals(Verdict.PASS, PlacementRules.g3DryPad(g, spec));
        assertEquals(Verdict.PASS, PlacementRules.g3sShallowWater(g, spec));
        assertEquals(Verdict.PASS, PlacementRules.g4NoWaterUnderPad(g, spec));
    }

    @Test void watersidePiecesAndStiltHousesStay() {
        for (String n : List.of("jobsite/fishing_hut", "jobsite/water_mill", "deco/pier", "deco/well"))
            assertFalse(DryHouses.leaveOut(List.of(CENTRE, house(45, 63, n)), LAKE, 0.15)[1], n);
        for (String n : List.of("jobsite/windmill", "jobsite/sawmill", "deco/lamp_1"))
            assertTrue(DryHouses.leaveOut(List.of(CENTRE, house(45, 63, n)), LAKE, 0.15)[1], n);
        Piece stilts = new Piece(45, 63, 0, 54, 71, 9, "single[left[ctov:village/swamp/house/big_1]]", false);
        Piece tenant = new Piece(48, 65, 4, 48, 67, 4, "single[left[ctov:village/common/villager/swamp]]", false);
        assertArrayEquals(new boolean[3], DryHouses.leaveOut(List.of(CENTRE, stilts, tenant), LAKE, 0.15), "nor does the villager in it go");
    }

    @Test void aHouseHighAboveTheWaterStays() {
        assertFalse(DryHouses.leaveOut(List.of(CENTRE, house(45, 68, "house/big_1")), LAKE, 0.15)[1]);
    }

    @Test void itsVillagerGoesWithIt() {
        Piece villager = new Piece(49, 64, 4, 49, 66, 4, "single[left[ctov:village/common/villager/unemployed]]", false);
        Piece onLand = new Piece(14, 66, 4, 14, 68, 4, "single[left[ctov:village/common/villager/unemployed]]", false);
        TerrainView puddle = new TerrainView() {   // the villager's own column is dry, its house's plot is not
            @Override public int ground(int x, int z) { return x >= 40 && x != 49 ? 58 : 65; }
            @Override public int surface(int x, int z) { return x >= 40 && x != 49 ? 62 : 65; }
            @Override public int sea() { return 63; }
        };
        assertArrayEquals(new boolean[]{false, true, true, false, false},
                DryHouses.leaveOut(List.of(CENTRE, house(45, 63, "house/a"), villager, house(10, 65, "house/b"), onLand), puddle, 0.15));
    }

    @Test void aStreetIntoTheLakeIsPrunedBackToTheShore() {
        boolean[] out = DryHouses.leaveOut(List.of(CENTRE, street(-4, 20), street(21, 36), street(42, 58), street(59, 75), house(60, 63, "house/a")), view(40, 1000), 0.15);
        assertArrayEquals(new boolean[]{false, false, false, true, true, true}, out);
    }

    @Test void aStreetOverTheRiverToHousesBeyondStays() {
        TerrainView river = view(40, 52);
        boolean[] out = DryHouses.leaveOut(List.of(CENTRE, street(21, 39), street(40, 52), street(53, 70), house(60, 65, "house/far"), house(41, 63, "house/wet")), river, 0.15);
        assertArrayEquals(new boolean[]{false, false, false, false, false, true}, out);
    }

    @Test void aHouseMostlyInASwampPuddleGoesOneBesideItStays() {
        TerrainView swamp = new TerrainView() {   // flat ground at 62; the surface rule floods it from x = 40 on
            @Override public int ground(int x, int z) { return 62; }
            @Override public int surface(int x, int z) { return 62; }
            @Override public int sea() { return 63; }
            @Override public boolean puddle(int x, int z) { return x >= 40; }
        };
        assertArrayEquals(new boolean[]{false, true, false}, DryHouses.leaveOut(List.of(CENTRE, house(38, 63, "house/a"), house(32, 63, "house/b")), swamp, 0.15));
    }

    @Test void aDryVillageIsUntouched() {
        for (boolean b : DryHouses.leaveOut(List.of(CENTRE, street(-4, 20), house(10, 65, "house/a")), LAKE, 0.15)) assertFalse(b);
    }
}
