package io.github.connerkward.tradewindlib;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The shared village-style palette table (data/tradewind/palettes/&lt;style&gt;.json, built by tools/style-compat; roles planks, log,
 * stripped_log, stairs, slab, fence, door, trapdoor, stone, stone_stairs, stone_slab, wall, path, roof, roof_slab, light ...), read from
 * this jar. A style id is a palette file name ("plains", "desert", "ctov_taiga" ...); an unknown id falls back to plains.
 */
public final class Palettes {
    private Palettes() {}
    private static final Map<String, Map<String, String>> CACHE = new ConcurrentHashMap<>();

    public static Map<String, String> roles(String style) {
        String id = style.contains(":") ? style.substring(style.indexOf(':') + 1) : style;
        return CACHE.computeIfAbsent(id, k -> {
            for (String name : new String[]{k, "plains"}) {
                try (InputStream in = Palettes.class.getResourceAsStream("/tradewind/palettes/" + name + ".json")) {
                    if (in == null) continue;
                    JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                    Map<String, String> m = new HashMap<>();
                    o.getAsJsonObject("roles").entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsString()));
                    return m;
                } catch (java.io.IOException | RuntimeException e) {
                    TradewindLib.LOGGER.warn("[canaltowns] palette {} unreadable: {}", name, e.toString());
                }
            }
            return Map.of();
        });
    }

    private static final Map<String, java.util.List<String[]>> RULES = new ConcurrentHashMap<>();

    /** The {@code _index.json} rules of one kind ("structure" or "pool"), {pattern, style} in file order. */
    private static java.util.List<String[]> rules(String kind) {
        return RULES.computeIfAbsent(kind, k -> {
            java.util.List<String[]> rules = new java.util.ArrayList<>();
            try (InputStream in = Palettes.class.getResourceAsStream("/tradewind/palettes/_index.json")) {
                if (in != null) for (var e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray(k))
                    rules.add(new String[]{e.getAsJsonArray().get(0).getAsString(), e.getAsJsonArray().get(1).getAsString()});
            } catch (java.io.IOException | RuntimeException e) {
                TradewindLib.LOGGER.warn("[canaltowns] palettes/_index.json unreadable: {}", e.toString());
            }
            return rules;
        });
    }

    private static String match(String kind, String id, String fallback) {
        if (id != null) for (String[] r : rules(kind)) if (java.util.regex.Pattern.compile(r[0]).matcher(id).find()) return r[1];
        return fallback;
    }

    /**
     * The shared style id of a village structure (data/tradewind/palettes/_index.json "structure" rules, as ports-mod Palettes.styleId):
     * ctov:...village_taiga -> ctov_taiga, minecraft:village_plains -> plains. {@code fallback} (the kit palette) when no rule matches.
     */
    public static String styleId(String structure, String fallback) { return match("structure", structure, fallback); }

    /**
     * The shared style id of a village's building set, from a pool id or its directory ("pool" rules): minecraft:village/desert/ -> desert,
     * ctov:village/swamp/houses -> ctov_swamp. {@code fallback} when no rule matches.
     */
    public static String poolStyle(String pool, String fallback) { return match("pool", pool, fallback); }

    /** The block a style uses for a role, or {@code fallback} when the style has none. */
    public static Block block(String style, String role, Block fallback) {
        String v = roles(style).get(role);
        if (v == null) return fallback;
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(v.contains(":") ? v : "minecraft:" + v));
        return b == Blocks.AIR ? fallback : b;
    }

    public static BlockState state(String style, String role, Block fallback) { return block(style, role, fallback).defaultBlockState(); }

    /** {@code nu}'s default state with every property {@code old} also has copied over (facing, axis, half, shape ...). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState like(BlockState old, Block nu) {
        BlockState s = nu.defaultBlockState();
        for (net.minecraft.world.level.block.state.properties.Property p : old.getProperties())
            if (s.hasProperty(p)) s = s.setValue(p, old.getValue(p));
        return s;
    }
}
