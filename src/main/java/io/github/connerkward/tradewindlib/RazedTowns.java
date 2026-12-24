package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * Razed (ruined) towns as a feature every village mod switches on or off (MM-D538). One shared implementation: {@link RazedGen} (the overlay on
 * finished village starts), {@link RuinPiece} (the raze pass) and {@link RuinProcessor} (a ruined template for an add-on).
 * <p>Public API: {@link #isRazed(ServerLevel, BlockPos)} (the village start at / near a position holds a ruin piece) and
 * {@link #isRazedStart(long, int, int, String)} (the deterministic roll, no world access).
 * <p>A village mod registers its structure ids with {@link #registerOwner} and its own flag; its structures can be razed only while the flag is on.
 * Structures nobody owns are ordinary villages: razed by the Lib share (config {@code razedVillageShare}, 25%) under the Lib master switch.
 */
public final class RazedTowns {
    private RazedTowns() {}

    /** Where the overlay reads its numbers. Lib's own config by default; canal-towns overrides it with its older keys. */
    public interface Settings {
        boolean master();
        double share();
        Pattern ids();
        double camp();
        /** Multiplier of the razed share for a town with a port (config portRazedFactor, default 0.2). */
        default double portFactor() {
            try { return RazedConfig.PORT_FACTOR.get(); } catch (IllegalStateException e) { return 0.2; }   // config not loaded yet (tests, early calls)
        }
    }

    private static final Map<String, BooleanSupplier> OWNERS = new ConcurrentHashMap<>();
    private static volatile Settings override;

    /** Structure ids starting with {@code idPrefix} belong to a village mod whose flag is {@code flag}: razed only while it reads true. Longest prefix wins. */
    public static void registerOwner(String idPrefix, BooleanSupplier flag) { OWNERS.put(idPrefix, flag); }

    private static volatile java.util.function.BiFunction<String, Long, String> landmarks;

    /**
     * Ruined landmark buildings for razed villages (MM-640). {@code pick} gets the village's shared style ({@link Palettes#styleId}) and a seed of its own and answers
     * a template id, or several with commas between them (the first that finds room is built), or null for none. JDK types only, so a mod can register by reflection. The template: a ruin already, floor in layer 0, door on the side x = 0.
     */
    public static void registerLandmarks(java.util.function.BiFunction<String, Long, String> pick) { landmarks = pick; }

    static String landmark(String style, long seed) {
        var pick = landmarks;
        return pick == null ? null : pick.apply(style, seed);
    }

    /** Replace the settings source (canal-towns keeps its original config keys working through this). */
    public static void overrideSettings(Settings s) { override = s; }

    public static Settings settings() {
        Settings s = override;
        return s != null ? s : RazedConfig.settings();
    }

    /** The owner's flag for this structure id, or null when no village mod owns it (an ordinary village). A flag that cannot be read yet counts as on. */
    public static Boolean ownerFlag(String structureId) {
        if (structureId == null) return null;
        String best = null;
        for (String p : OWNERS.keySet()) if (structureId.startsWith(p) && (best == null || p.length() > best.length())) best = p;
        if (best == null) return null;
        try { return OWNERS.get(best).getAsBoolean(); } catch (IllegalStateException e) { return true; }
    }

    /** Pure decision (unit-tested): is a village start of {@code structureId} at chunk (cx, cz) razed under these settings? */
    static boolean decide(boolean master, double share, Pattern ids, Boolean ownerFlag, boolean villageTagged, long seed, int cx, int cz, String structureId) {
        return decide(master, share, 1.0, ids, ownerFlag, villageTagged, seed, cx, cz, structureId);
    }

    static boolean decide(boolean master, double share, double portFactor, Pattern ids, Boolean ownerFlag, boolean villageTagged, long seed, int cx, int cz, String structureId) {
        share = RazedVillages.effectiveShare(structureId, share, portFactor);
        if (!master || share <= 0) return false;
        boolean ok = ownerFlag != null ? RazedVillages.eligibleOwned(structureId, ownerFlag) : RazedVillages.eligible(structureId, villageTagged, ids);
        return ok && RazedVillages.razed(seed, cx, cz, share);
    }

    /** The roll used by the overlay itself (structure id and village tag known). */
    public static boolean razedStart(long seed, int cx, int cz, String structureId, boolean villageTagged) {
        Settings s = settings();
        return decide(s.master(), s.share(), s.portFactor(), s.ids(), ownerFlag(structureId), villageTagged, seed, cx, cz, structureId);
    }

    /**
     * Deterministic, world-access-free: would the village start of {@code structureId} (null = unknown, assumed an ordinary eligible village)
     * at chunk (cx, cz) of a world with {@code seed} generate razed? Same roll as the overlay. Soft-dependency callers (civ-layer, caravan-roads) use this by reflection.
     */
    public static boolean isRazedStart(long seed, int cx, int cz, String structureId) {
        try {
            Settings s = settings();
            if (structureId == null) return s.master() && s.share() > 0 && RazedVillages.razed(seed, cx, cz, s.share());   // unknown id: assumed not a port
            return razedStart(seed, cx, cz, structureId, true);
        } catch (IllegalStateException e) {
            return false;   // config not loaded yet
        }
    }

    /**
     * An add-on of a village mod (windmill, water wheel, drawbridge, harbor docks) standing in a village start: built as a ruin of itself?
     * Yes when the start is razed AND the add-on's own flag is on. With the flag off the add-on is intact even in a razed town.
     */
    public static boolean addonRuined(boolean addonFlag, boolean startRazed) { return addonFlag && startRazed; }

    /** True when the village start at / near {@code pos} (nearest within 96 blocks) holds a ruin piece (either registered id). Loaded start data only. */
    public static boolean isRazed(ServerLevel level, BlockPos pos) {
        try {
            var start = villageStart(level, pos);
            return start != null && isRazedStart(start);
        } catch (RuntimeException e) {
            return false;   // best-effort
        }
    }

    /** Does this start hold a ruin piece? */
    public static boolean isRazedStart(net.minecraft.world.level.levelgen.structure.StructureStart start) {
        for (StructurePiece pc : start.getPieces()) if (pc instanceof RuinPiece) return true;
        return false;
    }

    /** The village start (village-tagged or owned by a village mod) whose box holds, or is nearest to, {@code pos} within 96 blocks; null if none. */
    public static net.minecraft.world.level.levelgen.structure.StructureStart villageStart(ServerLevel level, BlockPos pos) {
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        java.util.Set<net.minecraft.world.level.levelgen.structure.Structure> villages = new java.util.HashSet<>();
        for (var holder : reg.getTagOrEmpty(StructureTags.VILLAGE)) villages.add(holder.value());
        for (var e : reg.entrySet()) { if (ownerFlag(e.getKey().location().toString()) != null && e.getValue().step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES) villages.add(e.getValue()); }
        net.minecraft.world.level.levelgen.structure.StructureStart best = null;
        double bestD = Double.MAX_VALUE;
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            for (var st : level.structureManager().startsForStructure(new ChunkPos(cx + dx, cz + dz), villages::contains)) {
                if (!st.isValid()) continue;
                var bb = st.getBoundingBox();
                double d = bb.isInside(pos) ? 0 : bb.getCenter().distSqr(pos);
                if (d < bestD) { bestD = d; best = st; }
            }
        }
        return best == null || bestD > 96.0 * 96.0 ? null : best;
    }
}
