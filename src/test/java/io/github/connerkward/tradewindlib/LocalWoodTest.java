package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.Test;

import java.util.List;

class LocalWoodTest {
    static final HolderLookup.Provider REG = VanillaRegistries.createLookup();
    static Holder<Biome> b(ResourceKey<Biome> k) { return REG.lookupOrThrow(Registries.BIOME).getOrThrow(k); }

    @Test void eachBiomeGetsItsWood() {
        var want = new java.util.LinkedHashMap<String, List<ResourceKey<Biome>>>();
        want.put("oak", List.of(Biomes.PLAINS, Biomes.FOREST, Biomes.BIRCH_FOREST, Biomes.CHERRY_GROVE, Biomes.MEADOW, Biomes.WOODED_BADLANDS));
        want.put("spruce", List.of(Biomes.TAIGA, Biomes.SNOWY_TAIGA, Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.WINDSWEPT_FOREST, Biomes.SNOWY_PLAINS, Biomes.GROVE));
        want.put("jungle", List.of(Biomes.JUNGLE, Biomes.SPARSE_JUNGLE, Biomes.BAMBOO_JUNGLE));
        want.put("acacia", List.of(Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU, Biomes.WINDSWEPT_SAVANNA));
        want.put("dark_oak", List.of(Biomes.DARK_FOREST, Biomes.SWAMP, Biomes.MANGROVE_SWAMP));
        want.put("oak/sandstone", List.of(Biomes.DESERT));
        want.put("oak/red_sandstone", List.of(Biomes.BADLANDS, Biomes.ERODED_BADLANDS));
        want.put("spruce/cobblestone", List.of(Biomes.STONY_PEAKS, Biomes.JAGGED_PEAKS, Biomes.ICE_SPIKES));
        want.forEach((w, l) -> l.forEach(k -> assertEquals(w, LocalWood.of(b(k)), k.location().toString())));
    }

    /** a river 20 wide: the bridge stands in the river biome, the wood follows the banks */
    @Test void aBridgeOverARiverFollowsItsBanks() {
        assertNull(LocalWood.of(b(Biomes.RIVER)));
        for (var e : java.util.Map.of(Biomes.TAIGA, "spruce", Biomes.JUNGLE, "jungle", Biomes.BIRCH_FOREST, "oak").entrySet())
            assertEquals(e.getValue(), LocalWood.around((x, z) -> b(Math.abs(x) <= 10 ? Biomes.RIVER : e.getKey()), 0, 0));
        assertEquals("oak", LocalWood.around((x, z) -> b(Biomes.OCEAN), 0, 0), "no land in reach");
    }

}
