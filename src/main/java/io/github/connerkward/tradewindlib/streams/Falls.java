package io.github.connerkward.tradewindlib.streams;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Falls from a stream plan, pure Java. The cascade rule (MM-D546 Q257 C): a fall is a chain of STEPS along one channel; a step is a run
 * where the water surface is steeply falling ({@value #STEEP_DROP} blocks lower {@value #STEEP_LOOK} blocks downstream) and drops at least
 * {@value #MIN_STEP}; the steps that START within {@value #WINDOW} blocks of channel path of the first one add up (each counts only the drop it makes inside that window), and the total must reach
 * {@value #MIN_TOTAL}. So one 8 block drop counts, and so do several smaller drops of 2+ in a short run. The channel must be at least
 * {@value #MIN_HALF_WIDTH} half-width (3 columns wide) along the fall. Mirrors tools/world-keep/vpp_lib.py falls_from (keep both in step).
 */
public final class Falls {
    private Falls() {}

    public static final int MIN_TOTAL = 8, WINDOW = 24, MIN_STEP = 2, STEEP_LOOK = 3;
    public static final double STEEP_DROP = 1.0, MIN_HALF_WIDTH = 1.3;

    /** x,z the lip, fx,fz the foot; top/bottom the planned water surface y at lip and foot; drop the summed step drops; run the path length from lip to foot. */
    public record Fall(double x, double z, double fx, double fz, double top, double bottom, double drop, int run, double halfWidth) {}

    /** one plan segment: x0 z0 y0 hw0 x1 z1 y1 hw1 (flow rates are not needed) */
    public record Seg(double x0, double z0, double y0, double hw0, double x1, double z1, double y1, double hw1) {}

    record P(double x, double z, double y, double hw) {}

    public static List<Fall> find(List<Seg> segs) {
        List<Fall> out = new ArrayList<>();
        for (List<P> chain : chains(segs)) {
            List<P> p = resample(chain);
            int n = p.size();
            if (n < STEEP_LOOK + 2) continue;
            boolean[] steep = new boolean[n];
            for (int i = 0; i < n; i++) steep[i] = p.get(i).y - p.get(Math.min(i + STEEP_LOOK, n - 1)).y >= STEEP_DROP;
            List<int[]> steps = new ArrayList<>();       // start, end, drop*1000
            int i = 0;
            while (i < n) {
                if (!steep[i]) { i++; continue; }
                int j = i;
                while (j + 1 < n && (steep[j + 1] || (j + 2 < n && steep[j + 2]))) j++;
                int e = Math.min(j + STEEP_LOOK, n - 1);
                double d = p.get(i).y - p.get(e).y;
                if (d >= MIN_STEP) steps.add(new int[]{i, e, (int) Math.round(d * 1000)});
                i = j + 1;
            }
            int k = 0;
            while (k < steps.size()) {
                // steps that START within WINDOW blocks of the first one; each counts the drop it makes inside that window (a long uniform slope cannot add more than WINDOW blocks of it)
                int a0 = steps.get(k)[0], lim = a0 + WINDOW;
                double tot = 0;
                int m = k;
                while (m < steps.size() && steps.get(m)[0] <= lim) {
                    int s0 = steps.get(m)[0], s1 = Math.min(steps.get(m)[1], lim);
                    tot += p.get(s0).y - p.get(s1).y;
                    m++;
                }
                if (tot >= MIN_TOTAL) {
                    int a = steps.get(k)[0], b = steps.get(m - 1)[1];      // reported over the whole last step: a 48 block cascade is 48 high
                    double hw = Double.MAX_VALUE;
                    for (int q = a; q <= b; q++) hw = Math.min(hw, p.get(q).hw);
                    if (hw >= MIN_HALF_WIDTH) out.add(new Fall(p.get(a).x, p.get(a).z, p.get(b).x, p.get(b).z, p.get(a).y, p.get(b).y, p.get(a).y - p.get(b).y, b - a, hw));
                    k = m;
                } else k++;
            }
        }
        return out;
    }

    private static String key(double x, double z) { return Math.round(x * 100) + "," + Math.round(z * 100); }

    /** segments joined end to start, in flow order */
    static List<List<P>> chains(List<Seg> segs) {
        Map<String, List<Integer>> byStart = new HashMap<>();
        java.util.Set<String> ends = new java.util.HashSet<>();
        for (int i = 0; i < segs.size(); i++) {
            Seg s = segs.get(i);
            byStart.computeIfAbsent(key(s.x0, s.z0), q -> new ArrayList<>()).add(i);
            ends.add(key(s.x1, s.z1));
        }
        boolean[] used = new boolean[segs.size()];
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < segs.size(); i++) if (!ends.contains(key(segs.get(i).x0, segs.get(i).z0))) order.add(i);
        for (int i = 0; i < segs.size(); i++) order.add(i);
        List<List<P>> out = new ArrayList<>();
        for (int i : order) {
            if (used[i]) continue;
            List<P> pl = new ArrayList<>();
            Integer j = i;
            while (j != null && !used[j]) {
                used[j] = true;
                Seg s = segs.get(j);
                if (pl.isEmpty()) pl.add(new P(s.x0, s.z0, s.y0, s.hw0));
                pl.add(new P(s.x1, s.z1, s.y1, s.hw1));
                j = null;
                for (int k : byStart.getOrDefault(key(s.x1, s.z1), List.of())) if (!used[k]) { j = k; break; }
            }
            if (pl.size() > 2) out.add(pl);
        }
        return out;
    }

    /** the polyline at 1 block spacing */
    static List<P> resample(List<P> pl) {
        List<P> pts = new ArrayList<>();
        P cur = pl.get(0);
        pts.add(cur);
        double carry = 0;
        for (int q = 1; q < pl.size(); q++) {
            P nx = pl.get(q);
            double dx = nx.x - cur.x, dz = nx.z - cur.z, len = Math.hypot(dx, dz);
            if (len == 0) { cur = nx; continue; }
            double t = 1.0 - carry;
            while (t <= len) {
                double f = t / len;
                pts.add(new P(cur.x + dx * f, cur.z + dz * f, cur.y + (nx.y - cur.y) * f, cur.hw + (nx.hw - cur.hw) * f));
                t += 1.0;
            }
            carry = len - (t - 1.0);
            cur = nx;
        }
        return pts;
    }
}
