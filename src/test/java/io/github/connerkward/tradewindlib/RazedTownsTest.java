package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class RazedTownsTest {
    static final Pattern ALL = Pattern.compile(".*");

    @Test void ordinaryVillageFollowsShareAndMaster() {
        int n = 0;
        for (int i = 0; i < 4000; i++) if (RazedTowns.decide(true, 0.25, ALL, null, true, 7L, i, -i, "minecraft:village_plains")) n++;
        assertEquals(0.25, n / 4000.0, 0.03);
        for (int i = 0; i < 300; i++) assertFalse(RazedTowns.decide(false, 1.0, ALL, null, true, 7L, i, i, "minecraft:village_plains"), "master off");
        assertFalse(RazedTowns.decide(true, 1.0, ALL, null, false, 7L, 1, 1, "minecraft:village_plains"), "not village tagged");
    }

    @Test void portTownsAreRazedLessOften() {
        int ord = 0, port = 0, total = 20000;
        for (int i = 0; i < total; i++) {
            if (RazedTowns.decide(true, 0.25, 0.2, ALL, null, true, 7L, i % 141, i / 141, "minecraft:village_plains")) ord++;
            if (RazedTowns.decide(true, 0.25, 0.2, ALL, null, true, 7L, i % 141, i / 141, "mr_tidal_towns:tidal_village")) port++;
        }
        assertEquals(0.25, ord / (double) total, 0.02);
        assertEquals(0.05, port / (double) total, 0.015);
        assertTrue(RazedVillages.portTown("tradewind_harbor_villages:port_town"));
        assertTrue(RazedVillages.portTown("joshie:village_ocean"));
        assertFalse(RazedVillages.portTown("minecraft:village_plains"));
        assertEquals(0.0, RazedVillages.effectiveShare("x:harbor_town", 0.25, 0.0));
        assertEquals(0.25, RazedVillages.effectiveShare("x:harbor_town", 0.25, 1.0));
    }

    @Test void perModFlagGatesItsStructures() {
        RazedTowns.registerOwner("test_mod_a:", () -> true);
        RazedTowns.registerOwner("test_mod_b:", () -> false);
        RazedTowns.registerOwner("test_mod_a:special", () -> false);   // longest prefix wins
        assertEquals(Boolean.TRUE, RazedTowns.ownerFlag("test_mod_a:village"));
        assertEquals(Boolean.FALSE, RazedTowns.ownerFlag("test_mod_b:village"));
        assertEquals(Boolean.FALSE, RazedTowns.ownerFlag("test_mod_a:special_one"));
        assertNull(RazedTowns.ownerFlag("minecraft:village_plains"));
        for (int i = 0; i < 200; i++) {
            assertTrue(RazedTowns.decide(true, 1.0, ALL, true, false, 3L, i, i, "test_mod_a:village"), "flag on razes at share 1 (owned ids need no village tag)");
            assertFalse(RazedTowns.decide(true, 1.0, ALL, false, true, 3L, i, i, "test_mod_b:village"), "flag off never razes");
        }
        assertFalse(RazedTowns.decide(true, 1.0, ALL, true, true, 3L, 1, 1, "test_mod_a:village_razed"), "already razed variants are left alone");
    }

    @Test void isRazedStartIsDeterministicAndUsesOwnerFlags() {
        RazedTowns.overrideSettings(new RazedTowns.Settings() {
            public boolean master() { return true; }
            public double share() { return 1.0; }
            public Pattern ids() { return ALL; }
            public double camp() { return 0; }
        });
        try {
            RazedTowns.registerOwner("test_mod_c:", () -> false);
            assertTrue(RazedTowns.isRazedStart(5L, 1, 2, "minecraft:village_desert"));
            assertTrue(RazedTowns.isRazedStart(5L, 1, 2, null));
            assertFalse(RazedTowns.isRazedStart(5L, 1, 2, "test_mod_c:town"), "its flag is off");
            assertEquals(RazedTowns.isRazedStart(5L, 9, 9, "minecraft:village_taiga"), RazedTowns.isRazedStart(5L, 9, 9, "minecraft:village_taiga"));
        } finally { RazedTowns.overrideSettings(null); }
    }

    @Test void addonChoosesRuinTemplateOnlyWhenFlagOnAndStartRazed() {
        assertTrue(RazedTowns.addonRuined(true, true));
        assertFalse(RazedTowns.addonRuined(false, true), "flag off: intact even in a razed town");
        assertFalse(RazedTowns.addonRuined(true, false), "intact town: intact add-on");
    }

    @Test void createMachineryIsNotKept() {
        assertEquals(CreateRuin.Fate.REMOVE, CreateRuin.fate("create:windmill_bearing", 1L, 1, 2, 3));
        assertEquals(CreateRuin.Fate.REMOVE, CreateRuin.fate("create:white_sail", 1L, 1, 2, 3));
        assertEquals(CreateRuin.Fate.REMOVE, CreateRuin.fate("create:large_water_wheel", 1L, 1, 2, 3));
        assertEquals(CreateRuin.Fate.KEEP, CreateRuin.fate("minecraft:oak_planks", 1L, 1, 2, 3));
        int stub = 0;
        for (int i = 0; i < 1000; i++) { var f = CreateRuin.fate("create:shaft", 9L, i, 5, -i); assertNotEquals(CreateRuin.Fate.KEEP, f); if (f == CreateRuin.Fate.INERT) stub++; }
        assertEquals(CreateRuin.STUB_SHARE, stub / 1000.0, 0.06);
    }

    @Test void addOnFlagsDefaultOnAndFollowTheirMod() {
        assertTrue(TownAddons.millRazedOn());
        assertTrue(TownAddons.drawbridgeRazedOn());
        TownAddons.registerMillRazed(() -> false);
        TownAddons.registerDrawbridgeRazed(() -> false);
        try {
            assertFalse(TownAddons.millRazedOn(), "water wheel flag off: its mill stays intact in a razed town");
            assertFalse(TownAddons.drawbridgeRazedOn());
        } finally { TownAddons.registerMillRazed(null); TownAddons.registerDrawbridgeRazed(null); }
        assertTrue(TownAddons.millRazedOn());
    }
}
