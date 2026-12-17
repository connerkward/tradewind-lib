package io.github.connerkward.tradewindlib.siting;

/** One sampling of a {@link TerrainView} over a {@link Footprint}: every rule reads this, so the terrain is sampled once per start. */
public final class Grid {
    public final Footprint fp;
    public final int nx, nz;
    public final int[] ground, surface;
    public final int sea;

    private Grid(Footprint fp, int sea) {
        this.fp = fp; this.nx = fp.nx(); this.nz = fp.nz(); this.sea = sea;
        this.ground = new int[nx * nz]; this.surface = new int[nx * nz];
    }

    public static Grid sample(TerrainView v, Footprint fp) {
        Grid g = new Grid(fp, v.sea());
        for (int j = 0; j < g.nz; j++) for (int i = 0; i < g.nx; i++) {
            int x = fp.x(i), z = fp.z(j);
            g.ground[j * g.nx + i] = v.ground(x, z);
            g.surface[j * g.nx + i] = v.surface(x, z);
        }
        return g;
    }

    public int size() { return nx * nz; }
    public boolean wet(int k) { return surface[k] - ground[k] > TerrainView.MAX_WATER; }
    public int x(int k) { return fp.x(k % nx); }
    public int z(int k) { return fp.z(k / nx); }
}
