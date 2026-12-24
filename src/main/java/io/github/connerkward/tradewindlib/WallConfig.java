package io.github.connerkward.tradewindlib;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.regex.Pattern;

/**
 * Village walls (MM-D628): which villages get a wooden palisade or a walkable stone wall, and how often per size tier. Size tiers are
 * the style table's (hamlet up to 12 pieces, village 40, town 110, city above). A start rolls once (world seed + start chunk): stone
 * with the tier's stone chance, else a palisade with the tier's palisade chance, else nothing.
 */
public final class WallConfig {
    private WallConfig() {}

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue MASTER = B
            .comment("Master switch of village walls for every village mod. false = no village generates a wall. (Canal towns with a fortified bridge keep their own wall.)")
            .define("villageWalls", true);
    public static final ModConfigSpec.ConfigValue<String> INCLUDE = B
            .comment("Regex (find) of village structure ids that may get a wall. Only village-tagged structures are ever considered.")
            .define("wallIds", ".*");
    public static final ModConfigSpec.ConfigValue<String> EXCLUDE = B
            .comment("Regex (find) of structure ids that never get one. Canal towns build their own; windmill hills and Epic villages are structured towns whose roads",
                     "stop at their edge (MM-D622) and would need their own gate plan; cliff / mine towns stand on slopes and port towns on water, where the ring",
                     "planner does not fit yet; razed, ruined and burnt towns are not walled.")
            .define("wallExcludeIds", "^(tradewind_canal_villages:|tradewind_epic:|tradewind_cliff_villages:|tradewind_harbor_villages:)|razed|ruin|burnt|abandon");
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> PALISADE = B
            .comment("Chance of a wooden palisade per size tier: hamlet, village, town, city.")
            .defineList("palisadeChance", java.util.List.of(0.45, 0.35, 0.10, 0.0), o -> o instanceof Double);
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> STONE = B
            .comment("Chance of a walkable stone wall (battlements, stairs up, wagon gates) per size tier: hamlet, village, town, city. Rolled before the palisade.")
            .defineList("stoneChance", java.util.List.of(0.0, 0.25, 0.55, 0.85), o -> o instanceof Double);
    public static final ModConfigSpec.IntValue MAX_RELIEF = B
            .comment("No wall when the ground along the ring varies by more than this many blocks (10th to 90th percentile).")
            .defineInRange("wallMaxRelief", 22, 2, 80);
    public static final ModConfigSpec.DoubleValue MAX_WET = B
            .comment("No wall when more than this share of the ring stands over water.")
            .defineInRange("wallMaxWetShare", 0.40, 0.0, 1.0);
    public static final ModConfigSpec SPEC = B.build();

    private static volatile Pattern inc, exc;
    private static volatile String incSrc, excSrc;

    static boolean eligible(String id) {
        String i = INCLUDE.get(), e = EXCLUDE.get();
        if (inc == null || !i.equals(incSrc)) { inc = compile(i, ".*"); incSrc = i; }
        if (exc == null || !e.equals(excSrc)) { exc = compile(e, "^$"); excSrc = e; }
        return inc.matcher(id).find() && !exc.matcher(id).find();
    }

    private static Pattern compile(String s, String fallback) {
        try { return Pattern.compile(s); } catch (RuntimeException e) { return Pattern.compile(fallback); }
    }

    /** Index of a size tier in the per-tier lists. */
    static int tier(String size) { return switch (size) { case "hamlet" -> 0; case "village" -> 1; case "town" -> 2; default -> 3; }; }

    static double at(java.util.List<? extends Double> l, int tier) { return tier < l.size() ? l.get(tier) : l.isEmpty() ? 0 : l.get(l.size() - 1); }
}
