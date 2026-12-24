package io.github.connerkward.tradewindlib;

/**
 * The wagon rule (MM-D497): every main gate of a village or town wall is large enough for the largest wagon in the pack.
 *
 * <p>Measured from the jars (Vineflower, 2026-12-14): Trotting Wagons {@code TWEntityTypes} conestoga / royal / armored wagon all
 * {@code sized(3.0, 2.9)}; the pair of horses harnessed beside it stands at x +-1.0 (conestoga, armored) or +-1.1 (royal) from the
 * wagon axis ({@code AbstractWagon.horseX}) and a horse is 1.40 wide, so the team is 2 * (1.1 + 0.70) = 3.6 wide; the driver sits at
 * y 1.2..1.45 on the wagon and is 1.8 tall, so the rider's head is about 3.3 above the wagon's floor. Wagon Wear's push cart is
 * 1.4 x 0.8 and Icy's Better Horses' large horse cart model is 2.6 wide, 3.1 tall: both smaller.
 *
 * <p>Clear opening = team width (3.6, rounded up to 4) + 1 block margin each side = 6, rounded up to an odd 7 so it centres on a
 * road; height = rider top (3.3, rounded up to 4) + 1 = 5.
 */
public final class WagonGate {
    public static final double WAGON_W = 3.0, WAGON_H = 2.9, TEAM_W = 3.6, RIDER_TOP = 3.3;
    /** Clear width (cells across the road) of a main gate. */
    public static final int MAIN_W = oddUp((int) Math.ceil(TEAM_W) + 2);
    /** Clear height (air blocks above the passage floor) of a main gate. */
    public static final int MAIN_H = (int) Math.ceil(RIDER_TOP) + 1;

    /** Clear width of any entry a road or bridge uses (side gates, streets behind them, bridge ends): the wagon plus a margin (MM-112). Pedestrian-only gates may stay narrower. */
    public static final int ENTRY_W = (int) Math.ceil(WAGON_W) + 1;

    public static int oddUp(int n) { return (n & 1) == 0 ? n + 1 : n; }

    /** True when a gate's clear opening is big enough for a wagon. */
    public static boolean meets(int width, int height) { return width >= MAIN_W && height >= MAIN_H; }

    private WagonGate() {}
}
