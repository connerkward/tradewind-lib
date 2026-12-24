// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.connerkward.tradewindlib.VillageBank.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

/** The river-bank decision for a column outside the village's pieces (water surface y 62). */
class VillageBankTest {
    static final VillageBank.Box HOUSE = new VillageBank.Box(0, 62, 0, 10, 72, 10, false);
    /** MM-626: a CTOV house (floor y 64) over a sea-level river (62) hung one block above open water. */
    @Test
    void aHouseStandsOnGroundNotOverTheRiver() {
        assertEquals(63, VillageBank.footing(64, 62, true, false, false));                    // under the floor: up to it
        assertEquals(62, VillageBank.footing(64, 62, false, false, false));                   // open corner of the box: bank at the water line
        assertEquals(Integer.MIN_VALUE, VillageBank.footing(62, 62, false, false, false));    // a well's own water
        assertEquals(Integer.MIN_VALUE, VillageBank.footing(75, 62, true, false, false));     // up on the bank
        assertEquals(Integer.MIN_VALUE, VillageBank.footing(63, 62, false, true, false));     // a swamp house keeps the water between its stilts
        assertEquals(Integer.MIN_VALUE, VillageBank.footing(64, 62, false, false, true));     // a planned stream keeps its channel
    }

    @Test
    void piersAndFishingHutsKeepTheirWater() {
        assertTrue(SettlementSupportFeature.waterside("LegacySingle[Left[ctov:village/plains/jobsite/fisherman]]"));
        assertTrue(SettlementSupportFeature.waterside("Single[Left[x:village/Dock_1]]"));
        assertFalse(SettlementSupportFeature.waterside("LegacySingle[Left[minecraft:village/snowy/houses/snowy_small_house_7]]"));
    }

    static final VillageBank.Box STREET = new VillageBank.Box(20, 61, 0, 24, 63, 30, true);

    @Test void shallowWaterBesideAPieceAtTheWaterLineBecomesBank() {
        assertEquals(BANK, VillageBank.decide(List.of(HOUSE), 13, 5, 62, 60), "3 off the wall, 2 deep");
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 18, 5, 62, 60), "8 off: the river stays");
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 5, 5, 62, 60), "inside the box: the under-piece fill's job");
    }

    @Test void theBankIsRoundInPlanNotSquare() {
        // 4 off on both axes = 5.66 round: past the corner of the bank, though a square margin of 5 would fill it
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 14, 14, 62, 60));
        assertEquals(BANK, VillageBank.decide(List.of(HOUSE), 13, 13, 62, 60), "3,3 = 4.24 round: bank");
    }

    @Test void deepWaterGetsAQuayOnlyBesideAStreet() {
        assertEquals(QUAY, VillageBank.decide(List.of(STREET), 27, 10, 62, 54), "8 deep, 3 off a street");
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 13, 5, 62, 54), "8 deep beside a house: a riverside wall, no fill");
        assertEquals(NONE, VillageBank.decide(List.of(STREET), 29, 10, 62, 54), "5 off the street: open water");
    }

    @Test void thinShallowPocketsAreClosedButNotDeepRiver() {
        assertEquals(BANK, VillageBank.decide(List.of(HOUSE), 17, 5, 62, 61), "1 deep, 7 off: no moat left");
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 17, 5, 62, 59), "3 deep, 7 off: river");
    }

    @Test void piecesAboveTheWaterDoNotReshapeTheRiver() {
        VillageBank.Box upOnTheBank = new VillageBank.Box(0, 75, 0, 10, 85, 10, false);
        assertEquals(NONE, VillageBank.decide(List.of(upOnTheBank), 13, 5, 62, 60));
    }

    @Test void settlementsWithTheirOwnWaterfrontAreLeftAlone() {
        assertFalse(VillageBank.bankable("tradewind_canal_villages:canal_town"));
        assertFalse(VillageBank.bankable("tradewind_harbor_villages:port_town"));
        assertFalse(VillageBank.bankable("joshie:village_ocean"));
        assertTrue(VillageBank.bankable("tradewind_epic:large/village_plains"));
        assertTrue(VillageBank.bankable("ctov:medium/village_plains"));
    }

    @Test void aBeardDugBasinInsideTheVillageIsFilledWhereverItIs() {
        // 2 deep, 30 off any piece: the generator's own terrain was dry there, so the pond is the village's terrain adaptation, not a river
        assertEquals(BANK, VillageBank.decide(List.of(HOUSE), 40, 5, 62, 60, true));
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 40, 5, 62, 60, false), "a real lake (noise water there) stays");
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 40, 5, 62, 55, true), "7 deep: not a beard basin");
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 5, 5, 62, 60, true), "inside a piece: the under-piece fill's job");
    }

    @Test void aPlannedStreamIsNeverFilled() {
        assertEquals(BANK, VillageBank.decide(List.of(HOUSE), 13, 5, 62, 60, true, false));
        assertEquals(NONE, VillageBank.decide(List.of(HOUSE), 13, 5, 62, 60, true, true), "Streams carves after the noise: dry noise, still a stream");
        assertEquals(NONE, VillageBank.decide(List.of(STREET), 26, 10, 62, 54, false, true), "no quay across a stream either");
    }

    /** MM-626: a ravine flooded at sea level beside a house, where the generator's terrain is dry land, gets its bank at any depth; a deep river does not. */
    @Test
    void aFloodedRavineBesideAHouseIsBanked() {
        assertEquals(VillageBank.Fill.BANK, VillageBank.decide(List.of(HOUSE), 13, 5, 62, 40, true, false));
        assertEquals(VillageBank.Fill.NONE, VillageBank.decide(List.of(HOUSE), 13, 5, 62, 40, false, false));
        assertEquals(VillageBank.Fill.NONE, VillageBank.decide(List.of(HOUSE), 13, 5, 62, 40, true, true));
        assertEquals(VillageBank.Fill.NONE, VillageBank.decide(List.of(HOUSE), 30, 5, 62, 40, true, false));
    }
}
