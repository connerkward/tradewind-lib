package io.github.connerkward.tradewindlib;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The village style a town takes its houses from (M21: "any town biome / style can be canal / river town"): one of the
 * {@code #minecraft:village} structures (vanilla, other village mods, the Chinese village when its pack is on) whose biomes include
 * the land biome at the market. Its start pool gives the town centre (bell, iron golem, villagers); its house pool the
 * houses and farms. Pools are read from the structure's own codec, so any jigsaw-type village works.
 */
public record Style(ResourceLocation village, ResourceKey<StructureTemplatePool> start, ResourceKey<StructureTemplatePool> houses,
             String palette) {

    private static final Map<ResourceLocation, String> START_POOLS = new ConcurrentHashMap<>();

    public static Style pick(RegistryAccess access, Holder<Biome> biome, RandomSource random) {
        Registry<Structure> structures = access.registryOrThrow(Registries.STRUCTURE);
        Registry<StructureTemplatePool> pools = access.registryOrThrow(Registries.TEMPLATE_POOL);
        List<Style> options = new ArrayList<>();
        for (Holder<Structure> h : structures.getTagOrEmpty(StructureTags.VILLAGE)) {
            ResourceLocation id = h.unwrapKey().map(ResourceKey::location).orElse(null);
            if (id == null || (id.getNamespace().equals(TradewindLib.CANAL_NAMESPACE) || id.getNamespace().equals(TradewindLib.HIGHLAND_NAMESPACE))) continue;
            if (!h.value().biomes().contains(biome)) continue;
            String start = START_POOLS.computeIfAbsent(id, k -> startPool(access, h.value()));
            if (start.isEmpty()) continue;
            ResourceLocation startId = ResourceLocation.tryParse(start);
            if (startId == null) continue;
            String path = startId.getPath();
            int slash = path.lastIndexOf('/');
            if (slash < 0) continue;
            String dir = path.substring(0, slash);
            ResourceLocation housesId = null;
            for (String name : new String[]{"houses", "house"}) {
                ResourceLocation c = ResourceLocation.fromNamespaceAndPath(startId.getNamespace(), dir + "/" + name);
                if (pools.containsKey(c)) { housesId = c; break; }
            }
            if (housesId == null || !pools.containsKey(startId)) continue;
            // skip ruined / zombie / underground variants: a canal town is a living town on the water
            String all = (id + " " + start).toLowerCase();
            if (all.contains("zombie") || all.contains("abandon") || all.contains("ruin") || all.contains("underground")) continue;
            options.add(new Style(id, ResourceKey.create(Registries.TEMPLATE_POOL, startId),
                    ResourceKey.create(Registries.TEMPLATE_POOL, housesId), palette(all)));
        }
        if (options.isEmpty()) return null;
        return options.get(random.nextInt(options.size()));
    }

    private static String startPool(RegistryAccess access, Structure s) {
        try {
            JsonElement j = Structure.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, access), s)
                    .result().orElse(null);
            if (j != null && j.isJsonObject() && j.getAsJsonObject().has("start_pool")) {
                JsonElement sp = j.getAsJsonObject().get("start_pool");
                if (sp.isJsonPrimitive()) return sp.getAsString();
            }
        } catch (RuntimeException e) {
            TradewindLib.LOGGER.debug("[canaltowns] cannot read start pool of {}: {}", s, e.toString());
        }
        return "";
    }

    /** Kit bridge palette (tools/canal-city/kit: plains, desert, savanna, taiga, snowy). */
    public static String palette(String s) {
        if (s.contains("desert") || s.contains("mesa") || s.contains("badlands")) return "desert";
        if (s.contains("savanna")) return "savanna";
        if (s.contains("snow") || s.contains("igloo") || s.contains("christmas") || s.contains("alpine")) return "snowy";
        if (s.contains("taiga") || s.contains("mountain")) return "taiga";
        return "plains";
    }
}
