package io.github.connerkward.tradewindlib.streams;

import java.util.List;

/**
 * The planned streams of Streams Reflowing (SR) as the siting rules see them. The backend reads SR's own plan
 * files, SR being an "All Rights Reserved / not for analysis" mod, so nothing here may go into a published jar or folder. Soft dependency: with SR absent
 * {@link StreamsPlans#current()} is {@link NoPlan}, every answer is "unknown" and the waterfall village simply does not start.
 */
public interface StreamsPlan {
    /** True when every plate touching the box has a built plan. At structure_starts SR defers the status until its plates are ready, so this holds in real generation. */
    boolean ready(int minX, int minZ, int maxX, int maxZ);

    /** True when a planned channel column lies within {@code pad} blocks of the box (the channel's half-width counted) at water surface y of at least {@code minY}. */
    boolean waterWithin(int minX, int minZ, int maxX, int maxZ, int pad, int minY);

    /** Falls (cascade rule, see {@link Falls}) whose lip lies in the box. */
    List<Falls.Fall> falls(int minX, int minZ, int maxX, int maxZ);

    /** The planned channel at a column, or null when none is there. */
    Cell cell(int x, int z);

    String name();

    /** channel water surface y (plan y; built water was observed up to 2 blocks lower), half-width, and the flow direction of the nearest segment */
    record Cell(double waterY, double halfWidth, double flowDx, double flowDz) {}
}
