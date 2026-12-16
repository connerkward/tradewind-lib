package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** StyleRules.java must derive exactly what the studio's rules.js derives (tools/bridge-lookdev/rules-fixture.json, written by rules-fixture.mjs). */
class StyleRulesTest {
    @Test void matchesTheStudioResolver() throws Exception {
        StyleRules sr;
        try (Reader in = new java.io.InputStreamReader(StyleRulesTest.class.getResourceAsStream("/tradewind/bridge_look.json"), StandardCharsets.UTF_8)) { sr = StyleRules.read(in); }
        JsonArray cases;
        try (Reader in = new java.io.InputStreamReader(StyleRulesTest.class.getResourceAsStream("/rules-fixture.json"), StandardCharsets.UTF_8)) { cases = JsonParser.parseReader(in).getAsJsonArray(); }
        assertTrue(cases.size() > 1000, "fixture has " + cases.size() + " cases");
        int n = 0;
        for (JsonElement e : cases) {
            JsonArray in = e.getAsJsonArray().get(0).getAsJsonArray(), want = e.getAsJsonArray().get(1).getAsJsonArray();
            StyleRules.Context c = new StyleRules.Context(in.get(0).getAsString(), null, in.get(1).getAsString(), in.get(2).getAsString(),
                    in.get(3).getAsString(), in.get(4).getAsString(), in.get(5).getAsString());
            StyleRules.Look l = sr.derive(c, in.get(6).getAsDouble(), in.get(7).getAsDouble());
            String got = String.join("|", l.kind(), l.scale(), l.palette(), l.climate(), String.valueOf(l.moss()), String.valueOf(l.cracked()), l.wallTier(),
                    String.valueOf(l.wallHeight()), String.valueOf(l.portMaxTier()), String.valueOf(l.pierRows()), String.valueOf(l.cutwater()),
                    String.valueOf(l.towerHeight()), String.valueOf(l.gatehouses()));
            String exp = String.join("|", want.get(0).getAsString(), want.get(1).getAsString(), want.get(2).getAsString(), want.get(3).getAsString(),
                    String.valueOf(want.get(4).getAsDouble()), String.valueOf(want.get(5).getAsDouble()), want.get(6).getAsString(),
                    String.valueOf(want.get(7).getAsInt()), String.valueOf(want.get(8).getAsInt()), String.valueOf(want.get(9).getAsInt()),
                    String.valueOf(want.get(10).getAsInt()), String.valueOf(want.get(11).getAsInt()), String.valueOf(want.get(12).getAsInt()));
            assertEquals(exp, got, "case " + in);
            n++;
        }
        assertEquals(cases.size(), n);
    }

    @Test void spotChecks() throws Exception {
        StyleRules sr;
        try (Reader in = new java.io.InputStreamReader(StyleRulesTest.class.getResourceAsStream("/tradewind/bridge_look.json"), StandardCharsets.UTF_8)) { sr = StyleRules.read(in); }
        assertEquals("chinese", sr.pickKind(new StyleRules.Context("suzhou", null, "village", "river", "flat", "intact", "normal"), 0.99));
        StyleRules.Context tg = new StyleRules.Context("ctov_taiga", null, "village", "river", "flat", "intact", "normal");   // MM-261: taiga keeps the covered bridge, in its own palette
        assertEquals("chinese", sr.pickKind(tg, 0.999));
        assertEquals("ctov_taiga", sr.derive(tg, 0.999, 7).palette());
        for (String pal : new String[]{"plains", "snowy", "ctov_savanna", "ctov_jungle", "ctov_swamp", "desert", "ctov_mesa"})
            for (String size : new String[]{"hamlet", "village", "town"})
                for (String water : new String[]{"river", "wide"})
                    for (double roll = 0.0; roll < 1.0; roll += 0.01)
                        assertNotEquals("chinese", sr.pickKind(new StyleRules.Context(pal, null, size, water, "flat", "intact", "normal"), roll), pal + size + water + roll);
        assertEquals("suzhou", sr.derive(new StyleRules.Context("suzhou", null, "village", "river", "flat", "intact", "normal"), 0.5, 7).palette());
        assertEquals("arch", sr.pickKind(new StyleRules.Context("plains", null, "hamlet", "wide", "flat", "intact", "normal"), 0.6));
        assertEquals("canal", sr.pickKind(new StyleRules.Context("plains", null, "city", "canal", "flat", "intact", "normal"), 0.5));
        assertEquals("none", sr.pickKind(new StyleRules.Context("plains", null, "town", "river", "flat", "razed", "normal"), 0.5));
        assertEquals("dry", sr.climateOf("ctov_mesa", null));
        assertEquals("wet", sr.climateOf("plains", "minecraft:swamp"));
        assertEquals("stone_bricks", sr.masonryStone("deepslate_bricks"));
        assertEquals("cobblestone", sr.masonryStone("cobblestone"));
        assertEquals("village", sr.sizeOf(30));
        assertEquals("wide", sr.waterOf(36));
        StyleRules.Look dry = sr.derive(new StyleRules.Context("desert", null, "town", "river", "flat", "razed", "normal"), 0.5, 7);
        assertEquals(0.0, dry.moss(), "no moss in a dry climate, razed or not");
        assertTrue(dry.cracked() > 0.3);
    }
}
