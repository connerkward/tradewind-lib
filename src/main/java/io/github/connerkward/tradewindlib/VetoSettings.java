package io.github.connerkward.tradewindlib;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The tunables of the structure-start veto. The library has no config file of its own yet: the mod that owns the config keys
 * (today Tradewind: River and Canal Villages, file tradewind_canal_villages-common.toml) implements this and registers it with
 * {@link TradewindLib#setSettings}. With nothing registered the veto does nothing.
 */
public interface VetoSettings {
    int keepAreaBuffer();
    /** Nullable: ids exempt from the keep-area buffer. */
    Pattern keepExceptPattern();
    boolean majorSpacingEnabled();
    List<? extends String> majorStructureSpacing();
    int majorSpacingChunks();
    int majorSpacingUndergroundChunks();
    Set<String> oceanAdjacentIds();
    boolean noFloatOnWater();
    Pattern floatAllowPattern();
    Pattern siteCheckPattern();
    Pattern siteFlatPattern();
    int siteMaxRelief();
    int siteFlatMaxRelief();
    double siteMaxWetShare();
    boolean lostCityVeto();
    /** MM-D533: chunks around kept (older-world) WATER inside which a float-checked start is vetoed, because blended new chunks hide the water from the sampling. 0 = off. */
    default int keepWaterBuffer() { return 8; }
    /**
     * MM-D556 Q273 A: structures that may FACE kept (older-world) water and keep their own pieces {@link KeepBuffer#FACING_MARGIN} blocks clear of
     * kept chunks: the keep-area buffer only refuses a start centred in a kept chunk ({@link KeepBuffer#facingVeto}), and the keep-water rule does
     * not apply (their own site test reads the kept chunks' real ground). Nullable = none (the default). OFF by default since the port-sites test
     * (2026-12-17): new chunks beside kept water are blended down into it, so a town planned from generator heights stood in the sea (1416,119).
     */
    default Pattern keepFacingPattern() { return null; }   // off (2026-12-17): see KeepBuffer.PORT_TOWNS; a settings implementation may return it
    /**
     * Footprint rule G3: most share of footprint columns that may hold deep water (the lower of this and siteMaxWetShare applies). Design 2026-12-16: 0.15;
     * MM-D557 (Conner, Q274 A): 0.25, so a village may stand on a river bank, with the bank under its edge pieces built up (VillageBank).
     */
    default double footprintMaxWetShare() { return 0.25; }
    /**
     * Footprint rule G3s: most share of footprint columns that may hold any water at all, shallow included (G3 only counts depth over 2). 1.0 = off.
     * 0.30 since MM-D557: at 0.25 it refused every site G3's new 25% allows (deep water is water too); 0.30 still refuses the 35%-wet sunken
     * village_plains of gen7 at -480,-2624, which G3s was made for.
     */
    default double footprintMaxShallowShare() { return 0.30; }
    /** MM-626: a house of a land village with water on at least this share of its own plot is left out ({@link io.github.connerkward.tradewindlib.siting.DryHouses}). 1.0 = off. */
    default double houseMaxWetShare() { return 0.15; }
    /** Footprint rule G6: most share of footprint columns lying more than 3 blocks below the structure's lowest y (a rigid pad hanging in the air). */
    default double footprintMaxHangShare() { return 0.30; }
    /**
     * Rule W1 surface-water (2026-12-17): regex (find) of third-party surface structures whose surface pieces must not lie over planned water (noise water,
     * low ground within reach of a river biome's Navigable Rivers disks, a Streams channel). Ids matching {@link #floatAllowPattern} or the village site
     * check are never tested. Nullable or empty = off.
     */
    default Pattern surfaceWaterPattern() { return SURFACE_WATER_DEFAULT; }
    /** W1: most share of the sampled surface-piece columns (+4 margin) that may be planned water. */
    default double surfaceWaterMaxShare() { return 0.10; }

    /** Terrain fit (MM-D633): a rigid surface structure that would stand on a pedestal or overhang a drop is moved or vetoed. Off = never checked. */
    default boolean terrainFitEnabled() { return true; }
    /** Terrain fit: blocks of air under a column's lowest surface piece that still count as seated. */
    default int terrainFitTolerance() { return 4; }
    /** Terrain fit: most share of the covered columns that may hang above that tolerance. */
    default double terrainFitMaxHang() { return 0.15; }
    /** Terrain fit: deepest the structure may be sunk into the slope, in blocks. */
    default int terrainFitMaxSink() { return 8; }
    /** Terrain fit: farthest a start may be slid sideways to find ground (blocks; jigsaw structures only, others are vetoed instead). */
    default int terrainFitMaxShift() { return 48; }
    /**
     * Terrain fit: regex (find) of ids that stand where they stand by design (sea islands, volcanoes, boss arenas, our own sited towns, bridges, ships) and are
     * never tested. Jigsaw structures that do not project their start to a heightmap (a fixed y, like an arena) are never tested either.
     */
    default Pattern terrainFitExemptPattern() { return TERRAIN_FIT_EXEMPT_DEFAULT; }
    String TERRAIN_FIT_EXEMPT_IDS = "^(spawn:|bosses_of_mass_destruction:|volcanoes:|aquamirae:|netherman:|seadwellers:|treasures_of_the_dead:sea_fortress|joshie:|tradewind_[a-z_]+:|paraglider:|betteroceanmonuments:|block_factorys_bosses:kraken_ship)";
    Pattern TERRAIN_FIT_EXEMPT_DEFAULT = Pattern.compile(TERRAIN_FIT_EXEMPT_IDS);

    /**
     * Default of {@link #surfaceWaterPattern}. Survey of gen7 + gen8 (2026-12-17, surface pieces with water on half their 2-8 block ring): the labyrinth at
     * 278,-697 (ring 99% water), immersive_pillagers:remains 2 of 58, lowlands_clothing:abandonnedlogcabin 1 of 1, plus the illager huts/towers/forts and
     * Friends and Foes' illusioner buildings, which stand on the same kind of ground. aquamirae:surface (6 of 8 in water) is an ice-sea structure: not listed.
     */
    String SURFACE_WATER_IDS = "^(illagerinvasion:(labyrinth|illager_fort|illusioner_tower|firecaller_hut|sorcerer_hut)|immersive_pillagers:remains"
            + "|lowlands_clothing:(abandonnedlogcabin|pillagerlogcabin)|friendsandfoes:illusioner_(shack|training_grounds))$";
    Pattern SURFACE_WATER_DEFAULT = Pattern.compile(SURFACE_WATER_IDS);
}
