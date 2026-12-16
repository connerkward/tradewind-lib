package io.github.connerkward.tradewindlib;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Context -> look: the bridge / wall / port style rules (docs/design/2026-12-09-context-style-rules.md), read from the shared table
 * {@code data/tradewind/bridge_look.json} (in this jar at /tradewind/bridge_look.json). Java twin of tools/bridge-lookdev/rules.js:
 * same rules, same order, the same derived values (StyleRulesTest checks it against rules-fixture.json). Pure logic, no game classes.
 *
 * <p>Context: palette (village style id), biome (may be null), size (hamlet|village|town|city), water (canal|river|wide), terrain
 * (flat|hill|gorge), condition (intact|razed), era (normal|ancient). Derived: kind, scale, palette, moss, cracked, wall tier + height,
 * port max tier; the scale's geometry numbers and the constants come with it.</p>
 */
public final class StyleRules {
    public record Context(String palette, String biome, String size, String water, String terrain, String condition, String era) {
        String get(String k) {
            return switch (k) {
                case "palette" -> palette; case "biome" -> biome == null ? "" : biome; case "size" -> size; case "water" -> water;
                case "terrain" -> terrain; case "condition" -> condition; case "era" -> era; default -> "";
            };
        }
    }

    /** The derived look. Geometry numbers are the scale's; deck height and channel are constants. wallHeight is -1 without a median. */
    public record Look(String kind, String scale, String palette, String climate, double moss, double cracked, double mossyShare,
                       String wallTier, int wallHeight, int wallHMin, int wallHMax, int towerUp, String wallCondition, int portMaxTier,
                       int deckHeight, int pierRows, int cutwater, int towerHeight, int gatehouses, int pavilions, int shopsPerSide,
                       int lampSpacing, double mossBand) {}

    public final JsonObject r;

    StyleRules(JsonObject r) { this.r = r; }

    private static volatile StyleRules shared;

    /** The table in this jar (read once). */
    public static StyleRules get() {
        StyleRules s = shared;
        if (s == null) {
            try (InputStream in = StyleRules.class.getResourceAsStream("/tradewind/bridge_look.json")) {
                if (in == null) throw new IllegalStateException("/tradewind/bridge_look.json missing from the jar");
                s = shared = read(new InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        }
        return s;
    }

    public static StyleRules read(Reader in) {
        JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
        if (o.get("version").getAsInt() != 2) throw new IllegalStateException("bridge_look.json version " + o.get("version") + ", this reader knows 2");
        return new StyleRules(o);
    }

    public String sizeOf(int buildings) {
        JsonObject s = r.getAsJsonObject("size");
        return buildings <= s.get("hamlet").getAsInt() ? "hamlet" : buildings <= s.get("village").getAsInt() ? "village"
                : buildings <= s.get("town").getAsInt() ? "town" : "city";
    }

    public String waterOf(int rows) {
        JsonObject w = r.getAsJsonObject("water");
        return rows <= w.get("canal").getAsInt() ? "canal" : rows <= w.get("river").getAsInt() ? "river" : "wide";
    }

    public String climateOf(String palette, String biome) {
        for (String s : new String[]{palette == null ? "" : palette, biome == null ? "" : biome})
            for (JsonElement e : r.getAsJsonArray("climate")) {
                String rx = e.getAsJsonArray().get(0).getAsString();
                if (!rx.isEmpty() && Pattern.compile(rx).matcher(s).find()) return e.getAsJsonArray().get(1).getAsString();
            }
        return "temperate";
    }

    /** The first kind rule whose every condition fully matches; roll in [0, 1) picks among its weighted options (in file order). */
    public String pickKind(Context c, double roll) {
        for (JsonElement e : r.getAsJsonArray("kind")) {
            JsonObject rule = e.getAsJsonObject();
            boolean ok = true;
            for (Map.Entry<String, JsonElement> w : rule.getAsJsonObject("when").entrySet())
                if (!Pattern.matches("(?:" + w.getValue().getAsString() + ")", c.get(w.getKey()))) { ok = false; break; }
            if (!ok) continue;
            JsonObject pick = rule.getAsJsonObject("pick");
            double tot = 0;
            for (Map.Entry<String, JsonElement> p : pick.entrySet()) tot += p.getValue().getAsDouble();
            double acc = 0;
            String last = "arch";
            for (Map.Entry<String, JsonElement> p : pick.entrySet()) {
                acc += p.getValue().getAsDouble() / tot;
                last = p.getKey();
                if (roll < acc) return last;
            }
            return last;
        }
        return "arch";
    }

    private static double round3(double v) { return Math.round(v * 1000) / 1000.0; }

    public Look derive(Context c, double roll, double medianHeight) {
        String kind = pickKind(c, roll);
        String scale = r.getAsJsonObject("scaleOf").get(c.size()).getAsString();
        String climate = climateOf(c.palette(), c.biome());
        JsonObject wx = r.getAsJsonObject("weather").getAsJsonObject(climate);
        JsonObject wear = r.getAsJsonObject("wear").getAsJsonObject("ancient".equals(c.era()) ? "ancient" : c.condition());
        if (wear == null) wear = r.getAsJsonObject("wear").getAsJsonObject("intact");
        double moss = climate.equals("dry") ? 0 : round3(Math.min(1, wx.get("moss").getAsDouble() + wear.get("mossAdd").getAsDouble()));
        double cracked = round3(Math.min(0.6, wx.get("cracked").getAsDouble() * wear.get("crackedMul").getAsDouble() + wear.get("crackedAdd").getAsDouble()));
        String palette = kind.equals("chinese") && !Pattern.compile("suzhou|chinese").matcher(c.palette()).find() ? c.palette() : kind.equals("chinese") ? "suzhou" : c.palette();
        JsonObject walls = r.getAsJsonObject("walls"), wt = walls.getAsJsonObject(c.size());
        int hMin = wt.get("hMin").getAsInt(), hMax = wt.get("hMax").getAsInt();
        int wallHeight = Double.isNaN(medianHeight) ? -1 : Math.max(hMin, Math.min(hMax, (int) Math.floor(medianHeight + 0.5)));
        JsonElement wc = walls.getAsJsonObject("condition").get(c.condition());
        JsonObject sc = r.getAsJsonObject("scale").getAsJsonObject(scale), k = r.getAsJsonObject("constants");
        return new Look(kind, scale, palette, climate, moss, cracked, wx.get("mossyShare").getAsDouble(),
                wt.get("kind").getAsString(), wallHeight, hMin, hMax, wt.get("towerUp").getAsInt(), wc == null ? "intact" : wc.getAsString(),
                r.getAsJsonObject("ports").getAsJsonObject("maxTier").get(c.size()).getAsInt(),
                k.get("deckHeight").getAsInt(), sc.get("pierRows").getAsInt(), sc.get("cutwater").getAsInt(), sc.get("towerHeight").getAsInt(),
                sc.get("gatehouses").getAsInt(), sc.get("chinesePavilions").getAsInt(), sc.get("ponteShopsPerSide").getAsInt(),
                k.get("lampSpacing").getAsInt(), k.get("mossBand").getAsDouble());
    }

    /** A dark palette stone (deepslate, blackstone ...) is replaced: no dark masonry. */
    public String masonryStone(String stone) {
        JsonObject m = r.getAsJsonObject("masonry");
        return stone != null && Pattern.compile(m.get("dark").getAsString()).matcher(stone).find() ? m.get("darkReplacement").getAsString() : stone;
    }
}
