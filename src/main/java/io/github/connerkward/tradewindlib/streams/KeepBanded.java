// Conner Ward via Opus 5.5 2026
package io.github.connerkward.tradewindlib.streams;

import io.github.connerkward.tradewindlib.KeepBand;

import java.util.List;
import java.util.function.Supplier;

/**
 * A plan with the {@link StreamsKeepBand} applied: no channel and no fall inside the keep band, because none is carved there. Readiness and
 * {@code waterWithin} (a veto: saying "water near" is the safe answer) pass through unchanged.
 */
public final class KeepBanded implements StreamsPlan {
    private final StreamsPlan inner;
    private final Supplier<KeepBand> band;      // null band = rule off

    public KeepBanded(StreamsPlan inner, Supplier<KeepBand> band) { this.inner = inner; this.band = band; }

    private boolean in(double x, double z) {
        KeepBand b = band.get();
        return b != null && b.nearBlock((int) Math.floor(x), (int) Math.floor(z));
    }

    @Override public boolean ready(int a, int b, int c, int d) { return inner.ready(a, b, c, d); }
    @Override public boolean waterWithin(int a, int b, int c, int d, int pad, int minY) { return inner.waterWithin(a, b, c, d, pad, minY); }
    @Override public Cell cell(int x, int z) { return in(x, z) ? null : inner.cell(x, z); }
    @Override public List<Falls.Fall> falls(int a, int b, int c, int d) {
        return inner.falls(a, b, c, d).stream().filter(f -> !in(f.x(), f.z()) && !in(f.fx(), f.fz())).toList();
    }
    @Override public String name() { return inner.name() + "+keepBand"; }
}
