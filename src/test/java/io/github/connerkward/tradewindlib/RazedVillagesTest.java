package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class RazedVillagesTest {
    @Test void deterministicPerStart() {
        for (int i = 0; i < 300; i++)
            assertEquals(RazedVillages.razed(291L, i, -i, 0.25), RazedVillages.razed(291L, i, -i, 0.25));
    }

    @Test void shareIsRoughlyTheConfig() {
        int n = 0, total = 20000;
        for (int i = 0; i < total; i++) if (RazedVillages.razed(291L, i % 141, i / 141, 0.25)) n++;
        assertEquals(0.25, n / (double) total, 0.02);
        for (int i = 0; i < 500; i++) { assertFalse(RazedVillages.razed(1L, i, i, 0)); assertTrue(RazedVillages.razed(1L, i, i, 1.0)); }
    }

    @Test void seedChangesSelection() {
        int differ = 0;
        for (int i = 0; i < 1000; i++) if (RazedVillages.razed(1L, i, 3, 0.5) != RazedVillages.razed(2L, i, 3, 0.5)) differ++;
        assertTrue(differ > 200, "differ=" + differ);
    }

    @Test void campChanceAndSide() {
        int n = 0; int[] sides = new int[4];
        for (int i = 0; i < 10000; i++) { if (RazedVillages.camp(5L, i, 7, 0.4)) n++; sides[RazedVillages.campSide(5L, i, 7)]++; }
        assertEquals(0.4, n / 10000.0, 0.03);
        for (int s : sides) assertTrue(s > 2000, "side spread");
    }

    @Test void eligibility() {
        Pattern all = Pattern.compile(".*");
        assertTrue(RazedVillages.eligible("minecraft:village_plains", true, all));
        assertTrue(RazedVillages.eligible("ctov:village_plains", true, all));
        assertFalse(RazedVillages.eligible("minecraft:village_plains", false, all));
        assertFalse(RazedVillages.eligible("tradewind_canal_villages:canal_town", true, all));
        assertFalse(RazedVillages.eligible("tradewind_canal_villages:canal_town_razed", true, all));
        assertFalse(RazedVillages.eligible("epic:village_ruined", true, all));
        assertFalse(RazedVillages.eligible("minecraft:village_plains", true, Pattern.compile("^ctov:")));
        assertTrue(RazedVillages.eligible("ctov:small/village_desert", true, Pattern.compile("^ctov:")));
    }

    @Test void cliffVillagesCanBeOverlayRazedExceptTheIllagerVariant() {
        assertTrue(RazedVillages.eligibleOwned("tradewind_cliff_villages:rugged_terrace", true));
        assertTrue(RazedVillages.eligibleOwned("tradewind_cliff_villages:rugged_gorge", true));
        assertFalse(RazedVillages.eligibleOwned("tradewind_cliff_villages:rugged_gorge_illager_razed", true));
        assertTrue(RazedVillages.eligibleOwned("tradewind_canal_villages:canal_town", true));
    }

    @Test void inhabitantPieces() {
        assertTrue(RazedVillages.inhabitant("Single[Left[minecraft:village/plains/villagers/unemployed]]"));
        assertTrue(RazedVillages.inhabitant("Single[Left[minecraft:village/common/iron_golem]]"));
        assertTrue(RazedVillages.inhabitant("Single[Left[minecraft:village/plains/zombie/villagers/nitwit]]"));
        assertFalse(RazedVillages.inhabitant("Single[Left[minecraft:village/plains/zombie/houses/zombie_plains_small_house_1]]"));
        assertFalse(RazedVillages.inhabitant("Single[Left[minecraft:village/plains/houses/plains_small_house_1]]"));
        assertFalse(RazedVillages.inhabitant("Single[Left[minecraft:village/common/animals/cat_black]]"));
        assertFalse(RazedVillages.inhabitant("Single[Left[minecraft:village/plains/streets/straight_01]]"));
    }

    @Test void razeRulesStillRuinTheseBuildings() {
        int removed = 0;
        for (int i = 0; i < 2000; i++)
            if (RuinRules.razeAct(RazedVillages.ruinSeed(9L, 3, 4), i, 70, i, RuinRules.Family.PLANKS, 6, RuinRules.RUINED, RuinRules.Climate.TEMPERATE) != RuinRules.Act.KEEP) removed++;
        assertTrue(removed > 200, "razed rules must change blocks, got " + removed);
    }

    @Test void portsIdsNeverEligible() {
        java.util.regex.Pattern all = java.util.regex.Pattern.compile(".*");
        org.junit.jupiter.api.Assertions.assertFalse(RazedVillages.eligible("tradewind_harbor_villages:harbor", true, all));
        org.junit.jupiter.api.Assertions.assertTrue(RazedVillages.eligible("minecraft:village_plains", true, all));
    }
}
