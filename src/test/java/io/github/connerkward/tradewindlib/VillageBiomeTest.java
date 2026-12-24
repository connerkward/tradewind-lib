package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/** The two-biome village rule (MM-D587): scores of vanilla biomes from their real colours, and the choice. */
class VillageBiomeTest {
    private static VillageBiomes.Colours vanilla(String id) {
        // grass, foliage, water as the client draws them (colour maps sampled at the biome's climate; overrides from the biome JSON)
        return switch (id) {
            case "plains" -> new VillageBiomes.Colours(0x91BD59, 0x77AB2F, 0x3F76E4);
            case "meadow" -> new VillageBiomes.Colours(0x83BB6E, 0x64A948, 0x0E4ECF);
            case "forest" -> new VillageBiomes.Colours(0x79C05A, 0x59AE30, 0x3F76E4);
            case "taiga" -> new VillageBiomes.Colours(0x86B783, 0x68A464, 0x287082);
            case "old_growth_pine_taiga" -> new VillageBiomes.Colours(0x86B87F, 0x68A55F, 0x287082);
            case "dark_forest" -> new VillageBiomes.Colours((0x79C05A & 0xFEFEFE) + 0x28340A >> 1, 0x59AE30, 0x3F76E4);
            case "swamp" -> new VillageBiomes.Colours(0x5B5748, 0x6A7039, 0x617B64);
            case "jungle" -> new VillageBiomes.Colours(0x59C93C, 0x30BB0B, 0x3F76E4);
            case "savanna" -> new VillageBiomes.Colours(0xBFB755, 0xAEA42A, 0x3F76E4);
            case "desert" -> new VillageBiomes.Colours(0xBFB755, 0xAEA42A, 0x32A598);
            default -> throw new IllegalArgumentException(id);
        };
    }

    private static final ToDoubleFunction<String> SCORE = id -> vanilla(id.replace("minecraft:", "")).score();

    @Test void swampIsDarkerThanPlainsByMore() {
        assertTrue(vanilla("swamp").score() < vanilla("dark_forest").score());
        assertTrue(vanilla("dark_forest").score() < vanilla("plains").score() - 0.1);
        assertTrue(vanilla("swamp").score() < vanilla("plains").score() - 0.2);
    }

    @Test void plainsAndMeadowAreTooCloseToFlip() {
        assertTrue(Math.abs(vanilla("plains").score() - vanilla("meadow").score()) < VillageBiomes.Params.DEFAULT.margin());
    }

    @Test void taigaCountsAsDarkerThanPlains() {
        assertTrue(vanilla("plains").score() - vanilla("taiga").score() >= VillageBiomes.Params.DEFAULT.margin());
    }

    private static String choose(Map<String, Integer> c, String start, java.util.function.Predicate<String> ok) {
        return VillageBiomes.choose(c, start, SCORE, ok, VillageBiomes.Params.DEFAULT);
    }

    @Test void plainsSwampEdgeBecomesSwamp() {
        assertEquals("minecraft:swamp", choose(Map.of("minecraft:plains", 60, "minecraft:swamp", 40), "minecraft:plains", id -> true));
    }

    @Test void startAlreadyTheDarkerStays() {
        assertEquals("minecraft:swamp", choose(Map.of("minecraft:plains", 60, "minecraft:swamp", 40), "minecraft:swamp", id -> true));
    }

    @Test void oneBiomeChangesNothing() {
        assertEquals("minecraft:plains", choose(Map.of("minecraft:plains", 100), "minecraft:plains", id -> true));
    }

    @Test void aSliverDoesNotCount() {
        assertEquals("minecraft:plains", choose(Map.of("minecraft:plains", 95, "minecraft:swamp", 5), "minecraft:plains", id -> true));
    }

    @Test void noVillageTypeForItMeansNoChange() {
        assertEquals("minecraft:plains", choose(Map.of("minecraft:plains", 60, "minecraft:swamp", 40), "minecraft:plains", id -> !id.endsWith("swamp")));
    }

    @Test void differentGroundIsLeftAlone() {
        assertEquals("minecraft:desert", choose(Map.of("minecraft:desert", 50, "minecraft:plains", 50), "minecraft:desert", id -> true));
        assertEquals("minecraft:plains", choose(Map.of("minecraft:desert", 50, "minecraft:plains", 50), "minecraft:plains", id -> true));
        VillageBiomes.Params cross = new VillageBiomes.Params(48, 0.15, 0.025, true, 16, 4);
        assertEquals("minecraft:plains", VillageBiomes.choose(Map.of("minecraft:desert", 50, "minecraft:plains", 50), "minecraft:desert", SCORE, id -> true, cross));
    }

    @Test void darkestOfThree() {
        Map<String, Integer> c = new HashMap<>(Map.of("minecraft:plains", 40, "minecraft:dark_forest", 30, "minecraft:swamp", 30));
        assertEquals("minecraft:swamp", choose(c, "minecraft:plains", id -> true));
        assertEquals("minecraft:dark_forest", choose(c, "minecraft:plains", id -> !id.endsWith("swamp")));
    }

    @Test void families() {
        assertEquals("grass", VillageBiomes.family("minecraft:swamp"));
        assertEquals("grass", VillageBiomes.family("minecraft:old_growth_pine_taiga"));
        assertEquals("sand", VillageBiomes.family("minecraft:desert"));
        assertEquals("snow", VillageBiomes.family("minecraft:snowy_taiga"));
        assertEquals("terracotta", VillageBiomes.family("minecraft:eroded_badlands"));
    }

    @Test void repaintFadesFromFullToNothing() {
        VillageBiomes.Params p = VillageBiomes.Params.DEFAULT;
        assertEquals(1, VillageBiomes.repaintWeight(0, p));
        assertEquals(1, VillageBiomes.repaintWeight(p.repaintFull(), p));
        assertEquals(0.5, VillageBiomes.repaintWeight((p.repaintFull() + p.repaintMargin()) / 2.0, p), 1e-9);
        assertEquals(0, VillageBiomes.repaintWeight(p.repaintMargin(), p));
    }

    @Test void hashIsStableAndSpreads() {
        assertEquals(VillageBiome.hash(7, 3, 4), VillageBiome.hash(7, 3, 4));
        int below = 0;
        for (int i = 0; i < 1000; i++) if (VillageBiome.hash(7, i, i * 3) < 0.25) below++;
        assertTrue(below > 200 && below < 300, "share below .25: " + below);
    }

    @Test void colourMapMatchesTheClientAtVanillaClimates() {
        // plains (0.8, 0.4): 0x91BD59 grass, 0x77AB2F foliage; savanna (2.0 -> 1, 0): the hot dry corner
        assertChannels(0x91BD59, VillageBiome.lerpMap(VillageBiome.GRASS_MAP, 0.8, 0.4), 2);
        assertChannels(0x77AB2F, VillageBiome.lerpMap(VillageBiome.FOLIAGE_MAP, 0.8, 0.4), 2);
        assertChannels(0xBFB755, VillageBiome.lerpMap(VillageBiome.GRASS_MAP, 2.0, 0.0), 2);
        assertChannels(0x80B497, VillageBiome.lerpMap(VillageBiome.GRASS_MAP, 0.0, 0.5), 2);
        assertChannels(0x59C93C, VillageBiome.lerpMap(VillageBiome.GRASS_MAP, 0.95, 0.9), 2);
    }

    private static void assertChannels(int want, int got, int tol) {
        for (int sh = 16; sh >= 0; sh -= 8) assertTrue(Math.abs((want >> sh & 255) - (got >> sh & 255)) <= tol, String.format("want %06X got %06X", want, got));
    }
}
