package io.github.connerkward.tradewindlib.siting;

/** What the site rules read: ground and surface heights at a column. Implemented over noise heights at structure start, over real blocks at FULL, and by fakes in tests. */
public interface TerrainView {
    /** A column is wet when its surface is more than this above its ground (StartVeto.MAX_WATER). */
    int MAX_WATER = 2;
    /** top of the ocean floor / natural ground (OCEAN_FLOOR_WG) */
    int ground(int x, int z);
    /** top including water (WORLD_SURFACE_WG) */
    int surface(int x, int z);
    int sea();
    /** Dry in the heights, but flooded one block deep when the surface is painted (vanilla's swamp rule). */
    default boolean puddle(int x, int z) { return false; }
    default boolean wet(int x, int z) { return surface(x, z) - ground(x, z) > MAX_WATER; }
}
