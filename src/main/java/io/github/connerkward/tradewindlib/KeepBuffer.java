package io.github.connerkward.tradewindlib;

import java.util.regex.Pattern;

/** MM-D507 pure rule: no structure start within a chunk buffer of the kept (older-world) chunks. */
public final class KeepBuffer {
    private KeepBuffer() {}

    /**
     * True when the start must be vetoed: its block bounding box, widened by {@code bufferChunks} chunks, touches a kept
     * chunk. {@code exempt} (nullable) matches structure ids that are never vetoed. buffer 0 = only direct overlap;
     * a negative buffer disables the rule.
     */
    public static boolean veto(KeepGround g, int minX, int minZ, int maxX, int maxZ, int bufferChunks, Pattern exempt, String id) {
        if (g == null || g.size() == 0 || bufferChunks < 0) return false;
        if (exempt != null && id != null && exempt.matcher(id).find()) return false;
        return g.keptNear(minX >> 4, minZ >> 4, maxX >> 4, maxZ >> 4, bufferChunks);
    }
}
