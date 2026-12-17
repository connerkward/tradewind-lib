package io.github.connerkward.tradewindlib.siting;

/** The FULL footprint rectangle (never a centre point) sampled on a grid. Stride 8 is the default: Tectonic cells are 4 wide, finer is pointless. */
public record Footprint(int minX, int minZ, int maxX, int maxZ, int stride) {
    public static final int DEFAULT_STRIDE = 8;

    /** Grid over the box with the smallest stride >= {@code stride} that keeps the grid at or under {@code maxPoints} samples. */
    public static Footprint of(int minX, int minZ, int maxX, int maxZ, int stride, int maxPoints) {
        int s = Math.max(1, stride);
        while (count(minX, maxX, s) * count(minZ, maxZ, s) > maxPoints) s += 4;
        return new Footprint(minX, minZ, maxX, maxZ, s);
    }

    static int count(int lo, int hi, int s) { return (hi - lo) / s + 1 + (((hi - lo) % s) != 0 ? 1 : 0); }

    public int nx() { return count(minX, maxX, stride); }
    public int nz() { return count(minZ, maxZ, stride); }
    public int x(int i) { return Math.min(minX + i * stride, maxX); }
    public int z(int j) { return Math.min(minZ + j * stride, maxZ); }
    public Footprint grow(int by) { return new Footprint(minX - by, minZ - by, maxX + by, maxZ + by, stride); }
    public boolean intersects(int ox0, int oz0, int ox1, int oz1) { return ox0 <= maxX && ox1 >= minX && oz0 <= maxZ && oz1 >= minZ; }
}
