package io.github.connerkward.tradewindlib;

/**
 * Regular landings (DECISIONS 2026-12-09 quay steps; check: tools/rugged-villages/access.py). Along every straight quay or canal
 * edge of a street or lot, two cells in {@link #EVERY} are a block at water level (top 1 above the water, like the plan's own
 * LANDING notches) with a stair behind it rising to the street, so a boat can come alongside and a swimmer can climb out.
 * Pure functions of the plan, so a landing cell and the stair behind it always agree.
 */
public final class QuayLandings {
    private QuayLandings() {}

    public static final int EVERY = 8, AT = 3;   // cells [3, 4] of every 8 along the edge
    /** index = Plan stairDir code: 0 +u, 1 -u, 2 +v, 3 -v */
    public static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private static boolean water(Plan p, int u, int v) { return Plan.isWater(p.get(u, v)); }
    private static int waterSides(Plan p, int u, int v) { int n = 0; for (int[] d : DIRS) if (water(p, u + d[0], v + d[1])) n++; return n; }
    private static boolean walkable(byte t) { return t == Plan.STREET || t == Plan.MARKET || t == Plan.LOT || t == Plan.BRIDGE; }   // lots too (a canal wall behind gardens is as sheer); BRIDGE is the land under a bridge approach

    /** Direction index toward the water when (u, v) is a regular landing block on a straight edge, else -1. */
    public static int landingDir(Plan p, int u, int v) {
        byte me = p.get(u, v);
        if ((me != Plan.STREET && me != Plan.LOT && me != Plan.BRIDGE) || waterSides(p, u, v) != 1) return -1;
        int k = -1;
        for (int i = 0; i < 4; i++) if (water(p, u + DIRS[i][0], v + DIRS[i][1])) k = i;
        int a = k < 2 ? v : u, bu = k < 2 ? 0 : 1, bv = k < 2 ? 1 : 0;            // a = coordinate along the edge
        int m = Math.floorMod(a, EVERY);
        if (m != AT && m != AT + 1) return -1;
        int iu = u - DIRS[k][0], iv = v - DIRS[k][1];                              // the cell behind (away from the water)
        if (!walkable(p.get(iu, iv)) || waterSides(p, iu, iv) != 0) return -1;
        for (int s = -5; s <= 5; s++) {                                            // clear run along the edge: no other water (a leg mouth with its bridge ramps), notch, pier or stair
            byte n = p.get(u + bu * s, v + bv * s), nin = p.get(iu + bu * s, iv + bv * s);
            if (Plan.isWater(n) || Plan.isWater(nin)) return -1;
            if (Math.abs(s) <= 3 && (n == Plan.LANDING || n == Plan.PIER || n == Plan.STAIR || nin == Plan.STAIR)) return -1;
            if (Math.abs(s) <= 1 && !walkable(n)) return -1;
        }
        return k;
    }

    /** Direction index (the stair rises that way, away from the water) when (u, v) is the stair behind a landing block, else -1. */
    public static int stepDir(Plan p, int u, int v) {
        for (int i = 0; i < 4; i++) {
            int k = landingDir(p, u + DIRS[i][0], v + DIRS[i][1]);
            if (k == i) return k ^ 1;    // the water lies beyond the landing in direction i; the stair rises the opposite way
        }
        return -1;
    }
}
