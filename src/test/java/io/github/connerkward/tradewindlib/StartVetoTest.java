package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class StartVetoTest {
    @Test void oceanAdjacent() {
        assertTrue(StartVeto.oceanNearby(0, 0, 16, (x, z) -> x >= 12));
        assertFalse(StartVeto.oceanNearby(0, 0, 16, (x, z) -> x >= 30));
        assertFalse(StartVeto.oceanNearby(0, 0, 16, (x, z) -> false));
    }
    @Test void floatDecision() {
        // dry land
        assertFalse(StartVeto.floatsOnWater(0, 0, 16, (x, z) -> 70, (x, z) -> 69));
        // deep centre
        assertTrue(StartVeto.floatsOnWater(0, 0, 16, (x, z) -> 63, (x, z) -> 50));
        // exactly 2 deep is fine
        assertFalse(StartVeto.floatsOnWater(0, 0, 16, (x, z) -> 64, (x, z) -> 62));
        // dry centre, one wet corner: ok; two wet corners: reject
        assertFalse(StartVeto.floatsOnWater(0, 0, 16, (x, z) -> 70, (x, z) -> (x == -16 && z == -16) ? 50 : 69));
        assertTrue(StartVeto.floatsOnWater(0, 0, 16, (x, z) -> 70, (x, z) -> (x == -16) ? 50 : 69));
    }
    @Test void allowList() {
        Pattern p = Pattern.compile("(tradewind_canal_villages:|port|pirate|ship|wreck|ocean|tidal|boardwalk)");
        assertTrue(StartVeto.matches(p, "joshie:village_ocean"));
        assertTrue(StartVeto.matches(p, "tradewind_canal_villages:canal_town"));
        assertFalse(StartVeto.matches(p, "kingsandmonsters:ogre_outpost_plains"));
    }

    // ---- MM-D525 lost-city rule ----
    @Test void cityFootprint() {
        // city = the 2x2 chunks at (5..6, 5..6)
        java.util.function.BiPredicate<Integer, Integer> city = (x, z) -> x >= 5 && x <= 6 && z >= 5 && z <= 6;
        assertTrue(StartVeto.touchesCity(6, 6, 9, 9, city));      // corner chunk touches
        assertTrue(StartVeto.touchesCity(0, 0, 20, 20, city));    // box swallows the city
        assertFalse(StartVeto.touchesCity(7, 5, 9, 9, city));     // adjacent, not touching
        assertFalse(StartVeto.touchesCity(-4, -4, 4, 4, city));
        assertTrue(StartVeto.touchesCity(5, 5, 5, 5, city));
        assertFalse(StartVeto.touchesCity(1, 1, 0, 0, city));     // empty box
    }
    @Test void undergroundOnly() {
        var S = net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES;
        var U = net.minecraft.world.level.levelgen.GenerationStep.Decoration.UNDERGROUND_STRUCTURES;
        assertTrue(StartVeto.undergroundOnly(U, 200, () -> { throw new AssertionError("step decides"); }));
        assertTrue(StartVeto.undergroundOnly(net.minecraft.world.level.levelgen.GenerationStep.Decoration.STRONGHOLDS, 200, () -> 0));
        assertTrue(StartVeto.undergroundOnly(S, 20, () -> 70));    // ancient city style: box far below the surface
        assertFalse(StartVeto.undergroundOnly(S, 70, () -> 70));
        assertFalse(StartVeto.undergroundOnly(S, 67, () -> 70));   // within the 4-block margin: surface structure
    }
    @Test void lostCityDecisionAndExemptions() {
        java.util.function.BooleanSupplier no = () -> false, yes = () -> true;
        java.util.function.BooleanSupplier boom = () -> { throw new AssertionError("must not be evaluated"); };
        // plain surface structure over a city: vetoed, named lost-city
        String why = StartVeto.decideLostCity(true, false, no, yes);
        assertNotNull(why);
        assertEquals("lost-city", StartVeto.rule(why));
        // not over a city: kept
        assertNull(StartVeto.decideLostCity(true, false, no, no));
        // avoid-list structure (the city moves away from it): kept, nothing else consulted
        assertNull(StartVeto.decideLostCity(true, true, boom, boom));
        // underground-only: kept even over a city, the footprint is never looked up
        assertNull(StartVeto.decideLostCity(true, false, yes, boom));
        // switched off / lostcities-fixes absent
        assertNull(StartVeto.decideLostCity(false, false, boom, boom));
    }
    @Test void lostCityDeterministic() {
        java.util.function.BiPredicate<Integer, Integer> city = (x, z) -> Math.floorMod(x * 31 + z * 17, 7) == 0;
        boolean first = StartVeto.touchesCity(-3, 2, 4, 9, city);
        for (int i = 0; i < 50; i++) assertEquals(first, StartVeto.touchesCity(-3, 2, 4, 9, city));
    }
    @Test void absentLinkNeverVetoes() {
        // no lostcities-fixes on the test classpath: the soft link answers "no city" and "disabled"
        assertFalse(LostCityLink.available());
        assertFalse(LostCityLink.enabled());
        assertFalse(LostCityLink.isCityChunk(null, 0, 0));
        assertFalse(LostCityLink.exemptId("minecraft:village_plains"));
    }
}

class MajorSpacingTest {
    private static MajorSpacing.Entry e(int pri, int salt, String id, boolean ug) { return new MajorSpacing.Entry(pri, salt, id, ug); }
    @Test void higherPriorityWins() {
        var village = e(0, 5, "v", false); var temple = e(7, 1, "legendary_monsters:cloudy_temple", false);
        assertTrue(MajorSpacing.veto(temple, java.util.List.of(new MajorSpacing.Rival(village, 8)), 12, 6));
        assertFalse(MajorSpacing.veto(village, java.util.List.of(new MajorSpacing.Rival(temple, 8)), 12, 6));
    }
    @Test void outOfRangeAndUnderground() {
        var a = e(7, 1, "a", false); var b = e(0, 1, "b", false); var u = e(0, 1, "u", true);
        assertFalse(MajorSpacing.veto(a, java.util.List.of(new MajorSpacing.Rival(b, 12)), 12, 6));
        assertTrue(MajorSpacing.veto(a, java.util.List.of(new MajorSpacing.Rival(b, 11)), 12, 6));
        assertTrue(MajorSpacing.veto(a, java.util.List.of(new MajorSpacing.Rival(u, 5)), 12, 6));
        assertFalse(MajorSpacing.veto(a, java.util.List.of(new MajorSpacing.Rival(u, 6)), 12, 6));
    }
    @Test void tieBreakExactlyOneSurvives() {
        var x = e(3, 10, "x", false); var y = e(3, 20, "y", false);
        boolean vx = MajorSpacing.veto(x, java.util.List.of(new MajorSpacing.Rival(y, 4)), 12, 6);
        boolean vy = MajorSpacing.veto(y, java.util.List.of(new MajorSpacing.Rival(x, 4)), 12, 6);
        assertTrue(vx ^ vy);
        assertFalse(vx);
        var z = e(3, 10, "z", false); // same salt: id decides
        assertTrue(MajorSpacing.veto(z, java.util.List.of(new MajorSpacing.Rival(x, 4)), 12, 6) ^ MajorSpacing.veto(x, java.util.List.of(new MajorSpacing.Rival(z, 4)), 12, 6));
    }
    @Test void priority() {
        var p = MajorSpacing.compile(java.util.List.of("village", "^legendary_monsters:"));
        assertEquals(0, MajorSpacing.priority(p, "minecraft:village_plains"));
        assertEquals(1, MajorSpacing.priority(p, "legendary_monsters:cloudy_temple"));
        assertEquals(-1, MajorSpacing.priority(p, "minecraft:igloo"));
    }

    @Test void decideOrdersRulesAndIsLazy() {
        java.util.function.BooleanSupplier no = () -> false, yes = () -> true;
        java.util.function.BooleanSupplier boom = () -> { throw new AssertionError("must not be evaluated"); };
        assertNull(StartVeto.decide(no, no, false, boom, no, 4, 16));
        assertTrue(StartVeto.decide(yes, boom, false, boom, boom, 4, 16).contains("kept"));
        assertTrue(StartVeto.decide(no, yes, true, boom, boom, 4, 16).contains("spacing"));
        // ocean-adjacent listed: decision ends there, the float test is never consulted
        assertNull(StartVeto.decide(no, no, true, yes, boom, 4, 16));
        assertTrue(StartVeto.decide(no, no, true, no, boom, 4, 16).contains("no ocean"));
        assertTrue(StartVeto.decide(no, no, false, boom, yes, 4, 16).contains("float"));
    }

    @Test void ruleNamesCoverEveryReason() {
        java.util.function.BooleanSupplier no = () -> false, yes = () -> true;
        assertEquals("keep buffer", StartVeto.rule(StartVeto.decide(yes, no, false, no, no, 4, 16)));
        assertEquals("major spacing", StartVeto.rule(StartVeto.decide(no, yes, false, no, no, 4, 16)));
        assertEquals("ocean-adjacent", StartVeto.rule(StartVeto.decide(no, no, true, no, no, 4, 16)));
        assertEquals("noFloat", StartVeto.rule(StartVeto.decide(no, no, false, no, yes, 4, 16)));
    }

    @Test void blockerNamesTheRival() {
        var own = e(3, 10, "own", false);
        var r = new MajorSpacing.Rival(e(0, 1, "rival", false), 2);
        assertEquals("rival", MajorSpacing.blocker(own, java.util.List.of(r), 4, 4).entry().id());
        assertNull(MajorSpacing.blocker(own, java.util.List.of(new MajorSpacing.Rival(e(0, 1, "rival", false), 9)), 4, 4));
    }
    @Test void siteProblem() {
        // flat dry
        assertNull(StartVeto.siteProblem(0, 0, 64, 63, 40, 0.3, (x, z) -> 70, (x, z) -> 70));
        // mountain flank: 60 blocks of relief
        assertNotNull(StartVeto.siteProblem(0, 0, 64, 63, 40, 0.3, (x, z) -> 70 + x / 2, (x, z) -> 70 + x / 2));
        // gentle slope, 30 blocks: kept
        assertNull(StartVeto.siteProblem(0, 0, 64, 63, 40, 0.3, (x, z) -> 70 + x / 4, (x, z) -> 70 + x / 4));
        // a lake over the west 2 of 5 columns of the grid (40%): vetoed; a pond over 1 of 5 (20%): kept
        assertNotNull(StartVeto.siteProblem(0, 0, 64, 63, 40, 0.3, (x, z) -> x < -10 ? 50 : 70, (x, z) -> x < -10 ? 63 : 70));
        assertNull(StartVeto.siteProblem(0, 0, 64, 63, 40, 0.3, (x, z) -> x < -40 ? 50 : 70, (x, z) -> x < -40 ? 63 : 70));
    }
}
