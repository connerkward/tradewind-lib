package io.github.connerkward.tradewindlib;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Config of the two-biome village rule ({@link VillageBiomes}); read lazily, defaults when the config is not loaded yet (worldgen can run early). */
public final class VillageBiomeConfig {
    private VillageBiomeConfig() {}

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue ENABLED = B
            .comment("A village whose footprint spans two biomes takes the darker one: its village type / house style, and (repaintBiomes) the grass, leaf and water",
                     "colours under it. false = vanilla: the biome at the village's start point decides.")
            .define("darkerBiomeVillages", false);   // off by default (Conner 2026-12-17: "turn off two biome rule completely"; MM-383 boot cost)
    public static final ModConfigSpec.BooleanValue REPAINT = B
            .comment("Also set the biome under the village (and a short fade beyond it) to the darker one while its chunks generate, so the colours match the style.",
                     "Side effect to know: a plains village repainted swamp spawns what a swamp spawns (slimes at night, witches). false = style only.")
            .define("repaintBiomes", false);
    public static final ModConfigSpec.IntValue RADIUS = B
            .comment("Blocks around the village centre whose biomes are compared.")
            .defineInRange("footprintRadius", VillageBiomes.Params.DEFAULT.radius(), 16, 128);
    public static final ModConfigSpec.DoubleValue MIN_SHARE = B
            .comment("A biome counts when it holds at least this share of the footprint.")
            .defineInRange("minShare", VillageBiomes.Params.DEFAULT.minShare(), 0.02, 0.9);
    public static final ModConfigSpec.DoubleValue MARGIN = B
            .comment("A biome replaces the start biome only when its colour score is lower by at least this (swamp is 0.23 below plains, dark forest 0.12, taiga 0.03, meadow 0.024: plains and meadow never flip).")
            .defineInRange("darkerBy", VillageBiomes.Params.DEFAULT.margin(), 0.0, 1.0);
    public static final ModConfigSpec.BooleanValue CROSS_FAMILY = B
            .comment("false = only between biomes with the same kind of ground (grass with grass). true also lets a grass village take a darker biome whose ground is",
                     "sand, snow, stone or terracotta, which changes the surface blocks under the village.")
            .define("crossGroundFamilies", false);
    public static final ModConfigSpec.IntValue REPAINT_MARGIN = B
            .comment("Blocks beyond the outermost village piece over which the repainted biome fades out.")
            .defineInRange("repaintFadeBlocks", VillageBiomes.Params.DEFAULT.repaintMargin(), 4, 64);
    public static final ModConfigSpec SPEC = B.build();

    public static boolean enabled() { try { return ENABLED.get(); } catch (RuntimeException e) { return false; } }
    public static boolean repaint() { try { return REPAINT.get(); } catch (RuntimeException e) { return false; } }

    public static VillageBiomes.Params params() {
        try {
            return new VillageBiomes.Params(RADIUS.get(), MIN_SHARE.get(), MARGIN.get(), CROSS_FAMILY.get(), REPAINT_MARGIN.get(),
                    VillageBiomes.Params.DEFAULT.repaintFull());
        } catch (RuntimeException e) { return VillageBiomes.Params.DEFAULT; }
    }
}
