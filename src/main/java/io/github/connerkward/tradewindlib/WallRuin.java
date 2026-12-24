package io.github.connerkward.tradewindlib;

/**
 * How much of a village wall still stands in a razed village (MM-629). Pure: a share of the wall's old height for every place along its line, the same in every
 * chunk. The line has breaches, down to the ground in the middle with the wall rising again on both sides, and a ragged top in between; beside a gate a stub
 * stays, so one still sees where the gate was.
 */
final class WallRuin {
    private WallRuin() {}

    /** One stretch of wall this long has at most one breach. */
    static final int STRETCH = 34;
    private static final double BREACHED = 0.7;
    static final double STUB = 0.55;

    private static double unit(long seed, int a, int salt) { return RuinRules.unit(seed, a, 629, 0, salt); }

    /** Share of the height kept at each of the {@code n} places of a line. {@code gate}: where one goes through (its neighbours are the stubs). */
    static double[] shares(long seed, int n, boolean closed, boolean[] gate) {
        double[] s = new double[n];
        for (int i = 0; i < n; i++) {                                     // ragged top: a slow wave and a few loose blocks
            int cells = Math.max(1, n / 9);
            double at = (double) i * cells / n, f = at - Math.floor(at);
            int a = (int) at, b = closed ? (a + 1) % cells : a + 1;
            f = f * f * (3 - 2 * f);
            s[i] = Math.min(0.97, 0.5 + 0.42 * (unit(seed, a, 1) * (1 - f) + unit(seed, b, 1) * f) + 0.1 * unit(seed, i, 2));
        }
        int parts = Math.max(1, n / STRETCH), first = (int) (unit(seed, 0, 3) * parts);
        for (int k = 0; k < parts; k++) {
            if (k != first && unit(seed, k, 4) >= BREACHED) continue;    // every ruined wall has one breach at least
            int c = (int) ((k + 0.2 + 0.6 * unit(seed, k, 5)) * n / parts), half = 1 + (int) (unit(seed, k, 6) * 4);
            for (int tries = 0; tries < n && byGate(gate, c, closed); tries++) c = (c + 1) % n;      // not where the stubs of a gate would fill it again
            for (int d = -half - 5; d <= half + 5; d++) {
                int i = closed ? Math.floorMod(c + d, n) : c + d;
                if (i < 0 || i >= n) continue;
                double open = Math.abs(d) <= half ? 0.12 * unit(seed, i, 7) : 0.12 + (Math.abs(d) - half) * 0.15 + 0.12 * unit(seed, i, 7);
                s[i] = Math.min(s[i], open);
            }
        }
        for (int i = 0; i < n; i++) if (gate[i]) for (int d = -2; d <= 2; d++) {
            int j = closed ? Math.floorMod(i + d, n) : i + d;
            if (j >= 0 && j < n && !gate[j]) s[j] = Math.max(s[j], STUB);
        }
        for (int i = 0; i < n; i++) if (gate[i]) s[i] = 0;               // the way through is free, with nothing over it
        return s;
    }

    private static boolean byGate(boolean[] gate, int c, boolean closed) {
        for (int d = -3; d <= 3; d++) { int i = closed ? Math.floorMod(c + d, gate.length) : c + d; if (i >= 0 && i < gate.length && gate[i]) return true; }
        return false;
    }

    /** Share of a tower kept: nearly half have lost their upper part. */
    static double tower(long seed, int x, int z) {
        double r = RuinRules.unit(seed, x, 629, z, 8);
        return r < 0.45 ? 0.3 + r : 0.8;
    }

    /** Blocks kept of {@code high}, for the column (x, z): rounded up or down by the column, so that a thick wall breaks unevenly. Never all of it. */
    static int kept(long seed, int x, int z, double share, int high) {
        if (share <= 0) return 0;
        int k = (int) Math.floor(share * high + RuinRules.unit(seed, x, 629, z, 9) * 1.2 - 0.1);
        return Math.max(0, Math.min(high - 1, k));
    }
}
