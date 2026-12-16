package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BridgeGenTest {
    static int[] river(int land0, int water, int land1, int bed, int bank) {
        int[] t = new int[land0 + water + land1];
        for (int i = 0; i < t.length; i++) t[i] = (i < land0 || i >= land0 + water) ? bank : (i == land0 || i == land0 + water - 1) ? bed + 1 : bed;
        return t;
    }

    /** Standing cell at u: the highest solid cell with 2 air above, per row; walk must change by at most 1 per row. */
    static int[] walk(BridgeGen.Grid g, int[] top, int u, int D) {
        int[] st = new int[top.length];
        for (int s = 0; s < top.length; s++) {
            int found = Integer.MIN_VALUE;
            for (int y = D + 4; y >= -8; y--) {
                BridgeGen.Cell c = g.get(u, s, y);
                if (c != null && !c.air() && !c.id().contains("carpet") && !c.id().contains("fence") && !c.id().contains("scaffolding")) { found = y; break; }
            }
            st[s] = found;
        }
        return st;
    }

    @Test void variants() {
        for (String kind : new String[]{BridgeGen.RETROFIT, BridgeGen.ILLAGER}) for (int water : new int[]{12, 17, 22, 30}) for (long seed = 1; seed <= 6; seed++) {
            int[] top = river(5, water, 5, -4, 1);
            BridgeGen.Wood w = new BridgeGen.Wood("spruce", kind.equals(BridgeGen.ILLAGER));
            BridgeGen.Grid g = BridgeGen.bridge(new BridgeGen.Bridge(top, 5, seed, kind, w, kind.equals(BridgeGen.ILLAGER) ? 0.85 : 0.7));
            if (seed == 1 && (water == 17 || water == 12)) System.out.println(kind + " water " + water + "\n" + BridgeGen.dump(g, 0));
            // walkable: every row has a standing surface within 1 of the previous; 2 air above
            for (int u : new int[]{0}) {
                int prev = Integer.MIN_VALUE;
                for (int s = 0; s < top.length; s++) {
                    int y = Integer.MIN_VALUE;
                    for (int yy = 12; yy >= -8; yy--) { BridgeGen.Cell c = g.get(u, s, yy); if (c != null && !c.air() && !c.id().contains("carpet")) { y = yy; break; } }
                    // fall back to natural ground on the land rows (not part of the grid at u=0 when nothing placed)
                    if (y == Integer.MIN_VALUE) y = top[s];
                    assertTrue(prev == Integer.MIN_VALUE || Math.abs(y - prev) <= 1, kind + " water " + water + " seed " + seed + " step " + prev + "->" + y + " at row " + s);
                    for (int a = 1; a <= 2; a++) { BridgeGen.Cell c = g.get(u, s, y + a); assertTrue(c == null || c.air() || c.id().contains("carpet"), kind + " headroom row " + s + " y " + (y + a) + " " + (c == null ? "" : c.id())); }
                    prev = y;
                }
            }
        }
    }

    /** No camp part stands more than 8 builder blocks tall in one column (stilt limit), counting 1 for a slope under its fill. */
    @Test void campStilts() {
        BridgeGen.Grid[] parts = {BridgeGen.tower(1, 5), BridgeGen.tent(1, 6, 0), BridgeGen.barricade(1), BridgeGen.fire(1), BridgeGen.cage(1), BridgeGen.razedHouse(1, 7, 6), BridgeGen.razedWell(1)};
        for (BridgeGen.Grid g : parts) {
            g.each((x, z, y, c) -> {
                if (!c.air()) {
                    String id = c.id();
                    assertFalse(id.contains("glass") || id.contains("deepslate") || id.contains("blackstone")
                            || id.contains("nether_brick") || id.contains("white_") || id.contains("birch"),
                            "forbidden material in camp part: " + id);
                }
            });
            java.util.Map<Long, Integer> run = new java.util.HashMap<>();
            int[] worst = {0};
            for (int x = -6; x <= 8; x++) for (int z = -6; z <= 8; z++) {
                int n = 0, best = 0;
                for (int y = -2; y <= 20; y++) {
                    BridgeGen.Cell c = g.get(x, z, y);
                    boolean solid = c != null && !c.air() && !c.id().contains("ladder") && !c.id().contains("carpet") && !c.id().contains("banner") && !c.id().startsWith("$spawn") && !c.id().contains("lantern");
                    n = solid ? n + 1 : 0; best = Math.max(best, n);
                }
                worst[0] = Math.max(worst[0], best);
            }
            assertTrue(worst[0] + 1 <= 8, "column run " + worst[0]);
        }
    }

    @Test void restoredBridgeIsPlainWalkableTimberWithNoScaffoldingOrLadders() {
        for (int water : new int[]{12, 17, 22, 30}) for (long seed = 1; seed <= 6; seed++) {
            int[] top = river(5, water, 5, -4, 1);
            BridgeGen.Grid g = BridgeGen.restoredBridge(top, 5, seed, "spruce", 0.85);
            g.each((x, z, y, c) -> {
                assertFalse(c.id().contains("scaffolding"), "scaffolding left at " + x + "," + z + "," + y);
                assertFalse(c.id().contains("ladder"), "ladder left at " + x + "," + z + "," + y);
                assertFalse(c.id().contains("oak_planks") || c.id().contains("birch_planks") || c.id().contains("jungle_planks"),
                        "mixed scrap wood left: " + c.id());
            });
            for (int u = -2; u <= 2; u++) {
                int prev = Integer.MIN_VALUE;
                for (int s = 0; s < top.length; s++) {
                    int y = Integer.MIN_VALUE;
                    for (int yy = 12; yy >= -8; yy--) {
                        BridgeGen.Cell c = g.get(u, s, yy);
                        if (c != null && !c.air() && !c.id().contains("carpet")) { y = yy; break; }
                    }
                    if (y == Integer.MIN_VALUE) y = top[s];
                    assertTrue(prev == Integer.MIN_VALUE || Math.abs(y - prev) <= 1, "restored step " + prev + "->" + y + " u=" + u + " s=" + s);
                    for (int a = 1; a <= 2; a++) {
                        BridgeGen.Cell c = g.get(u, s, y + a);
                        assertTrue(c == null || c.air() || c.id().contains("carpet"), "restored headroom u=" + u + " s=" + s + " y=" + (y + a));
                    }
                    prev = y;
                }
            }
        }
    }
}
