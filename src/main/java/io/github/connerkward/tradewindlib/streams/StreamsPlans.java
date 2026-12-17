package io.github.connerkward.tradewindlib.streams;

import java.nio.file.Path;

/**
 * The current world's {@link StreamsPlan}: an {@link SrFile} whenever Streams Reflowing is loaded, else {@link NoPlan}. Set at server start.
 * The plate directory need not exist yet: on a fresh world SR creates it a few seconds after server start, and {@link SrFile} reads each plate
 * lazily (a missing plate = not ready). gen8 (2026-12-16) ran with NoPlan because the directory was checked at start: all 92 waterfall-village
 * sites were refused "no Streams plan for the window (none)".
 */
public final class StreamsPlans {
    private StreamsPlans() {}
    private static volatile StreamsPlan current = NoPlan.INSTANCE;

    public static StreamsPlan current() { return current; }

    /** {@code overworld} yields the overworld ServerLevel lazily; only used by the reflect backend (-Dtradewind.streams.backend=reflect, the spike). */
    public static void init(Path worldRoot, boolean streamsLoaded, java.util.function.Supplier<Object> overworld) {
        Path dir = worldRoot.resolve("streamsreflowing").resolve("minecraft_overworld");
        current = forWorld(dir, streamsLoaded, overworld);
    }

    static StreamsPlan forWorld(Path dir, boolean streamsLoaded, java.util.function.Supplier<Object> overworld) {
        if (!streamsLoaded) return NoPlan.INSTANCE;
        SrFile f = new SrFile(dir);
        StreamsPlan p = "reflect".equals(System.getProperty("tradewind.streams.backend")) ? new SrReflect(f, overworld) : f;
        return new KeepBanded(p, () -> {          // StreamsKeepBand: nothing is carved in the keep band, so the plan has nothing there
            var g = io.github.connerkward.tradewindlib.KeepGround.current();
            int w = io.github.connerkward.tradewindlib.RazedConfig.STREAM_KEEP_BAND.get();
            return g == null || w <= 0 ? null : g.band(w);
        });
    }

    public static void clear() { current = NoPlan.INSTANCE; }
}
