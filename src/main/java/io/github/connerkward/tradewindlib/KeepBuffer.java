package io.github.connerkward.tradewindlib;

import java.util.regex.Pattern;

/** MM-D507 pure rule: no structure start within a chunk buffer of the kept (older-world) chunks. */
public final class KeepBuffer {
    private KeepBuffer() {}

    /** Default {@link VetoSettings#keepFacingPattern}: ports-mod port towns (MM-D556 Q273 A). */
    public static final Pattern PORT_TOWNS = Pattern.compile("^tradewind_harbor_villages:port_town$");
    /** Blocks round a facing structure's pieces that its own layout keeps clear of kept chunks (ports-mod KeepLink.MARGIN; a building's grade rings reach 2 past its body). */
    public static final int FACING_MARGIN = 3;

    /**
     * MM-D556 Q273 A pure rule for a structure that may face kept water. Its start box is the hull of all pieces, and a town along a curved keep
     * edge has kept chunks inside that hull where no piece stands (river-port test: port town -118,-856, hull corner -162,-880 in kept chunk -11,-56,
     * no piece there), so the box cannot decide. The structure keeps every piece {@link #FACING_MARGIN} blocks clear itself (ports-mod: town
     * layout, dock and quay cells, placement-time writes); the veto here only refuses a start whose box centre lies in a kept chunk.
     */
    public static boolean facingVeto(KeepGround g, int minX, int minZ, int maxX, int maxZ) {
        if (g == null || g.size() == 0) return false;
        return g.isKeptBlock((minX + maxX) >> 1, (minZ + maxZ) >> 1);
    }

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
