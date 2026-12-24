package io.github.connerkward.tradewindlib;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.connerkward.tradewindlib.BridgeGen.Cell;
import io.github.connerkward.tradewindlib.BridgeGen.Grid;
import io.github.connerkward.tradewindlib.BridgeKit.*;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** MM-D758 rules over every palette, water width 1..24, bank height, use and role; the creekside landmark against a file exported from the Python builder. */
class BridgeKitTest {
    static final int BANK_ROWS = 14;

    static int[] crossing(int water, int bank, int rows) {
        int[] t = new int[rows + water + rows];
        for (int s = 0; s < t.length; s++) t[s] = s < rows || s >= rows + water ? bank : (s == rows || s == rows + water - 1 ? -1 : -2);
        return t;
    }

    static List<String> palettes() throws Exception {
        List<String> out = new ArrayList<>();
        try (var st = Files.list(Path.of(BridgeKitTest.class.getResource("/tradewind/palettes/plains.json").toURI()).getParent())) {
            st.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json") && !n.startsWith("_")).sorted().forEach(n -> out.add(n.substring(0, n.length() - 5)));
        }
        return out;
    }

    static Palette pal(String name) { return Palette.of(Palettes.roles(name)); }

    static BridgeKit.Result make(int[] top, Palette p, double grand, Use use, Role role, LandmarkStyle lm) {
        return BridgeKit.build(new Request(top, p, grand, use, role, lm, 7, 100, 62, 40));
    }

    static boolean solid(Cell c) { return c != null && !c.air(); }
    static boolean passable(String id) { return id.endsWith("_fence") || id.endsWith("_wall") || id.endsWith("torch") || id.endsWith("lantern"); }

    /** standing surface of a column: top face of the highest solid cell (bottom slab: half a block lower); the bank itself where nothing was placed; NaN over water without a deck */
    static double surface(Grid g, int[] top, int u, int s) {
        for (int y = top[s] + 12; y > top[s]; y--) {
            Cell c = g.get(u, s, y);
            if (!solid(c) || passable(c.id())) continue;
            return c.id().endsWith("_slab") && "bottom".equals(c.prop("type")) ? y + .5 : y + 1;
        }
        return top[s] < 0 ? Double.NaN : top[s] + 1;
    }

    /** {highest walking surface over the water, volume of the box round the span over the water: clear width x water rows x highest cell} */
    static double[] tallAndMass(Grid g, int[] top, int wa, int wb, int clear) {
        double[] tall = {0}, hi = {0};
        for (int s = wa; s <= wb; s++) tall[0] = Math.max(tall[0], surface(g, top, 1, s));
        g.each((u, s, y, c) -> { if (!c.air() && s >= wa && s <= wb) hi[0] = Math.max(hi[0], y + 1); });
        return new double[]{tall[0], clear * (wb - wa + 1) * hi[0]};
    }

    static void rules(String what, int[] top, BridgeKit.Result r, Use use) {
        assertTrue(r.ok(), what + ": refused: " + r.refusal());
        Grid g = r.grid();
        int wa = -1, wb = -1;
        for (int s = 0; s < top.length; s++) if (top[s] < 0) { if (wa < 0) wa = s; wb = s; }
        int head = use == Use.HORSE ? 3 : 2;
        assertTrue(r.clear() >= (use == Use.HORSE ? 4 : 2), what + ": too narrow for " + use + ": " + r.clear());
        // the deck, bank to bank, per walking column
        for (int u = 1; u <= r.clear(); u++) {
            double prev = Double.NaN;
            for (int s = 0; s < top.length; s++) {
                double h = surface(g, top, u, s);
                assertFalse(Double.isNaN(h), what + ": no deck at u" + u + " row " + s);
                if (s > 0) assertTrue(Math.abs(h - prev) <= 1, what + ": step " + (h - prev) + " at u" + u + " row " + s);
                prev = h;
                for (int k = 0; k < head; k++) {
                    Cell c = g.get(u, s, (int) Math.ceil(h) + k);
                    assertTrue(c != null && c.air(), what + ": no head room at u" + u + " row " + s + " y" + ((int) Math.ceil(h) + k) + " " + c);
                }
            }
        }
        // feet on both banks: the deck's foot rows rest on the ground, solid down to it
        for (int s : new int[]{wa - 1, wb + 1}) for (int u = 1; u <= r.clear(); u++) {
            double h = surface(g, top, u, s);
            for (int y = top[s] + 1; y < Math.ceil(h); y++) assertTrue(solid(g.get(u, s, y)), what + ": foot floats at u" + u + " row " + s + " y" + y);
        }
        // nothing at or under the real ground except slim piers on the bed; the water keeps its width
        int pierRows = 0, run = 0, maxRun = 0;
        for (int s = 0; s < top.length; s++) for (int u = 0; u <= r.clear() + 1; u++) for (int y = top[s] - 3; y <= top[s]; y++)
            assertNull(g.get(u, s, y), what + ": wrote into the ground at u" + u + " row " + s + " y" + y);
        for (int s = wa; s <= wb; s++) {
            boolean pier = false;
            for (int u = 0; u <= r.clear() + 1; u++) for (int y = top[s] + 1; y <= 0; y++) if (solid(g.get(u, s, y))) pier = true;
            if (pier) { pierRows++; run++; maxRun = Math.max(maxRun, run); } else run = 0;
            if ((r.form().equals(BridgeKit.ARCH) || r.form().equals(BridgeKit.LOWARCH)) && !pier)
                for (int u = 1; u <= r.clear(); u++) assertTrue(g.get(u, s, 1) != null && g.get(u, s, 1).air(), what + ": arch not open at u" + u + " row " + s);
        }
        assertTrue(maxRun <= 2, what + ": a pier " + maxRun + " rows thick");
        assertTrue(pierRows * 3 <= wb - wa + 1, what + ": " + pierRows + " pier rows in " + (wb - wa + 1) + " rows of water");
        g.each((u, s, y, c) -> {
            String id = c.id();
            assertTrue(id.startsWith("minecraft:") || id.equals("$x"), what + ": non-vanilla " + id);
            assertFalse(id.contains("wool") || id.contains("banner") || id.contains("scaffolding"), what + ": banned " + id);
            assertFalse(id.matches("minecraft:brick(s)?(_stairs|_slab|_wall)?"), what + ": red clay bricks " + id);
        });
    }

    @Test void everyPaletteOnTheKeyWidths() throws Exception {
        assertTrue(palettes().size() >= 20);
        assertTrue(matrix(palettes(), new int[]{1, 2, 3, 4, 5, 6, 8, 9, 12, 16, 17, 24}, new int[]{0, 2}, new double[]{0, .6}) > 1000);
    }

    @Test void everyWidthBankAndGrandOnThreePalettes() throws Exception {
        int[] all = new int[24]; for (int i = 0; i < 24; i++) all[i] = i + 1;
        assertTrue(matrix(List.of("plains", "desert", "ctov_taiga"), all, new int[]{0, 1, 2}, new double[]{0, .5, 1}) > 700);
    }

    static int matrix(List<String> names, int[] widths, int[] banks, double[] grands) throws Exception {
        int n = 0;
        for (String name : names) {
            Palette p = pal(name);
            for (int water : widths) for (int bank : banks) for (Use use : Use.values()) for (double grand : grands) {
                int[] top = crossing(water, bank, BANK_ROWS);
                BridgeKit.Result lm = make(top, p, grand, use, Role.LANDMARK, null);
                String what = name + " w" + water + " bank" + bank + " " + use + " grand" + grand;
                rules(what + " LANDMARK", top, lm, use);
                BridgeKit.Result od = make(top, p, grand, use, Role.ORDINARY, lm.style());
                rules(what + " ORDINARY", top, od, use);
                BridgeKit.Result od0 = make(top, p, grand, use, Role.ORDINARY, null);
                rules(what + " ORDINARY alone", top, od0, use);
                // the landmark is the centrepiece: the ordinary one is another form, lower, lighter, no wider
                assertNotEquals(lm.form(), od.form(), what + ": same form as the landmark");
                int wa = BANK_ROWS, wb = BANK_ROWS + water - 1;
                double[] a = tallAndMass(lm.grid(), top, wa, wb, lm.clear()), b = tallAndMass(od.grid(), top, wa, wb, od.clear());
                assertTrue(b[0] <= a[0] && (bank > 1 || b[0] < a[0]), what + ": ordinary " + od.form() + " is not lower (" + b[0] + " vs " + a[0] + ")");
                assertTrue(b[1] < a[1], what + ": ordinary " + od.form() + " is not less massive (" + b[1] + " vs " + a[1] + ")");
                assertTrue(od.clear() <= lm.clear(), what + ": ordinary is wider");
                if (use == Use.FOOT && grand <= .5) assertTrue(od.clear() <= 3 && lm.clear() <= 3, what + ": foot bridge wider than 3");
                n++;
            }
        }
        return n;
    }

    @Test void horseBridgesCarryAWagon() throws Exception {
        for (int water = 1; water <= 24; water++) for (Role role : Role.values()) {
            int[] top = crossing(water, 0, BANK_ROWS);
            BridgeKit.Result r = make(top, pal("plains"), 0, Use.HORSE, role, null);
            assertTrue(r.clear() >= 4, role + " w" + water + " clear " + r.clear());
            BridgeKit.Result f = make(top, pal("plains"), 0, Use.FOOT, role, null);
            assertTrue(f.clear() <= 3 && f.clear() < r.clear(), "foot bridge " + f.clear() + " horse " + r.clear());
        }
    }

    @Test void refusesInsteadOfDiggingOrFilling() {
        Palette p = pal("plains");
        assertFalse(make(crossing(41, 0, BANK_ROWS), p, 0, Use.FOOT, Role.LANDMARK, null).ok());
        assertTrue(make(crossing(6, 0, 1), p, 0, Use.FOOT, Role.ORDINARY, null).refusal().contains("bank rows"));
        int[] two = {0, 0, 0, -1, -1, 0, 0, -1, -1, 0, 0, 0};
        assertTrue(make(two, p, 0, Use.FOOT, Role.ORDINARY, null).refusal().contains("one run"));
        int[] deep = crossing(6, 0, 6); deep[9] = -12;
        assertTrue(make(deep, p, 0, Use.FOOT, Role.ORDINARY, null).refusal().contains("deeper"));
        BridgeKit.Result tight = make(crossing(16, 0, 2), p, 0, Use.FOOT, Role.LANDMARK, null);
        assertFalse(tight.ok(), "a 16 wide arch on 2 bank rows must say it needs more");
        int need = BridgeKit.bankRowsNeeded(16, Use.FOOT, Role.LANDMARK, 0, null);
        assertTrue(need > 2 && make(crossing(16, 0, need), p, 0, Use.FOOT, Role.LANDMARK, null).ok(), "need " + need);
    }

    @Test void theBanksSetTheHeightsNotTheOtherWayRound() {
        // a high bank on one side, low on the other: the deck still walks bank to bank
        int[] top = crossing(8, 0, BANK_ROWS);
        for (int s = BANK_ROWS + 8; s < top.length; s++) top[s] = 3;
        for (Role role : Role.values()) rules("uneven " + role, top, make(top, pal("savanna"), .3, Use.FOOT, role, null), Use.FOOT);
    }

    @Test void bridgesAreBuiltUpWhereTheBankFallsAwayFromTheFoot() {
        for (int water : new int[]{3, 6, 12}) for (Role role : Role.values()) {
            int[] top = crossing(water, 0, BANK_ROWS);
            for (int i = 0; i < 4; i++) { top[BANK_ROWS - 1 - i] = i < 2 ? 2 : 0; top[BANK_ROWS + water + i] = i < 2 ? 2 : 0; }   // a 2 high lip at the water, flat behind it
            rules("lip " + role + " w" + water, top, make(top, pal("plains"), .3, Use.FOOT, role, null), Use.FOOT);
        }
    }

    // ---- the creekside landmark against the Python builder
    @Test void creeksideLandmarkMatchesThePythonBuilder() throws Exception {
        Palette py = new Palette("cobblestone", "mossy_cobblestone", "andesite", "stone", "oak_planks", "oak_log", "oak_slab", "oak_stairs", "oak_fence", "cobblestone_wall", "torch");
        JsonArray all;
        try (var in = getClass().getResourceAsStream("/bridge/creek_golden.json")) { all = JsonParser.parseReader(new InputStreamReader(in)).getAsJsonArray(); }
        assertEquals(24, all.size());
        int checked = 0;
        for (JsonElement e : all) {
            JsonObject o = e.getAsJsonObject();
            int[] top = new int[o.getAsJsonArray("top").size()];
            for (int i = 0; i < top.length; i++) top[i] = o.getAsJsonArray("top").get(i).getAsInt();
            int w = o.get("width").getAsInt();
            if (w == 24) continue;      // the Python deck dips into its own arch there (a hole); the kit raises it, the matrix test walks it
            BridgeKit.Result r = BridgeKit.build(new Request(top, py, 0, Use.FOOT, Role.LANDMARK, null, 5, o.get("xb").getAsInt() - 1, o.get("base").getAsInt(), o.get("za").getAsInt()));
            assertTrue(r.ok(), "stream " + w + ": " + r.refusal());
            assertEquals(w == 24 ? 24 : o.get("z1").getAsInt() - o.get("z0").getAsInt() - 1, java.util.stream.IntStream.of(top).filter(t -> t < 0).count());
            Map<Long, Cell> want = new java.util.HashMap<>();
            for (JsonElement be : o.getAsJsonArray("blocks")) {
                JsonArray b = be.getAsJsonArray();
                int u = b.get(0).getAsInt(), y = b.get(1).getAsInt(), s = b.get(2).getAsInt();
                if (y > top[s]) want.put(Grid.key(u, s, y), cell(b.get(3).getAsString()));
            }
            Grid g = r.grid();
            for (var en : want.entrySet()) assertEquals(en.getValue(), g.m.get(en.getKey()), "stream " + w + " cell " + en.getKey());
            g.each((u, s, y, c) -> { if (y > top[s]) assertTrue(want.containsKey(Grid.key(u, s, y)), "stream " + w + " extra " + u + "," + s + "," + y + " " + c); });
            checked += want.size();
        }
        assertTrue(checked > 10000, "compared " + checked);
    }

    static Cell cell(String py) {
        int i = py.indexOf('[');
        String id = i < 0 ? py : py.substring(0, i), props = "";
        if (i >= 0) {
            List<String> keep = new ArrayList<>();
            for (String kv : py.substring(i + 1, py.length() - 1).split(",")) {
                if (kv.startsWith("waterlogged") || kv.startsWith("shape=")) continue;
                if (kv.equals("facing=south")) kv = "facing=s+"; else if (kv.equals("facing=north")) kv = "facing=s-";
                keep.add(kv);
            }
            props = String.join(";", keep);
        }
        return BridgeGen.c(id, props);
    }
}
