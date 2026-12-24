package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.List;

/**
 * The block-scale plan of one town in the site frame (u along the river, v inland), after the s816 reference town
 * (Conner 2026-12-07: "That canal village looks wonderful"): a straight stone waterfront quay on the river, one canal
 * loop dug from the river (two legs and a cross canal, 7 wide, 3 deep, Small Ships pass), towpath streets on the canal
 * banks, a market on the waterfront, low flat canal bridges (2 air) where streets cross water, piers and recessed landings,
 * and a spill of houses and farms along the natural bank beyond the platform.
 *
 * <p>Rules carried over from tools/canal-city (canalcity.mjs / grow.mjs / town.mjs): axis-aligned canals, one loop at
 * most (MAX_CANAL_LOOPS = 1), quay top at water+1 and walking at water+2, ship canals get the kit's ship bridges,
 * landings are notches in the quay line with nothing in the channel, piers only into wide water.</p>
 */
public final class Plan {
    public static final byte NONE = 0, RIVER = 1, CANAL = 2, STREET = 3, LOT = 4, MARKET = 5, PIER = 6, LANDING = 7,
            STAIR = 8, PATH = 9, SPILL_LOT = 10, BRIDGE = 11;

    public static final int U0 = -80, U1 = 80;           // u range [U0, U1)
    public static final int V0 = -24, V1 = 104;          // v range [V0, V1)
    public static final int NU = U1 - U0, NV = V1 - V0;
    public static final int HALF = 48;                   // platform u in [-48, 48)
    public static final int CANAL_W = 7;
    /** Most rows the platform's banks may differ (furthest-inland minus median); more and the site is another place. */
    public static final int MAX_BANK_SPREAD = 24;

    /** Furthest-inland bank minus the median bank over the platform segments (0 when no bank was found). */
    public static int spread(int[] bankAt) {
        List<Integer> banks = new ArrayList<>();
        for (int s = 2; s <= 7; s++) if (bankAt[s] != Integer.MIN_VALUE) banks.add(bankAt[s]);
        if (banks.isEmpty()) return 0;
        banks.sort(Integer::compare);
        return banks.get(banks.size() - 1) - banks.get(banks.size() / 2);
    }

    public final byte[] cells = new byte[NU * NV];
    /** Stair facing for STAIR cells, as a v/u step: 0 +u, 1 -u, 2 +v, 3 -v. */
    public final byte[] stairDir = new byte[NU * NV];
    /** Quay line (first platform row) and platform end. */
    public int q, vEnd, vC;
    /** Spill bank per 16-block segment outside the platform (v of the first land row), MIN_VALUE = none. */
    public final int[] spillBank = new int[NU / 16];

    public record BridgeSpot(int u, int v, boolean alongU) {}
    public record Pier(int u, int len) {}
    public final List<BridgeSpot> bridges = new ArrayList<>();
    public final List<Pier> piers = new ArrayList<>();
    public final List<int[]> berths = new ArrayList<>();   // (u, v) water cells
    public int marketU0 = -10, marketU1 = 10, marketV0, marketV1;

    public static boolean in(int u, int v) { return u >= U0 && u < U1 && v >= V0 && v < V1; }
    public static int idx(int u, int v) { return (u - U0) * NV + (v - V0); }
    public byte get(int u, int v) { return in(u, v) ? cells[idx(u, v)] : NONE; }
    public void set(int u, int v, byte t) { if (in(u, v)) cells[idx(u, v)] = t; }
    public void fill(int u0, int u1, int v0, int v1, byte t) {     // inclusive
        for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) set(u, v, t);
    }
    public void fillIf(int u0, int u1, int v0, int v1, byte t, byte only) {
        for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) if (get(u, v) == only) set(u, v, t);
    }

    /** Rows of open water kept in front of the quay line (ship fairway). */
    public static final int FAIRWAY = 9;

    public static boolean isWater(byte t) { return t == RIVER || t == CANAL; }
    public static boolean isWalk(byte t) { return t == STREET || t == MARKET || t == BRIDGE || t == LANDING || t == STAIR; }

    /**
     * Lay out a town. {@code bankAt[s]} is the noise bank (v of the first land row) for the 10 segments of 16 along u
     * (segment s covers u in [U0 + 16 s, U0 + 16 s + 16)), MIN_VALUE where no bank was found.
     */
    public static Plan layout(int[] bankAt, int riverWidth) {
        Plan p = new Plan();
        // quay line: the furthest-inland bank of the platform segments (land in front of it is dug to water), capped
        // 10 above the median so a bay does not push the whole town inland.
        List<Integer> banks = new ArrayList<>();
        for (int s = 2; s <= 7; s++) if (bankAt[s] != Integer.MIN_VALUE) banks.add(bankAt[s]);
        banks.sort(Integer::compare);
        int med = banks.isEmpty() ? 0 : banks.get(banks.size() / 2);
        // the quay stands ON the bank line: q is the furthest-inland bank of the platform segments, never less, so the platform
        // never fills water (river-clear 2026-12-09: the old med + 10 cap built the platform out over bays, damming the river).
        // A site whose banks differ by more than MAX_BANK_SPREAD is rejected by the caller (spread()).
        int q = med;
        for (int b : banks) q = Math.max(q, b);
        p.q = q;
        int vC = q + 40;          // cross canal v in [vC, vC + 6]
        p.vC = vC;
        p.vEnd = Math.min(V1 - 1, vC + 22);
        // platform
        p.fill(-HALF, HALF - 1, q, p.vEnd, LOT);
        // river edge: a fairway in front of the quay line, FAIRWAY rows deep along the whole platform, so a ship from the
        // open river reaches each canal mouth (the first generated town, 2026-12-07, had a 3-row band where the natural
        // bank sat at the quay: narrower than a brigg's 3.25 beam). The natural bank is dug back to it.
        for (int u = -HALF; u < HALF; u++) {
            int s = (u - U0) / 16;
            int nat = bankAt[s] == Integer.MIN_VALUE ? q : bankAt[s];
            for (int v = Math.max(V0, Math.min(nat, q) - FAIRWAY); v < q; v++) p.set(u, v, RIVER);
        }
        // canals: two legs open to the river and a cross canal (one loop with the river)
        int lA = -27, lB = 21;
        p.fill(lA, lA + CANAL_W - 1, q - 3, vC + CANAL_W - 1, CANAL);
        p.fill(lB, lB + CANAL_W - 1, q - 3, vC + CANAL_W - 1, CANAL);
        p.fill(lA, lB + CANAL_W - 1, vC, vC + CANAL_W - 1, CANAL);
        // streets
        p.fillIf(-HALF, HALF - 1, q, q + 3, STREET, LOT);                 // waterfront quay street (4 wide)
        p.fillIf(-20, -17, q + 4, vC - 1, STREET, LOT);                  // inner towpaths (4 wide: a Trotting Wagons wagon needs a 4-wide corridor, 2026-12-09)
        p.fillIf(17, 20, q + 4, vC - 1, STREET, LOT);
        p.fillIf(-20, 20, vC - 4, vC - 1, STREET, LOT);
        p.fillIf(-31, -28, q + 4, vC + 10, STREET, LOT);                 // outer towpaths
        p.fillIf(28, 31, q + 4, vC + 10, STREET, LOT);
        p.fillIf(-31, 31, vC + 7, vC + 10, STREET, LOT);
        p.fillIf(-WagonGate.MAIN_W / 2, WagonGate.MAIN_W / 2, q + 4, p.vEnd, STREET, LOT);   // centre street (7 wide: its back-wall gate is the main road gate and must pass a wagon, MM-D497), out to the land edge
        p.fillIf(-HALF, HALF - 1, q + 20, q + 23, STREET, LOT);          // cross street
        p.marketV0 = q + 4; p.marketV1 = q + 18;
        p.fill(p.marketU0, p.marketU1, p.marketV0, p.marketV1, MARKET);
        // bridges where streets cross water (kit bridge_canal_7: span 7, 7 wide (5 deck + parapets), flat deck 2 air over the water, 1-block ramps)
        p.bridges.add(new BridgeSpot(lA + 3, q + 3, true));               // waterfront over the leg mouths (7 wide: q..q+6, none over the river row)
        p.bridges.add(new BridgeSpot(lB + 3, q + 3, true));
        p.bridges.add(new BridgeSpot(lA + 3, q + 21, true));              // cross street over the legs
        p.bridges.add(new BridgeSpot(lB + 3, q + 21, true));
        p.bridges.add(new BridgeSpot(0, vC + 3, false));                  // centre street over the cross canal
        for (BridgeSpot b : p.bridges) {
            for (int a = -14; a <= 14; a++) for (int w = -3; w <= 3; w++) {
                int u = b.alongU() ? b.u() + a : b.u() + w, v = b.alongU() ? b.v() + w : b.v() + a;
                byte t = p.get(u, v);
                if (t == LOT || t == STREET || t == MARKET) p.set(u, v, BRIDGE);
            }
        }
        // piers into wide water, off the bridge ramps; berths beside their ends
        if (riverWidth >= 14) {
            int len = Math.min(10, riverWidth / 3);
            for (int pu : new int[]{-46, 3, 41}) {
                p.piers.add(new Pier(pu, len));
                p.fill(pu, pu + 2, q - len, q - 1, PIER);
                p.berths.add(new int[]{pu + 4, q - len + 1});
            }
        } else if (riverWidth >= 6) {
            p.berths.add(new int[]{-6, q - 2});
            p.berths.add(new int[]{6, q - 2});
        }
        // landings (Type 1 notches): 3 quay-edge cells at the water's level, a stair straight back to the street
        p.landingV(-HALF + 3, q, 2);      // waterfront: coping row q, stair at q + 1 rising +v
        p.landingV(-8, q, 2);
        p.landingV(9, q, 2);
        p.landingV(HALF - 4, q, 2);
        p.landingU(-20, q + 10, 0);       // left leg inner quay, stair rises +u
        p.landingU(-20, q + 32, 0);
        p.landingU(20, q + 10, 1);        // right leg inner quay, stair rises -u
        p.landingU(20, q + 32, 1);
        p.landingCross(-11, vC - 1);      // cross canal inner quay, stair rises -v
        p.landingCross(11, vC - 1);
        // spill: a bank path and loose plots along the natural bank beyond the platform ends
        for (int s = 0; s < NU / 16; s++) {
            p.spillBank[s] = Integer.MIN_VALUE;
            int u0 = U0 + s * 16;
            if (u0 >= -HALF && u0 < HALF) continue;
            if (bankAt[s] == Integer.MIN_VALUE || Math.abs(bankAt[s] - q) > 16) continue;
            p.spillBank[s] = bankAt[s];
            int b = bankAt[s];
            p.fill(u0, u0 + 15, b + 1, b + 4, PATH);
            p.fill(u0, u0 + 15, b + 5, b + 23, SPILL_LOT);
        }
        // join spill paths to each other and to the waterfront street (stair-stepped where banks differ)
        for (int s = 0; s + 1 < NU / 16; s++) {
            int ua = U0 + s * 16 + 15;
            int a = p.spillBank[s], b = p.spillBank[s + 1];
            boolean aPlat = ua + 1 >= -HALF && ua + 1 < HALF;   // next segment is platform
            boolean bPlat = ua >= -HALF && ua < HALF;           // this segment is platform
            if (a != Integer.MIN_VALUE && aPlat) p.joinPath(ua, a + 1, q + 1);
            if (b != Integer.MIN_VALUE && bPlat) p.joinPath(ua + 1, b + 1, q + 1);
            if (a != Integer.MIN_VALUE && b != Integer.MIN_VALUE) p.joinPath(ua, a + 1, b + 1);
        }
        return p;
    }

    /**
     * For a town that gets a wall: the waterfront street two rows wider for its last six blocks at both ends of the platform. A corner tower
     * stands on the street's first rows there, and without this its gate was left 2 wide beside the tower (MM-270).
     */
    public void widenQuayEnds() {
        for (int side = -1; side <= 1; side += 2) {
            int end = side < 0 ? U0 : U1 - 1;
            while (in(end, q) && get(end, q) != STREET) end -= side;
            if (in(end, q)) fillIf(Math.min(end, end - 5 * side), Math.max(end, end - 5 * side), q + 4, q + 5, STREET, LOT);
        }
    }

    /** Is this place open water, or lower than it? */
    public interface Wet { boolean at(int u, int v); }

    /** Columns outside the platform that belong to the way out of a walled town's waterfront gates: three under the wall, four before it. */
    public static final int WAY_OUT = 7;

    /**
     * The way out of a walled town's two waterfront gates (MM-680): four blocks wide from the gate to the bank path, which can lie rows further up
     * or down the bank. Where there is no ground the way is built like the quay (STREET), and so is the bank path after it as far as the first dry
     * land; if there is none, the path stays as it was. No house lot is left where the wall itself stands. Call it after the wall is planned: the wall goes round every STREET cell it finds.
     */
    public void waysOut(Wet wet) {
        for (int side = -1; side <= 1; side += 2) {
            int end = side < 0 ? U0 : U1 - 1;
            while (in(end, q) && get(end, q) != STREET) end -= side;
            int near = end + 4 * side, far = end + WAY_OUT * side;
            if (!in(end, q) || !in(far, q)) continue;
            for (int u = end + side; u != near + side; u += side) for (int v = V0; v < V1; v++) if (get(u, v) == SPILL_LOT) set(u, v, NONE);   // the wall stands here: no house in it
            int b = spillBank[(far - U0) / 16], lo = q + 2, hi = q + 5;             // the corner tower stands on the first two rows
            for (int u = end + side; u != far + side; u += side) for (int v = lo; v <= hi; v++) way(u, v, wet);
            if (b == Integer.MIN_VALUE) continue;
            for (int u = near; u != far + side; u += side) for (int v = Math.min(lo, b + 1); v <= Math.max(hi, b + 4); v++) way(u, v, wet);
            int dry = far + side;
            while (in(dry, q) && spillBank[(dry - U0) / 16] != Integer.MIN_VALUE && wet.at(dry, spillBank[(dry - U0) / 16] + 2)) dry += side;
            if (!in(dry, q) || spillBank[(dry - U0) / 16] == Integer.MIN_VALUE) continue;
            for (int u = far + side; u != dry; u += side) for (int v = V0; v < V1; v++) if (get(u, v) == PATH) set(u, v, STREET);
        }
    }

    private void way(int u, int v, Wet wet) {
        byte t = get(u, v);
        if (t == NONE || t == SPILL_LOT || t == PATH) set(u, v, wet.at(u, v) ? STREET : PATH);
    }

    private void joinPath(int u, int va, int vb) {
        for (int v = Math.min(va, vb); v <= Math.max(va, vb) + 2; v++) {
            byte t = get(u, v);
            if (t == SPILL_LOT || t == NONE || t == LOT) set(u, v, PATH);
        }
    }

    private void landingV(int u, int qRow, int dir) {
        for (int du = -1; du <= 1; du++) if (get(u + du, qRow) != STREET) return;
        if (!isWater(get(u, qRow - 1))) return;
        for (int du = -1; du <= 1; du++) set(u + du, qRow, LANDING);
        set(u, qRow + 1, STAIR); stairDir[idx(u, qRow + 1)] = (byte) dir;
    }

    private void landingU(int uRow, int v, int dir) {
        for (int dv = -1; dv <= 1; dv++) if (get(uRow, v + dv) != STREET) return;
        int stairU = dir == 0 ? uRow + 1 : uRow - 1;
        for (int dv = -1; dv <= 1; dv++) set(uRow, v + dv, LANDING);
        set(stairU, v, STAIR); stairDir[idx(stairU, v)] = (byte) dir;
    }

    private void landingCross(int u, int vRow) {
        for (int du = -1; du <= 1; du++) if (get(u + du, vRow) != STREET) return;
        for (int du = -1; du <= 1; du++) set(u + du, vRow, LANDING);
        set(u, vRow - 1, STAIR); stairDir[idx(u, vRow - 1)] = 3;
    }
}
