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

    static final BridgeGen.Wood SP = new BridgeGen.Wood("spruce");

    /** Conner 2026-12-21: a haphazard repair and the raiders' camp use one main wood and one that goes with it; in a jungle jungle wood only. */
    @Test void repairsAndCampUseTheLocalWoodAndItsPartnerOnly() {
        String[] woods = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry"};
        for (String local : new String[]{"oak", "spruce", "acacia", "dark_oak", "jungle"}) {
            String other = java.util.Map.of("oak", "spruce", "spruce", "oak", "acacia", "oak", "dark_oak", "spruce", "jungle", "jungle").get(local);
            BridgeGen.Wood w = new BridgeGen.Wood(local);
            java.util.List<BridgeGen.Grid> parts = new java.util.ArrayList<>(java.util.List.of(BridgeGen.tower(1, 5, w), BridgeGen.tower(2, 5, w), BridgeGen.tent(1, 6, 0, w),
                    BridgeGen.tent(1, 6, 1, w), BridgeGen.barricade(1, w), BridgeGen.fire(1, w), BridgeGen.cage(1, w), BridgeGen.razedWell(1, w)));
            for (String kind : new String[]{BridgeGen.RETROFIT, BridgeGen.ILLAGER}) for (long seed = 1; seed <= 4; seed++)
                parts.add(BridgeGen.bridge(new BridgeGen.Bridge(river(5, 17, 5, -4, 1), 5, seed, kind, w, 0.85)));
            for (String kind : new String[]{GorgeGen.ANCIENT, GorgeGen.ILLAGER}) for (long seed = 1; seed <= 4; seed++) {
                int[] top = new int[32]; for (int s = 8; s < 24; s++) top[s] = -20;
                parts.add(GorgeGen.bridge(new GorgeGen.Bridge(top, 0, seed, kind, w, 0.85)));
            }
            int[] timber = {0, 0, 0, 0};
            for (BridgeGen.Grid g : parts) g.each((x, z, y, c) -> {
                String id = c.id().substring(c.id().indexOf(':') + 1);
                for (String o : woods) if (id.matches(o + "_(planks|log|fence|slab|stairs|door|trapdoor)")) {
                    timber[0]++;
                    boolean plank = id.endsWith("_planks");
                    assertTrue(o.equals(local) || plank && o.equals(other), id + " where the wood is " + local);
                    if (plank) { timber[1]++; if (!o.equals(local)) timber[2]++; }
                }
            });
            assertTrue(timber[0] > 100, "timber was placed: " + timber[0]);
            double share = timber[2] / (double) timber[1];
            if (local.equals("jungle")) assertEquals(0, timber[2]); else assertTrue(share > 0.08 && share < 0.3, "share of the second wood " + share);
        }
    }

    /** where trees are scarce: a narrow walkway that still crosses, and a barricade of local stone */
    @Test void scarceWoodMeansLessPlankingAndPiledStone() {
        BridgeGen.Wood dry = BridgeGen.Wood.of("oak/sandstone"), rich = BridgeGen.Wood.of("oak");
        int[] n = {0, 0, 0};
        BridgeGen.barricade(1, dry).each((x, z, y, c) -> { if (c.id().equals("minecraft:sandstone")) n[0]++; if (c.id().contains("_log")) n[1]++; });
        assertTrue(n[0] >= 10, "piled stone " + n[0]); assertEquals(0, n[1]);
        int[] top = river(5, 17, 5, -4, 1);
        int[] planks = {0, 0};
        BridgeGen.Wood[] ws = {dry, rich};
        for (int i = 0; i < 2; i++) { int q = i; BridgeGen.bridge(new BridgeGen.Bridge(top, 5, 3, BridgeGen.ILLAGER, ws[i], 0.85)).each((x, z, y, c) -> { if (c.id().endsWith("_planks")) planks[q]++; }); }
        assertTrue(planks[0] > 0 && planks[0] < planks[1], planks[0] + " planks where wood is scarce, " + planks[1] + " elsewhere");
        BridgeGen.restoredBridge(top, 5, 3, "oak/sandstone", 0.85).each((x, z, y, c) -> assertFalse(c.id().contains("/"), c.id()));
    }

    @Test void gorgeOutpostFliesWindFlagsFromPostsNotStaticBanners() {
        int[] top = new int[32]; for (int s = 8; s < 24; s++) top[s] = -20;
        int[] n = {0};
        for (long seed = 1; seed <= 8; seed++) {
            BridgeGen.Grid g = GorgeGen.bridge(new GorgeGen.Bridge(top, 0, seed, GorgeGen.ILLAGER, SP, 0.85));
            g.each((x, z, y, c) -> {
                assertFalse(c.id().contains("banner"), c.id());
                if (c.id().equals("$windflag")) { n[0]++; assertEquals("minecraft:spruce_fence", g.get(x, z, y - 1).id(), "the flag stands on a post"); }
            });
        }
        assertTrue(n[0] > 0, "flags placed");
    }

    /** Conner 2026-12-22 (MM-D746): nothing abandoned or haphazardly held is built with scaffolding. */
    @Test void raiderHeldBridgesHaveNoScaffolding() {
        int[] gorge = new int[32]; for (int s = 8; s < 24; s++) gorge[s] = -20;
        for (long seed = 1; seed <= 40; seed++) {
            for (BridgeGen.Grid g : new BridgeGen.Grid[]{
                    GorgeGen.bridge(new GorgeGen.Bridge(gorge, 0, seed, GorgeGen.ILLAGER, SP, 0.85)),
                    BridgeGen.bridge(new BridgeGen.Bridge(river(5, 22, 5, -4, 1), 5, seed, BridgeGen.ILLAGER, SP, 0.85)),
                    BridgeGen.tower(seed, 5, SP), BridgeGen.barricade(seed, SP)})
                g.each((x, z, y, c) -> assertFalse(c.id().contains("scaffolding"), "scaffolding at " + x + " " + z + " " + y));
        }
    }

    /** Seen in game (MM-361): a handrail post over a missing plank and a ladder with no wall behind it hung in the air beside the bridge; so did loose stones in the fallen arch. */
    @Test void nothingOnABridgeHangsInTheAir() {
        int ladders = 0;
        for (String kind : new String[]{BridgeGen.RETROFIT, BridgeGen.ILLAGER}) for (int water : new int[]{12, 17, 22, 30}) for (long seed = 1; seed <= 60; seed++) {
            int[] top = river(5, water, 5, -4, 1);
            BridgeGen.Grid g = BridgeGen.bridge(new BridgeGen.Bridge(top, 5, seed, kind, SP, 0.85));
            java.util.List<int[]> all = new java.util.ArrayList<>();
            g.each((x, z, y, c) -> { if (!c.air() && !c.id().startsWith("$spawn")) all.add(new int[]{x, z, y}); });
            java.util.Set<String> held = new java.util.HashSet<>();
            java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
            for (int[] p : all) if (p[1] >= 0 && p[1] < top.length && p[2] <= top[p[1]] + 1 && held.add(p[0] + "," + p[1] + "," + p[2])) todo.add(p);
            while (!todo.isEmpty()) {
                int[] p = todo.poll();
                for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                    int x = p[0] + d[0], z = p[1] + d[1], y = p[2] + d[2];
                    if (g.solid(x, z, y) && held.add(x + "," + z + "," + y)) todo.add(new int[]{x, z, y});
                }
            }
            for (int[] p : all) {
                String id = g.get(p[0], p[1], p[2]).id();
                assertTrue(held.contains(p[0] + "," + p[1] + "," + p[2]), kind + " water " + water + " seed " + seed + ": " + id + " hangs at " + p[0] + "," + p[1] + "," + p[2]);
                if (id.contains("ladder")) { ladders++; assertTrue(g.solid(p[0] - Integer.signum(p[0]), p[1], p[2]), "ladder with nothing behind it, water " + water + " seed " + seed); }
            }
        }
        assertTrue(ladders > 0, "some bridges still have a way down");
    }

    @Test void variants() {
        for (String kind : new String[]{BridgeGen.RETROFIT, BridgeGen.ILLAGER}) for (int water : new int[]{12, 17, 22, 30}) for (long seed = 1; seed <= 6; seed++) {
            int[] top = river(5, water, 5, -4, 1);
            BridgeGen.Wood w = new BridgeGen.Wood("spruce");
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
        BridgeGen.Grid[] parts = {BridgeGen.tower(1, 5, SP), BridgeGen.tower(2, 5, SP), BridgeGen.tent(1, 6, 0, SP), BridgeGen.barricade(1, SP), BridgeGen.fire(1, SP), BridgeGen.cage(1, SP), BridgeGen.razedHouse(1, 7, 6), BridgeGen.razedWell(1, SP)};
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
                    boolean solid = c != null && !c.air() && !c.id().contains("ladder") && !c.id().contains("carpet") && !c.id().contains("banner") && !c.id().contains("windflag") && !c.id().startsWith("$spawn") && !c.id().contains("lantern");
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

    /** MM-361: each of an outpost's towers carries one wind flag, and never a static banner. */
    @Test void everyTowerHasOneWindFlagAndNoStaticBanner() {
        for (long seed = 100; seed < 140; seed++) {
            BridgeGen.Grid g = BridgeGen.tower(seed, 5, SP);
            int[] n = {0, 0};
            g.each((x, z, y, c) -> { if (c.id().equals("$windflag")) n[0]++; if (c.id().contains("banner")) n[1]++; });
            assertEquals(1, n[0], "one flag on the tower, seed " + seed);
            assertEquals(0, n[1], "no static banner on a tower, seed " + seed);
        }
    }
}
