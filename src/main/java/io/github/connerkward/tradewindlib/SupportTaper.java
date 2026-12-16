package io.github.connerkward.tradewindlib;

/**
 * Support columns: the built (masonry) part is capped at a visible height; below it the column continues as natural terrain,
 * shaped as a talus mound that widens toward the ground (1 block of radius per block of drop, like vanilla beard adaptation).
 * Pure functions, no Minecraft types, so they are unit-tested directly.
 */
public final class SupportTaper {
    private SupportTaper() {}

    /** deepest foundation drop the planner accepts; set from config (ruggedSupportFillDepth) before planning, default 24 */
    public static volatile int fillDepth = 24;

    /** y of the lowest built block of a column carrying a floor at {@code ytop}: ytop - cap + 1 */
    public static int builtBottom(int ytop, int cap) { return ytop - Math.max(1, cap) + 1; }

    /** highest natural y of the mound directly under the built part */
    public static int moundTop(int ytop, int cap) { return builtBottom(ytop, cap) - 1; }

    /** mound radius: one block per block of drop from {@code moundTop} to the ground, at most {@code maxR}; 0 when no natural fill is needed */
    public static int radius(int ytop, int cap, int ground, int maxR) { return Math.max(0, Math.min(maxR, moundTop(ytop, cap) - ground)); }

    /** top y of the natural fill at horizontal (chebyshev) distance d from the column; below or at the ground means nothing to place */
    public static int topAt(int ytop, int cap, int d) { return moundTop(ytop, cap) - d; }

    /** natural block id for a cell {@code depth} blocks below the mound surface, given the local surface block id (as "minecraft:grass_block") */
    public static String natural(String surface, int depth) {
        String s = surface.startsWith("minecraft:") ? surface.substring(10) : surface;
        return "minecraft:" + switch (s) {
            case "grass_block", "podzol", "mycelium", "rooted_dirt", "dirt_path", "moss_block" -> depth == 0 ? s.equals("dirt_path") || s.equals("rooted_dirt") ? "grass_block" : s : depth < 4 ? "dirt" : "stone";
            case "coarse_dirt", "dirt" -> depth < 4 ? s : "stone";
            case "sand" -> depth < 4 ? "sand" : "sandstone";
            case "red_sand" -> depth < 4 ? "red_sand" : "red_sandstone";
            case "snow_block", "powder_snow" -> depth < 3 ? "snow_block" : "stone";
            case "gravel" -> "gravel";
            default -> s;
        };
    }
}
