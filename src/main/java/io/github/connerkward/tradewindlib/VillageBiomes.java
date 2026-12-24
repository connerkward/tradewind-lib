package io.github.connerkward.tradewindlib;

import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;

/**
 * "A village that spans two biomes takes the darker one" (MM-D587, Q293 A): the pure rule, no Minecraft classes.
 *
 * <p><b>Darker</b> = lower {@link #score}: the weighted relative luminance of the biome's grass colour (0.45), foliage colour (0.45) and water colour
 * (0.1), each decoded from sRGB to linear light. Swamp scores 0.13, dark forest 0.24, taiga 0.33, meadow 0.34, plains 0.36: the colours a player sees across a village.
 * A biome only replaces the biome at the village's start point when it is darker by at least {@link Params#margin}, so near-equal pairs (plains and
 * meadow, which share every village type) never flip. Only biomes that hold at least {@link Params#minShare} of the sampled footprint count, so a
 * stray column of another biome does nothing. Only biomes that can host a village count (the caller's {@code eligible}), so a village next to an ocean
 * or river is never restyled to one.</p>
 *
 * <p><b>Ground family</b> (swamp has no sand, a desert village stands on it): by default the rule applies only between biomes of the same ground
 * family ({@link #family}: grass, sand, terracotta, snow, stone, water), because a repainted biome changes the surface the world generator builds
 * (sand, snow and terracotta come from the biome). Plains and swamp, plains and dark forest, plains and taiga are the same family; plains and
 * desert are not and stay as vanilla makes them unless {@link Params#crossFamily} is on.</p>
 */
public final class VillageBiomes {
    private VillageBiomes() {}

    /**
     * @param radius        footprint half-extent sampled around the village centre, blocks (vanilla villages reach 40-60 blocks from the start chunk)
     * @param minShare      a biome counts when it holds this share of the footprint samples
     * @param margin        a biome replaces the start biome only when its {@link #score} is lower by at least this
     * @param crossFamily   false = only between biomes of the same ground family
     * @param repaintMargin blocks beyond the outermost village piece over which the repainted colour fades out
     * @param repaintFull   blocks beyond the pieces that are repainted completely
     */
    public record Params(int radius, double minShare, double margin, boolean crossFamily, int repaintMargin, int repaintFull) {
        public static final Params DEFAULT = new Params(48, 0.15, 0.025, false, 16, 4);
    }

    /** Grass, foliage and water colours of a biome as 0xRRGGBB. */
    public record Colours(int grass, int foliage, int water) {
        public double score() { return VillageBiomes.score(grass, foliage, water); }
    }

    private static double lin(int c8) {
        double c = c8 / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** Relative luminance (0 black .. 1 white) of an 0xRRGGBB colour. */
    public static double luminance(int rgb) {
        return 0.2126 * lin(rgb >> 16 & 255) + 0.7152 * lin(rgb >> 8 & 255) + 0.0722 * lin(rgb & 255);
    }

    /** The darkness score: lower is darker. */
    public static double score(int grass, int foliage, int water) {
        return 0.45 * luminance(grass) + 0.45 * luminance(foliage) + 0.1 * luminance(water);
    }

    private static final Pattern SAND = Pattern.compile("desert|beach|dune");
    private static final Pattern TERRACOTTA = Pattern.compile("badlands|mesa");
    private static final Pattern SNOW = Pattern.compile("snowy|frozen|ice_|grove|jagged|frosted|glacier");
    private static final Pattern STONE = Pattern.compile("peaks|stony|windswept|gravelly|slopes");
    private static final Pattern WATER = Pattern.compile("ocean|river|lake|deep_");
    private static final Pattern MUSHROOM = Pattern.compile("mushroom");

    /** The ground family of a biome id (path part is enough): what the surface is made of. */
    public static String family(String biomeId) {
        String p = biomeId.contains(":") ? biomeId.substring(biomeId.indexOf(':') + 1) : biomeId;
        if (SNOW.matcher(p).find()) return "snow";
        if (TERRACOTTA.matcher(p).find()) return "terracotta";
        if (SAND.matcher(p).find()) return "sand";
        if (STONE.matcher(p).find()) return "stone";
        if (WATER.matcher(p).find()) return "water";
        if (MUSHROOM.matcher(p).find()) return "mushroom";
        return "grass";
    }

    /**
     * The biome the whole village takes: the darkest eligible biome of the footprint, or {@code start} when none is darker by the margin.
     *
     * @param counts   footprint samples per biome id
     * @param start    the biome at the village's start point
     * @param score    biome id -> {@link #score}
     * @param eligible biome id -> can host a village of the style family in question
     */
    public static String choose(Map<String, Integer> counts, String start, ToDoubleFunction<String> score, Predicate<String> eligible, Params p) {
        int total = 0;
        for (int n : counts.values()) total += n;
        if (total == 0 || counts.size() < 2) return start;
        double startScore = score.applyAsDouble(start);
        String best = start;
        double bestScore = startScore;
        String startFamily = family(start);
        for (Map.Entry<String, Integer> e : new java.util.TreeMap<>(counts).entrySet()) {   // sorted: ties resolve the same everywhere
            String id = e.getKey();
            if (id.equals(start) || e.getValue() < p.minShare() * total) continue;
            if (!p.crossFamily() && !family(id).equals(startFamily)) continue;
            if (!eligible.test(id)) continue;
            double s = score.applyAsDouble(id);
            if (s < bestScore - 1e-9) { best = id; bestScore = s; }
        }
        return bestScore <= startScore - p.margin() ? best : start;
    }

    /**
     * How much of the repaint a column at {@code d} blocks from the nearest village piece gets, 0..1: full within {@code repaintFull}, then a linear
     * fade to nothing at {@code repaintMargin}. The caller compares it with a per-column hash in [0,1) so the edge is stippled, not a hard square.
     */
    public static double repaintWeight(double d, Params p) {
        if (d <= p.repaintFull()) return 1;
        if (d >= p.repaintMargin()) return 0;
        return 1 - (d - p.repaintFull()) / (double) (p.repaintMargin() - p.repaintFull());
    }
}
