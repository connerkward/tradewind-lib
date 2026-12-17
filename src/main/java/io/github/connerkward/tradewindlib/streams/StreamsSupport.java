// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.streams;

import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Streams water never hangs over air (gen8 floating stream water, 2026-12-16). Streams Reflowing carves at decoration step {@code lakes},
 * after Lost Cities built its city at step 0. Lost Cities is a feature, not a structure, so SR's structure shield does not see the buildings:
 * where a planned stream crosses a city building, SR overwrote the building's layer at its water level (y63) with water and left the hollow
 * room under it (air y60-62) as it was, so the water hung over a 3-block air pocket (gen8: 212 columns, 5 chunks of one city at 256..367,-1984..-1953).
 * Rule: while a Streams feature is being placed, a write of a water-bearing state is dropped when the block directly under it is air, so the
 * stream never writes water it cannot rest on; the block that was there (the building's floor) stays. Order-independent for the case seen:
 * the hollow below already exists when SR writes. Kill switch for A/B runs: -Dtradewind.streamSupport=false.
 */
public final class StreamsSupport {
    private StreamsSupport() {}

    public static final boolean ON = !"false".equals(System.getProperty("tradewind.streamSupport"));
    static final boolean LOG = "true".equals(System.getProperty("tradewind.streamSupport.log"));
    /** Water writes dropped this run (all threads). */
    public static final AtomicLong DROPPED = new AtomicLong();

    /** Pure: drop this write? {@code waterOut}: the new state carries water; {@code belowAir}: the block under the target is air. */
    public static boolean drop(boolean streamsFeature, boolean waterOut, boolean belowAir) {
        return streamsFeature && waterOut && belowAir;
    }

    // Per-thread stack of the level each running feature writes to: a Streams feature pushes its level, any other feature pushes null, so a
    // feature nested inside a Streams feature (a tree, a log) is not covered. Bounded: an exception that skips a pop cannot grow it forever.
    private static final ThreadLocal<ArrayDeque<Object>> STACK = ThreadLocal.withInitial(ArrayDeque::new);
    private static final Object NONE = new Object();

    public static void enter(Object level, boolean streams) {
        ArrayDeque<Object> s = STACK.get();
        if (s.size() > 64) s.clear();
        s.push(streams && ON ? level : NONE);
    }

    public static void exit() {
        ArrayDeque<Object> s = STACK.get();
        if (!s.isEmpty()) s.pop();
    }

    /** True while a Streams feature writes to this level on this thread. */
    public static boolean active(Object level) {
        ArrayDeque<Object> s = STACK.get();
        return !s.isEmpty() && s.peek() == level;
    }

    public static void dropped(int x, int y, int z, Object replaced) {
        long n = DROPPED.incrementAndGet();
        if (LOG) io.github.connerkward.tradewindlib.TradewindLib.LOGGER.info("streams support: dropped water at {} {} {} over air (kept {}) #{}", x, y, z, replaced, n);
    }
}
