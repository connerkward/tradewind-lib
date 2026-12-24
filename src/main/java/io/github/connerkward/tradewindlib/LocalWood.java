package io.github.connerkward.tradewindlib;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

/**
 * The timber of a hurried repair and of the camp beside it (Conner 2026-12-21), as a {@link BridgeGen.Wood#of} spec: the main wood, plus the
 * local stone where trees are scarce. Oak by default, spruce in the cold, acacia in savanna, dark oak in dark forest and swamp, jungle in a
 * jungle; never birch, mangrove or cherry. Read from the land around, because the bridge itself stands in a river biome.
 */
public final class LocalWood {
    private LocalWood() {}

    private static final int REACH = 24;
    /** taiga 0.25, old growth pine 0.3, windswept hills 0.2, snowy 0 and less; meadow and cherry grove 0.5 */
    private static final float COLD = 0.35f;

    public static String at(Structure.GenerationContext ctx, int x, int y, int z) {
        return around((bx, bz) -> Site.biome(ctx, bx, y, bz), x, z);
    }

    static String around(BiFunction<Integer, Integer, Holder<Biome>> biomes, int x, int z) {
        Map<String, Integer> votes = new TreeMap<>();   // sorted: a tie always falls the same way
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            String w = of(biomes.apply(x + (int) Math.round(Math.cos(a) * REACH), z + (int) Math.round(Math.sin(a) * REACH)));
            if (w != null) votes.merge(w, 1, Integer::sum);
        }
        String best = "oak";
        for (var e : votes.entrySet()) if (e.getValue() > votes.getOrDefault(best, 0)) best = e.getKey();
        return best;
    }

    /** The spec for one biome; null for water and shore, which say nothing about the land. */
    static String of(Holder<Biome> biome) {
        String n = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH)
                || n.contains("river") || n.contains("ocean") || n.contains("beach") || n.contains("shore")) return null;
        if (biome.is(BiomeTags.IS_JUNGLE) || n.contains("jungle")) return "jungle";
        if (biome.is(BiomeTags.IS_SAVANNA) || n.contains("savanna")) return "acacia";
        if (n.contains("dark_forest") || n.contains("swamp")) return "dark_oak";
        if (n.contains("badlands") && !n.contains("wooded")) return "oak/red_sandstone";
        if (n.contains("desert")) return "oak/sandstone";
        if (n.contains("stony") || n.contains("peaks") || n.contains("ice_spikes")) return "spruce/cobblestone";
        return biome.value().getBaseTemperature() < COLD ? "spruce" : "oak";
    }
}
