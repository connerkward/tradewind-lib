package io.github.connerkward.tradewindlib;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.regex.Pattern;

/** Tradewind Lib's own config: the master switch and the share of ordinary villages that generate razed (25%). Village mods have their own flags. */
public final class RazedConfig {
    private RazedConfig() {}

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue MASTER = B
            .comment("Master switch of razed (ruined) towns for every Tradewind village mod. false = no village generates razed.")
            .define("razedVillages", true);
    public static final ModConfigSpec.DoubleValue SHARE = B
            .comment("Share of villages that generate razed, in their own style: charred / collapsed buildings, no villagers or iron golems, looted chests,",
                     "its add-ons (windmill, water wheel, drawbridge, docks) as ruins too. Chosen per village start (world seed + start chunk). 0 = off.",
                     "Each Tradewind village mod also has its own on/off flag for its villages; any other village mod's villages count as ordinary.")
            .defineInRange("razedVillageShare", 0.25, 0.0, 1.0);
    public static final ModConfigSpec.ConfigValue<String> IDS = B
            .comment("Regex (find) of ordinary village structure ids eligible for razedVillageShare. Ids containing razed/ruin/abandon/burnt are never touched.")
            .define("razedVillageIds", ".*");
    public static final ModConfigSpec.DoubleValue CAMP = B
            .comment("Chance that a razed village also gets a small raider camp (vanilla pillager-outpost tents) beside it.")
            .defineInRange("razedVillageCampChance", 0.4, 0.0, 1.0);
    public static final ModConfigSpec SPEC = B.build();

    private static volatile Pattern ids;
    private static volatile String idsSrc;

    static RazedTowns.Settings settings() {
        return new RazedTowns.Settings() {
            public boolean master() { return MASTER.get(); }
            public double share() { return SHARE.get(); }
            public double camp() { return CAMP.get(); }
            public Pattern ids() {
                String src = IDS.get();
                if (ids == null || !src.equals(idsSrc)) {
                    try { ids = Pattern.compile(src); } catch (RuntimeException e) { ids = Pattern.compile(".*"); }
                    idsSrc = src;
                }
                return ids;
            }
        };
    }
}
