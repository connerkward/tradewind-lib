// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib.siting;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * No house of a land village on water (MM-626, Conner 2026-12-23: "you see how there's villages on the water there? That shouldn't happen"). The footprint
 * rules (G3, G3s, G4) judge a village as ONE box and let up to 30% of it be wet, so a village beside a lake or across a river passed with whole houses
 * standing in the water. This looks at each piece's own plot and says which pieces to leave out:
 * <ol>
 *   <li>a rigid piece (house, workshop, lamp, hay) with water on at least {@code maxShare} of its plot, unless it belongs at the water ({@link #WATERSIDE}),
 *       stands on stilts ({@link #STILTS}) or is the village's first piece (its centre, which everything else hangs on);</li>
 *   <li>what stood in or on a left-out piece (its villager, its animals);</li>
 *   <li>a street that now only leads into the water: mostly wet, no piece left beside it, and joined to at most one other street.</li>
 * </ol>
 * A street that crosses water to houses on the other side stays. Pure: boxes, names and planned heights in, indexes out; the same answer every time.
 */
public final class DryHouses {
    private DryHouses() {}

    /** Pieces that belong at or in water, by template name: fishing huts, docks, water mills, bridges, wells and ponds. A windmill or a sawmill is not one. */
    public static final Pattern WATERSIDE = Pattern.compile("water|fish|aquarium|krusty|dock|pier|boat|quay|harbo|bridge|/well|pond|fountain|lighthouse");
    /** Villages whose houses stand on posts by design: CTOV's plain swamp village (floor 2 above the ground, posts below). */
    public static final Pattern STILTS = Pattern.compile("village/swamp/");
    /** Who lives in a piece: they go with their house and are never judged by the one column they stand on. */
    static final Pattern INHABITANT = Pattern.compile("villager|animals|golem|/cat");
    /** Water this far below a piece's floor no longer wets it (a house up on the bank), and the sample spacing inside a plot. */
    public static final int BELOW = 4, STRIDE = 3;
    /** A swamp puddle's weight: at the 15% limit a house goes when half its plot is puddle, and one beside a puddle stays (the ground under it is filled). */
    static final double PUDDLE = 0.3;
    /** A street is mostly wet from this share. */
    static final double STREET_WET = 0.5;

    /** @param name the pool element's text, lower case; street = laid on the terrain (terrain-matching projection) */
    public record Piece(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, String name, boolean street) {
        boolean touches(Piece o) { return minX <= o.maxX + 1 && maxX >= o.minX - 1 && minZ <= o.maxZ + 1 && maxZ >= o.minZ - 1; }
        boolean holds(Piece o) {
            int x = (o.minX + o.maxX) >> 1, z = (o.minZ + o.maxZ) >> 1;
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ && o.maxX - o.minX <= maxX - minX && o.maxZ - o.minZ <= maxZ - minZ;
        }
    }

    /** Share of a piece's plot with planned water no more than {@link #BELOW} under its floor. */
    public static double wetShare(Piece p, TerrainView tv) {
        double wet = 0;
        int n = 0, floor = p.street ? Integer.MIN_VALUE / 2 : p.minY;
        for (int x = p.minX; ; x = Math.min(x + STRIDE, p.maxX)) {
            for (int z = p.minZ; ; z = Math.min(z + STRIDE, p.maxZ)) {
                n++;
                int top = tv.surface(x, z);
                if (top < tv.sea() && top >= floor - BELOW && top > tv.ground(x, z)) wet++;   // open water tops out below sea level: dry land needs one height only
                else if (top < tv.sea() && top >= floor - BELOW && tv.puddle(x, z)) wet += PUDDLE;
                if (z == p.maxZ) break;
            }
            if (x == p.maxX) break;
        }
        return wet / n;
    }

    /** Which pieces to leave out. */
    public static boolean[] leaveOut(List<Piece> pieces, TerrainView tv, double maxShare) {
        int n = pieces.size();
        boolean[] out = new boolean[n];
        List<Piece> wetHouses = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            Piece p = pieces.get(i);
            if (p.street || INHABITANT.matcher(p.name).find() || WATERSIDE.matcher(p.name).find() || STILTS.matcher(p.name).find() || wetShare(p, tv) < maxShare) continue;
            out[i] = true;
            wetHouses.add(p);
        }
        if (wetHouses.isEmpty()) return out;
        for (int i = 1; i < n; i++) {
            if (out[i] || pieces.get(i).street) continue;
            for (Piece h : wetHouses) if (h.holds(pieces.get(i))) { out[i] = true; break; }
        }
        boolean[] wet = new boolean[n];
        for (int i = 1; i < n; i++) wet[i] = pieces.get(i).street && wetShare(pieces.get(i), tv) >= STREET_WET;
        for (boolean again = true; again; ) {
            again = false;
            for (int i = 1; i < n; i++) {
                if (!wet[i] || out[i]) continue;
                int streets = 0, others = 0;
                for (int j = 0; j < n; j++) {
                    if (j == i || out[j] || !pieces.get(i).touches(pieces.get(j))) continue;
                    if (pieces.get(j).street) streets++; else others++;
                }
                if (others == 0 && streets <= 1) out[i] = again = true;
            }
        }
        return out;
    }
}
