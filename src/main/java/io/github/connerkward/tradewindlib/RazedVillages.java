package io.github.connerkward.tradewindlib;

import java.util.regex.Pattern;

/**
 * Pure selection logic of the razed-village overlay (MM-D507 Q198 = B): which ordinary village starts generate razed,
 * which of their pieces are inhabitants (dropped so no villager / golem is ever placed), and whether a raider camp is added.
 * No Minecraft types, so it is unit-tested.
 */
public final class RazedVillages {
    private RazedVillages() {}

    public static final int SALT_RAZE = 501, SALT_CAMP = 502, SALT_SIDE = 503;
    /** Pieces whose template places a villager, zombie villager or iron golem (vanilla pools village/.../villagers/*, village/common/iron_golem; other village mods name theirs the same). */
    public static final Pattern INHABITANT = Pattern.compile("(?i)(villagers?/|golem|/(unemployed|nitwit|villager)\\b)");

    /** Structure ids of towns that have, or get adopted as, a harbour (tradewind_harbor_villages port towns, ports-mod adoptPort targets: water / ocean / tidal villages, canal towns with a harbour). Decided from the id: the roll happens before any adoption. */
    public static final Pattern PORT_ID = Pattern.compile("(?i)(port_town|harbou?r|seafarer|tidal|ocean_village|water_village|village_ocean|canal_town_harbou?r|:port)");

    public static boolean portTown(String structureId) { return structureId != null && PORT_ID.matcher(structureId).find(); }

    /** The razed share for this structure: the configured share, times {@code portFactor} for a town with a port. */
    public static double effectiveShare(String structureId, double share, double portFactor) {
        return portTown(structureId) ? share * Math.max(0, Math.min(1, portFactor)) : share;
    }

    /** Same answer every time for one village start (world seed + start chunk). */
    public static boolean razed(long worldSeed, int chunkX, int chunkZ, double share) {
        if (share <= 0) return false;
        return RuinRules.unit(worldSeed, chunkX, 0, chunkZ, SALT_RAZE) < share;
    }

    public static boolean camp(long worldSeed, int chunkX, int chunkZ, double chance) {
        if (chance <= 0) return false;
        return RuinRules.unit(worldSeed, chunkX, 0, chunkZ, SALT_CAMP) < chance;
    }

    /** 0..3: which side of the village the camp sits on. */
    public static int campSide(long worldSeed, int chunkX, int chunkZ) {
        return (int) (RuinRules.unit(worldSeed, chunkX, 0, chunkZ, SALT_SIDE) * 4) & 3;
    }

    /** A village-tagged structure that is not already one of ours / already ruined. */
    public static boolean eligible(String structureId, boolean villageTagged, Pattern ids) {
        if (!villageTagged || structureId == null) return false;
        if (structureId.startsWith("tradewind_canal_villages:") || structureId.startsWith("tradewind_cliff_villages:") || structureId.startsWith("tradewind_harbor_villages:")) return false;
        String l = structureId.toLowerCase(java.util.Locale.ROOT);
        if (l.contains("razed") || l.contains("ruin") || l.contains("abandon") || l.contains("burnt")) return false;
        return ids.matcher(structureId).find();
    }

    /**
     * As {@link #eligible} for a structure owned by a village mod (it registered its id prefix with {@link RazedTowns#registerOwner}):
     * the owner's flag decides instead of the namespace exclusion and the id regex; the name checks (already razed / ruined / abandoned) still apply.
     */
    public static boolean eligibleOwned(String structureId, boolean ownerFlag) {
        if (!ownerFlag || structureId == null) return false;
        String l = structureId.toLowerCase(java.util.Locale.ROOT);
        return !(l.contains("razed") || l.contains("ruin") || l.contains("abandon") || l.contains("burnt"));
    }

    public static boolean inhabitant(String elementDescription) {
        return elementDescription != null && INHABITANT.matcher(elementDescription).find();
    }

    /** Start seed for the ruin pass of a razed village. */
    public static long ruinSeed(long worldSeed, int chunkX, int chunkZ) {
        return worldSeed ^ (((long) chunkZ << 32 | (chunkX & 0xFFFFFFFFL)) * 0x9E3779B97F4A7C15L);
    }
}
