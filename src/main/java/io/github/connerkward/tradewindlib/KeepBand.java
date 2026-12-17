// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib;

import java.util.BitSet;
import java.util.Collection;

/**
 * The chunks within {@code n} chunks (Chebyshev) of a kept chunk, kept chunks included: the band where new terrain is blended toward the
 * kept (older-world) terrain. Built once from the keep set as a separable max filter over the padded bounding box; queries are O(1).
 * Pure (no Minecraft types) so it is unit-tested.
 */
public final class KeepBand {
    private final int n, minCx, minCz, w, h;
    private final BitSet bits;

    private KeepBand(int n, int minCx, int minCz, int w, int h, BitSet bits) {
        this.n = n; this.minCx = minCx; this.minCz = minCz; this.w = w; this.h = h; this.bits = bits;
    }

    public int width() { return n; }

    /** Band for kept chunk keys ({@link KeepGround#key}); null when {@code n < 0} or nothing is kept. n = 0 is the keep set itself. */
    public static KeepBand build(Collection<Long> keptKeys, int n) {
        if (n < 0 || keptKeys.isEmpty()) return null;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long k : keptKeys) {
            int cx = (int) (k >> 32), cz = (int) k;
            x0 = Math.min(x0, cx); x1 = Math.max(x1, cx); z0 = Math.min(z0, cz); z1 = Math.max(z1, cz);
        }
        int minCx = x0 - n, minCz = z0 - n, w = x1 - x0 + 1 + 2 * n, h = z1 - z0 + 1 + 2 * n;
        int[] kept = new int[w * h];
        for (long k : keptKeys) kept[((int) k - minCz) * w + ((int) (k >> 32) - minCx)] = 1;
        // rows: a cell is set when any kept cell lies within n along x (prefix sums), then the same along z
        int[] rows = new int[w * h];
        for (int z = 0; z < h; z++) {
            int[] pre = new int[w + 1];
            for (int x = 0; x < w; x++) pre[x + 1] = pre[x] + kept[z * w + x];
            for (int x = 0; x < w; x++) rows[z * w + x] = pre[Math.min(w, x + n + 1)] - pre[Math.max(0, x - n)] > 0 ? 1 : 0;
        }
        BitSet bits = new BitSet(w * h);
        for (int x = 0; x < w; x++) {
            int[] pre = new int[h + 1];
            for (int z = 0; z < h; z++) pre[z + 1] = pre[z] + rows[z * w + x];
            for (int z = 0; z < h; z++) if (pre[Math.min(h, z + n + 1)] - pre[Math.max(0, z - n)] > 0) bits.set(z * w + x);
        }
        return new KeepBand(n, minCx, minCz, w, h, bits);
    }

    /** True for a kept chunk or a chunk within {@code n} chunks of one. */
    public boolean near(int cx, int cz) {
        int x = cx - minCx, z = cz - minCz;
        return x >= 0 && z >= 0 && x < w && z < h && bits.get(z * w + x);
    }

    public boolean nearBlock(int x, int z) { return near(x >> 4, z >> 4); }
}
