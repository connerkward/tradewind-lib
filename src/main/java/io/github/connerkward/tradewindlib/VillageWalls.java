package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The shared village wall planner (MM-D628, MM-D629). Pure geometry, no Minecraft types, so it is unit-tested. Given a village's
 * piece boxes (planned at the moment the village stands, never from an older wall) it picks the part of the village the wall wraps and
 * returns the closed ring of {@link WallRing} cell types in the wall's own frame (u = x - ox, v = z - oz).
 *
 * <p>MM-D629: the wall hugs the real footprint, it is not a circle and it does not chase every outlier. Boxes far from the village's
 * core (a lone farm, a shrine down the road) are left outside; the ring is the rectangle round the rest, one block beyond the farthest
 * wall of the nearest building so the access stairs have room inside.
 *
 * <p>Gates sit where the village's own street pieces leave the footprint (MM-D625): one gate per street end on each side, the main
 * gate (wagon-sized, {@link WagonGate#MAIN_W}) on the side with the most street ends, the others {@link WagonGate#ENTRY_W} wide. A village with
 * no street at its edge still gets one main gate (Q56 A), where the street that ends nearest to the wall points at it.
 */
public final class VillageWalls {
    private VillageWalls() {}

    /** Distance of the ring line outside the kept footprint. The wall is 3 thick outward; the stairs stand in the block just inside it. */
    public static final int MARGIN = 3;
    /** Largest ring side (blocks): the wall piece must stay within the structure reach of the start chunk. */
    public static final int MAX_SIDE = 170;

    /** A box in world x/z: {minX, minZ, maxX, maxZ}. */
    public record Ring(int ox, int oz, int uL, int uR, int vF, int vB, int[] cells, int kept, int dropped, int gates) {
        public int width() { return uR - uL + 1; }
        public int depth() { return vB - vF + 1; }
    }

    /**
     * @param buildings boxes of the village's buildings and other solid pieces (not streets, villagers, animals)
     * @param streets   boxes of its street pieces
     * @return the ring, or null when there is no footprint or it is too big
     */
    public static Ring plan(List<int[]> buildings, List<int[]> streets) { return plan(buildings, streets, MAX_SIDE); }

    /** Longest side of a wall put round a standing town: nothing has to fit into what the game builds round one start chunk. */
    static final int MAX_SIDE_GROWN = 260;

    static Ring plan(List<int[]> buildings, List<int[]> streets, int maxSide) {
        if (buildings.isEmpty()) return null;
        List<int[]> core = core(buildings, MARGIN, maxSide);
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int[] b : core) { x0 = Math.min(x0, b[0]); z0 = Math.min(z0, b[1]); x1 = Math.max(x1, b[2]); z1 = Math.max(z1, b[3]); }
        // streets inside the kept box lengthen nothing; streets that run past it are taken in up to one street piece (they lead to the gate)
        int ox = x0 - MARGIN, oz = z0 - MARGIN;
        int uR = x1 + MARGIN - ox, vB = z1 + MARGIN - oz;
        if (uR + 1 > maxSide || vB + 1 > maxSide || uR < 12 || vB < 12) return null;
        List<int[]> gates = gates(StreetWays.lines(streets), x0, z0, x1, z1, ox, oz, uR, vB);
        if (gates.isEmpty()) gates.add(nearest(StreetWays.lines(streets), buildings, ox, oz, uR, vB));
        int[] cells = WallRing.closedRing(0, uR, 0, vB, gates);
        return new Ring(ox, oz, 0, uR, 0, vB, cells, core.size(), buildings.size() - core.size(), gates.size());
    }

    /** Boxes within the village core: a box whose centre is farther from the median centre than max(48, 1.4 x the 80th-percentile distance) stays outside (MM-D629). */
    static List<int[]> trimOutliers(List<int[]> boxes) {
        int n = boxes.size();
        int[] cx = new int[n], cz = new int[n];
        for (int i = 0; i < n; i++) { cx[i] = (boxes.get(i)[0] + boxes.get(i)[2]) / 2; cz[i] = (boxes.get(i)[1] + boxes.get(i)[3]) / 2; }
        int[] sx = cx.clone(), sz = cz.clone();
        Arrays.sort(sx); Arrays.sort(sz);
        int mx = sx[n / 2], mz = sz[n / 2];
        double[] d = new double[n];
        for (int i = 0; i < n; i++) d[i] = Math.hypot(cx[i] - mx, cz[i] - mz);
        double[] sd = d.clone();
        Arrays.sort(sd);
        double limit = Math.max(48, 1.4 * sd[Math.min(n - 1, (int) Math.floor(n * 0.8))]);
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) if (d[i] <= limit) out.add(boxes.get(i));
        return out;
    }

    /**
     * The buildings a wall goes round: the village core, and every outlier the wall's line ({@code margin} blocks outside the core) would run through (a stable at the edge of
     * a town was cut in two, Conner 2026-12-22). One that would make the wall longer than {@code maxSide} on a side is left out, as before.
     */
    static List<int[]> core(List<int[]> boxes, int margin, int maxSide) {
        List<int[]> in = new ArrayList<>(trimOutliers(boxes)), out = new ArrayList<>(boxes);
        out.removeAll(in);
        for (boolean more = true; more && !out.isEmpty(); ) {
            more = false;
            int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int[] h : in) { b[0] = Math.min(b[0], h[0] - margin); b[1] = Math.min(b[1], h[1] - margin); b[2] = Math.max(b[2], h[2] + margin); b[3] = Math.max(b[3], h[3] + margin); }
            for (int[] o : out) {
                boolean touches = o[0] <= b[2] + 1 && o[2] >= b[0] - 1 && o[1] <= b[3] + 1 && o[3] >= b[1] - 1;
                boolean within = o[0] > b[0] + 1 && o[2] < b[2] - 1 && o[1] > b[1] + 1 && o[3] < b[3] - 1;
                if (!touches || within) continue;
                if (Math.max(b[2], o[2] + margin) - Math.min(b[0], o[0] - margin) + 1 > maxSide || Math.max(b[3], o[3] + margin) - Math.min(b[1], o[1] - margin) + 1 > maxSide) continue;
                in.add(o);
                out.remove(o);
                more = true;
                break;
            }
        }
        return in;
    }

    /** No street crosses the line (Q56 A: one main gate all the same): it stands where the street that ends nearest to the wall would reach it, with no house between; without one in the middle of the front. */
    private static int[] nearest(List<int[]> streets, List<int[]> houses, int ox, int oz, int uR, int vB) {
        int[] best = {0, uR / 2, WagonGate.MAIN_W};
        int gap = Integer.MAX_VALUE;
        for (int[] s : streets) {
            int runs = StreetWays.runs(s);
            if (runs == 0) continue;                                     // a bare box: where its path runs is not known
            for (int side = runs > 0 ? 2 : 0, end = side + 2; side < end; side++) {
                int mid = runs > 0 ? (s[1] + s[3]) / 2 : (s[0] + s[2]) / 2, at = mid - (runs > 0 ? oz : ox), len = runs > 0 ? vB : uR;
                int[] way = switch (side) {
                    case 0 -> new int[]{mid - 2, oz, mid + 2, s[1]};
                    case 1 -> new int[]{mid - 2, s[3], mid + 2, oz + vB};
                    case 2 -> new int[]{ox, mid - 2, s[0], mid + 2};
                    default -> new int[]{s[2], mid - 2, ox + uR, mid + 2};
                };
                int far = runs > 0 ? way[2] - way[0] : way[3] - way[1];
                if (at < 8 || at > len - 8 || far < 0 || far >= gap) continue;
                boolean free = true;
                for (int[] h : houses) free &= h[0] > way[2] || h[2] < way[0] || h[1] > way[3] || h[3] < way[1];
                if (free) { gap = far; best = new int[]{side, at, WagonGate.MAIN_W}; }
            }
        }
        return best;
    }

    /** {side, centre, width} runs; sides 0 front (low z), 1 back, 2 left (low x), 3 right. */
    static List<int[]> gates(List<int[]> streets, int x0, int z0, int x1, int z1, int ox, int oz, int uR, int vB) {
        List<int[]> raw = new ArrayList<>();            // side, centre (ring u or v) of a street that crosses the wall line
        int lx0 = ox, lx1 = ox + uR, lz0 = oz, lz1 = oz + vB;      // the four wall lines in world x / z
        for (int[] s : streets) {
            int cxm = (s[0] + s[2]) / 2, czm = (s[1] + s[3]) / 2;
            boolean insideX = cxm > lx0 && cxm < lx1, insideZ = czm > lz0 && czm < lz1;
            // a street leaves through the wall when its box spans the wall line with 2 blocks to spare on both sides; one running beside the wall (box ends on the line) does not
            if (insideX && s[1] <= lz0 - 2 && s[3] >= lz0 + 2) raw.add(new int[]{0, cxm - ox});
            if (insideX && s[1] <= lz1 - 2 && s[3] >= lz1 + 2) raw.add(new int[]{1, cxm - ox});
            if (insideZ && s[0] <= lx0 - 2 && s[2] >= lx0 + 2) raw.add(new int[]{2, czm - oz});
            if (insideZ && s[0] <= lx1 - 2 && s[2] >= lx1 + 2) raw.add(new int[]{3, czm - oz});
        }
        int[] perSide = new int[4];
        for (int[] r : raw) perSide[r[0]]++;
        int main = 0;
        for (int i = 1; i < 4; i++) if (perSide[i] > perSide[main]) main = i;
        List<int[]> out = new ArrayList<>();
        for (int[] r : raw) {
            int len = r[0] < 2 ? uR : vB, w = WagonGate.ENTRY_W;
            int c = Math.max(6, Math.min(len - 6, r[1]));
            boolean clash = false;
            for (int[] g : out) if (g[0] == r[0] && Math.abs(g[1] - c) < 10) { clash = true; break; }
            if (!clash) out.add(new int[]{r[0], c, w});
        }
        boolean hasMain = false;
        if (raw.isEmpty()) return out;
        for (int[] g : out) if (g[0] == main && !hasMain) { g[2] = WagonGate.MAIN_W; hasMain = true; }
        return out;
    }
}
