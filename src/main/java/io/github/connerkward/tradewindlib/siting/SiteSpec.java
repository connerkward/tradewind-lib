package io.github.connerkward.tradewindlib.siting;

/**
 * Thresholds one generator asks of the footprint rules (doc 2026-12-16-village-placement-pass s2.2). {@code floorY} is the lowest y the
 * structure stands on (a start's bounding-box minY), {@code Integer.MIN_VALUE} when unknown (the support/pad-water rules then skip).
 */
public record SiteSpec(int maxRelief, double maxWetShare, int maxSlope8, int floorY, double maxHangShare, double maxPadWaterShare, int streamKeepOff, double maxShallowShare) {
    /** the seven-argument form: shallow water is not checked ({@code maxShallowShare} 1.0) */
    public SiteSpec(int maxRelief, double maxWetShare, int maxSlope8, int floorY, double maxHangShare, double maxPadWaterShare, int streamKeepOff) {
        this(maxRelief, maxWetShare, maxSlope8, floorY, maxHangShare, maxPadWaterShare, streamKeepOff, 1.0);
    }

    public static final int NO_FLOOR = Integer.MIN_VALUE;

    /** third-party start: relief and wet share from the veto config, support and pad-water on, no slope rule, stay 10 off planned streams */
    public static SiteSpec veto(int maxRelief, double maxWetShare, int floorY) {
        return new SiteSpec(maxRelief, maxWetShare, 0, floorY, 0.30, 0.05, 10, 1.0);
    }
}
