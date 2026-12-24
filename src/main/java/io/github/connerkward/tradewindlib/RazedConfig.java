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
    public static final ModConfigSpec.DoubleValue PORT_FACTOR = B
            .comment("Towns with a port (harbour / port-town / water villages, canal towns with a harbour; decided from the structure id) are razed at razedVillageShare times this.",
                     "0.2 = a 25% share becomes about 5%. 1 = ports are razed like any other village, 0 = never.")
            .defineInRange("portRazedFactor", 0.2, 0.0, 1.0);
    public static final ModConfigSpec.ConfigValue<String> IDS = B
            .comment("Regex (find) of ordinary village structure ids eligible for razedVillageShare. Ids containing razed/ruin/abandon/burnt are never touched.")
            .define("razedVillageIds", ".*");
    public static final ModConfigSpec.DoubleValue CAMP = B
            .comment("Chance that illagers hold a razed village or an abandoned town: a tent camp beside it and a few illagers there and in the ruins. The rest stay empty.")
            .defineInRange("razedVillageCampChance", 0.4, 0.0, 1.0);
    public static final ModConfigSpec.IntValue STREAM_KEEP_BAND = B
            .comment("Worlds with kept older-world chunks (data/keepmask_ground.bin): Streams Reflowing streams and lakes are not carved in chunks within this many",
                     "chunks of a kept chunk. New terrain there is blended toward the kept terrain, which Streams' plan never sees, so its water hung in the air",
                     "(gen8, 2026-12-16). 8 covers the whole blending range. 0 = off. No effect in worlds without kept chunks.")
            .defineInRange("streamKeepBand", 8, 0, 32);
    public static final ModConfigSpec.BooleanValue REMEMBER_WORLD = B
            .comment("Keep ground heights and building-site answers that were worked out from the seed in the world's data folder, so no mod works them out again.")
            .define("rememberWorldFacts", true);

    public static final ModConfigSpec.BooleanValue PARALLEL_SITES = B
            .comment("Look for the building sites of Tradewind structures (gorge bridges, rugged mines, harbours) on several processor threads while land is made.",
                     "Other mods' structures are still made one at a time. The world comes out the same; false = everything waits in one line, as in the plain game.")
            .define("parallelOwnSites", true);

    public static final ModConfigSpec.BooleanValue KEEP_CELLS = B
            .comment("Keep the last few 4x4 patches of ground noise each thread worked out: finding a place for a bridge or a village asks for thousands of neighbouring ground heights.",
                     "The answers are the same; false = every height is worked out from nothing, as in the plain game.")
            .define("keepNoiseCells", true);

    public static final ModConfigSpec SPEC = B.build();

    /** False until the config is loaded. */
    public static boolean keepNoiseCells() { return SPEC.isLoaded() && KEEP_CELLS.get(); }
    public static boolean parallelOwnSites() { return SPEC.isLoaded() && PARALLEL_SITES.get(); }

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
