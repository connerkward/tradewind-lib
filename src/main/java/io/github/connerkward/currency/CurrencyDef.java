package io.github.connerkward.currency;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * The currency definition (data/tradewind/currency/currency.json): a name and the denominations, each an item and its
 * value in units. Prices everywhere are integer units. Pure data; the registry is not touched here.
 * Invariant: one denomination is worth exactly 1 unit (the "unit item"), so any amount can be paid exactly.
 */
public final class CurrencyDef {
    /** One coin item and what it is worth in units. */
    public record Denomination(ResourceLocation id, long value) {}

    /** The pack's default money, used until a data file loads. */
    public static final CurrencyDef DEFAULT = new CurrencyDef("emerald", "emeralds", "em",
            List.of(new Denomination(ResourceLocation.withDefaultNamespace("emerald"), 1)));

    private static volatile CurrencyDef current = DEFAULT;

    /** The active definition. Lives here, not in Currency, so pure code (text rewriting) can read it without Minecraft classes. */
    public static CurrencyDef current() { return current; }

    static void setCurrent(CurrencyDef d) { current = d == null ? DEFAULT : d; }

    private final String singular;
    private final String plural;
    private final String shortName;
    private final List<Denomination> descending;

    public CurrencyDef(String singular, String plural, String shortName, List<Denomination> denominations) {
        if (denominations.isEmpty()) throw new IllegalArgumentException("currency has no denominations");
        Set<ResourceLocation> seen = new HashSet<>();
        boolean unit = false;
        for (Denomination d : denominations) {
            if (d.value() <= 0) throw new IllegalArgumentException("denomination " + d.id() + " has value " + d.value() + ", must be > 0");
            if (!seen.add(d.id())) throw new IllegalArgumentException("denomination " + d.id() + " listed twice");
            unit |= d.value() == 1;
        }
        if (!unit) throw new IllegalArgumentException("no denomination is worth 1 (the unit item)");
        this.singular = singular;
        this.plural = plural;
        this.shortName = shortName;
        List<Denomination> sorted = new ArrayList<>(denominations);
        sorted.sort(Comparator.comparingLong(Denomination::value).reversed());
        this.descending = List.copyOf(sorted);
    }

    /** Highest value first. */
    public List<Denomination> denominations() {
        return descending;
    }

    /** The denomination worth 1 unit. */
    public Denomination unit() {
        return descending.get(descending.size() - 1);
    }

    /** Units one item of {@code id} is worth, 0 when it is not money. */
    public long valueOf(ResourceLocation id) {
        for (Denomination d : descending) if (d.id().equals(id)) return d.value();
        return 0;
    }

    /** {@code count} coins of one denomination. */
    public record Coin(Denomination denomination, long count) {}

    /** The fewest coins that make {@code units}: greedy, highest first (exact, as a 1-unit coin exists). */
    public List<Coin> coinsFor(long units) {
        List<Coin> out = new ArrayList<>();
        long left = Math.max(0, units);
        for (Denomination d : descending) {
            long k = left / d.value();
            if (k <= 0) continue;
            out.add(new Coin(d, k));
            left -= k * d.value();
        }
        return out;
    }

    public String format(long units) {
        return units + " " + (units == 1 ? singular : plural);
    }

    public String formatShort(long units) {
        return units + " " + shortName;
    }

    public String singular() { return singular; }
    public String plural() { return plural; }
    public String shortName() { return shortName; }

    public static CurrencyDef fromJson(JsonObject o) {
        String singular = str(o, "name", null);
        String plural = str(o, "plural", singular + "s");
        String shortName = str(o, "short", plural);
        JsonArray arr = o.has("denominations") ? o.getAsJsonArray("denominations") : new JsonArray();
        List<Denomination> ds = new ArrayList<>();
        for (JsonElement e : arr) {
            JsonObject d = e.getAsJsonObject();
            ResourceLocation id = ResourceLocation.tryParse(d.get("item").getAsString());
            if (id == null) throw new IllegalArgumentException("bad item id " + d.get("item"));
            ds.add(new Denomination(id, d.get("value").getAsLong()));
        }
        return new CurrencyDef(singular, plural, shortName, ds);
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("name", singular);
        o.addProperty("plural", plural);
        o.addProperty("short", shortName);
        JsonArray arr = new JsonArray();
        for (Denomination d : descending) {
            JsonObject e = new JsonObject();
            e.addProperty("item", d.id().toString());
            e.addProperty("value", d.value());
            arr.add(e);
        }
        o.add("denominations", arr);
        return o;
    }

    private static String str(JsonObject o, String key, String fallback) {
        if (o.has(key)) return o.get(key).getAsString();
        if (fallback == null) throw new IllegalArgumentException("missing \"" + key + "\"");
        return fallback;
    }
}
