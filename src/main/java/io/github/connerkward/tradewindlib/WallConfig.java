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
                     "planner does not fit yet. The names razed, ruin, burnt and abandon are towns that are ruins from the start; an ordinary village that was razed: see ruinedWalls.")
            .define("wallExcludeIds", "^(tradewind_canal_villages:|tradewind_epic:|tradewind_cliff_villages:|tradewind_harbor_villages:)|razed|ruin|burnt|abandon");
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> PALISADE = B
            .comment("Chance of a wooden palisade per size tier: hamlet, village, town, city.")
            .defineList("palisadeChance", java.util.List.of(0.45, 0.35, 0.10, 0.0), o -> o instanceof Double);
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> STONE = B
            .comment("Chance of a walkable stone wall (battlements, stairs up, wagon gates) per size tier: hamlet, village, town, city. Rolled before the palisade.")
            .defineList("stoneChance", java.util.List.of(0.0, 0.25, 0.55, 0.85), o -> o instanceof Double);
    public static final ModConfigSpec.IntValue MAX_RELIEF = B
            .comment("Where the ground along the ring varies by more than this many blocks (10th to 90th percentile) a stone wall climbs the slope as grown towns' walls do; a palisade goes up to 60.")
            .defineInRange("wallMaxRelief", 22, 2, 80);
    public static final ModConfigSpec.DoubleValue MAX_WET = B
            .comment("No wall when more than this share of the ring stands over water.")
            .defineInRange("wallMaxWetShare", 0.40, 0.0, 1.0);
    public static final ModConfigSpec.IntValue STAGE_MIN = B
            .comment("How far built up palisades are when a village generates (MM-620): 1 = a row of posts, 2 = a lookout tower or two as well, 3 = walkway and towers all along,",
                     "4 = blockhouses and roofed gatehouses. Small places get the low stages, big ones the high ones, between these two limits.")
            .defineInRange("palisadeStageMin", 1, 1, 4);
    public static final ModConfigSpec.IntValue STAGE_MAX = B.defineInRange("palisadeStageMax", 4, 1, 4);
    public static final ModConfigSpec.DoubleValue FORT = B
            .comment("Chance that a palisade has a small fort built into it, where there is room for one.")
            .defineInRange("palisadeFortChance", 0.4, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue CASTLE = B
            .comment("Chance that a village's stone wall has a small castle built into it (MM-635): a walled ward with towers and a keep. Only where there is room.")
            .defineInRange("stoneCastleChance", 0.5, 0.0, 1.0);
    public static final ModConfigSpec.IntValue GREAT_TOWERS = B
            .comment("Most great round towers in a village's stone wall; each place rolls between none and this many.")
            .defineInRange("stoneGreatTowersMax", 2, 0, 6);
    public static final ModConfigSpec.IntValue CASTLE_GUARDS = B
            .comment("Guards a generated castle starts with (MM-645): in the yard, on the walls and in the keep. Needs the Guard Villagers mod; without it there are none. A castle left in ruins has none.")
            .defineInRange("castleGuards", 4, 0, 6);
    public static final ModConfigSpec.BooleanValue CASTLE_CHEST = B
            .comment("One small chest in the top room of a generated castle's keep (loot table tradewind:chests/village_castle). A castle left in ruins has none.")
            .define("castleChest", true);
    public static final ModConfigSpec.BooleanValue RUINED = B
            .comment("A village that generates razed has what is left of the wall it would have had: breaches, gate stubs, moss (MM-629). false = razed villages have no wall.")
            .define("ruinedWalls", true);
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
