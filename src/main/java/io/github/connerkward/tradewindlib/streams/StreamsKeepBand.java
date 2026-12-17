// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.streams;

import io.github.connerkward.tradewindlib.KeepBand;
import io.github.connerkward.tradewindlib.KeepGround;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Streams near the keep seam (gen8 floating streams, 2026-12-16). Streams Reflowing plans its channels from the generator's noise heights
 * ({@code getBaseHeight} / the density router, no blending). A new chunk within the blending range of a kept (older-world, unstamped) chunk gets
 * terrain blended toward the kept terrain, so near a kept coast the real ground lies up to 30+ blocks under the planned water: SR carved its
 * channel at the planned y and left the water hanging in the air. Rule: no Streams feature (namespace {@code streamsreflowing}: carver, flow,
 * water skin, vegetation, snow cleanup) is placed in a chunk within {@code band} chunks of a kept chunk; the stream simply ends (or starts) at the
 * band edge, on unblended ground. Config {@code streamKeepBand} (default 8 = the vanilla height-blending range of 7 chunks + 1, because the carver
 * also writes 16 blocks into the neighbouring chunks).
 */
public final class StreamsKeepBand {
    private StreamsKeepBand() {}

    public static final String NAMESPACE = "streamsreflowing";
    /** Stream feature placements skipped this run (all threads). */
    public static final AtomicLong SKIPPED = new AtomicLong();

    /** Pure: must a feature of {@code namespace} at block (x, z) be skipped? */
    public static boolean skip(KeepBand band, String namespace, int x, int z) {
        return band != null && NAMESPACE.equals(namespace) && band.nearBlock(x, z);
    }

    /** Runtime check: overworld only, the running world's keep table, config width. */
    public static boolean skip(String namespace, boolean overworld, int x, int z, int width) {
        if (!overworld || width <= 0 || !NAMESPACE.equals(namespace)) return false;
        KeepGround g = KeepGround.current();
        if (g == null || g.size() == 0) return false;
        if (!skip(g.band(width), namespace, x, z)) return false;
        SKIPPED.incrementAndGet();
        return true;
    }
}
