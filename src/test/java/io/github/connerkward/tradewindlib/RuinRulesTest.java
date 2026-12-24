package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import io.github.connerkward.tradewindlib.RuinRules.Act;
import io.github.connerkward.tradewindlib.RuinRules.Family;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuinRulesTest {
    @Test void classifiesFamilies() {
        assertEquals(Family.PLANKS, RuinRules.family("minecraft:oak_planks"));
        assertEquals(Family.LOG, RuinRules.family("minecraft:stripped_dark_oak_log"));
        assertEquals(Family.WOOD_STAIRS, RuinRules.family("minecraft:spruce_stairs"));
        assertEquals(Family.DOOR, RuinRules.family("minecraft:birch_door"));
        assertEquals(Family.STONE_BRICKS, RuinRules.family("minecraft:stone_bricks"));
        assertEquals(Family.COBBLE, RuinRules.family("minecraft:cobblestone"));
        assertEquals(Family.GLASS, RuinRules.family("minecraft:glass_pane"));
        assertEquals(Family.OTHER, RuinRules.family("minecraft:diamond_block"));
        assertEquals(Family.LEAVES, RuinRules.family("ctov:something_leaves"));
    }

    @Test void deterministicPerSeedAndPosition() {
        for (int i = 0; i < 500; i++) {
            Act a = RuinRules.act(42L, i, 70 + i % 9, -i, Family.STONE_BRICKS, i % 5, 2 + i % 6, 0.5, RuinRules.RUINED);
            Act b = RuinRules.act(42L, i, 70 + i % 9, -i, Family.STONE_BRICKS, i % 5, 2 + i % 6, 0.5, RuinRules.RUINED);
            assertEquals(a, b);
        }
        int differ = 0;
        for (int i = 0; i < 500; i++)
            if (RuinRules.act(1L, i, 70, i, Family.COBBLE, 9, 2, 0.5, RuinRules.RUINED) != RuinRules.act(2L, i, 70, i, Family.COBBLE, 9, 2, 0.5, RuinRules.RUINED)) differ++;
        assertTrue(differ > 50, "a different seed must change the outcome, differ=" + differ);
    }

    @Test void intactNeverChanges() {
        for (Family f : Family.values()) for (int i = 0; i < 200; i++)
            assertEquals(Act.KEEP, RuinRules.act(7L, i, 64, i * 3, f, 0, 5, 0.9, RuinRules.INTACT));
    }

    @Test void foundationAndFloorSurvive() {
        for (int i = 0; i < 2000; i++) {
            Act a = RuinRules.act(9L, i, 64, i, Family.PLANKS, 0, 1, 0.95, RuinRules.RUINED);
            assertNotEquals(Act.REMOVE, a);
        }
    }

    @Test void roofLossFollowsRoofLossParameter() {
        int low = 0, high = 0;
        for (int i = 0; i < 4000; i++) {
            if (RuinRules.act(3L, i, 70, i, Family.PLANKS, 0, 5, 0.1, RuinRules.RUINED) == Act.REMOVE) low++;
            if (RuinRules.act(3L, i, 70, i, Family.PLANKS, 0, 5, 0.9, RuinRules.RUINED) == Act.REMOVE) high++;
        }
        assertTrue(high > low * 3, "low=" + low + " high=" + high);
        assertTrue(high > 4000 * 0.7, "ridge at 0.9 loss removes most: " + high);
    }

    @Test void ruinSwapsStoneButNeverBurns() {
        Map<Act, Integer> n = new EnumMap<>(Act.class);
        for (int i = 0; i < 4000; i++) n.merge(RuinRules.act(5L, i, 66, i, Family.STONE_BRICKS, 9, 1, 0, RuinRules.RUINED), 1, Integer::sum);
        assertTrue(n.getOrDefault(Act.MOSSY, 0) > 800 && n.getOrDefault(Act.CRACKED, 0) > 600, n.toString());
        assertEquals(0, n.getOrDefault(Act.BURN, 0));
    }

    @Test void burntBurnsWoodAndStone() {
        int wood = 0, stone = 0, moss = 0;
        for (int i = 0; i < 4000; i++) {
            if (RuinRules.act(5L, i, 66, i, Family.PLANKS, 9, 1, 0, RuinRules.BURNT) == Act.BURN) wood++;
            if (RuinRules.act(5L, i, 66, i, Family.COBBLE, 9, 1, 0, RuinRules.BURNT) == Act.BURN) stone++;
            if (RuinRules.act(5L, i, 66, i, Family.COBBLE, 9, 1, 0, RuinRules.BURNT) == Act.MOSSY) moss++;
        }
        assertTrue(wood > 3300, "wood " + wood);
        assertTrue(stone > 1700 && stone < 2300, "stone " + stone);
        assertEquals(0, moss);
    }

    @Test void everyBurntFamilyEndsInAVanillaFallback() {
        for (Family f : Family.values()) {
            var c = RuinRules.burntCandidates(f);
            if (c.isEmpty()) continue;
            assertTrue(c.get(c.size() - 1).startsWith("minecraft:"), f + " " + c);
            if (RuinRules.isWood(f)) assertTrue(c.get(0).startsWith("burnt:"), f + " tries the Burnt mod first");
        }
    }

    @Test void burntNeverUsesDarkMasonry() {
        for (Family f : Family.values())
            for (String id : RuinRules.burntCandidates(f))
                assertFalse(id.matches(".*(deepslate|blackstone|nether_brick|basalt|tuff|mud_brick|sooty).*"), f + " " + id);
    }

    @Test void mossyAndCrackedSiblings() {
        assertEquals("mossy_stone_bricks", RuinRules.mossyOf("stone_bricks"));
        assertEquals("mossy_stone_brick_stairs", RuinRules.mossyOf("stone_brick_stairs"));
        assertEquals("mossy_cobblestone_wall", RuinRules.mossyOf("cobblestone_wall"));
        assertEquals("cracked_stone_bricks", RuinRules.crackedOf("stone_bricks"));
        assertNull(RuinRules.mossyOf("oak_planks"));
    }

    @Test void variantRollMatchesShares() {
        int ruin = 0, burnt = 0, n = 20000;
        for (int i = 0; i < n; i++) {
            int v = RuinRules.variantFor(123L, i, i * 7, 0.12, 0.33);
            if (v == RuinRules.RUINED) ruin++; else if (v == RuinRules.BURNT) burnt++;
        }
        double share = (ruin + burnt) / (double) n, burntShare = burnt / (double) (ruin + burnt);
        assertEquals(0.12, share, 0.015);
        assertEquals(0.33, burntShare, 0.05);
    }

    @Test void razeKeepsFoundationsAndDropsRoofsDoorsAndGlass() {
        for (int i = 0; i < 2000; i++) {
            assertEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.PLANKS, 7, RuinRules.RUINED, RuinRules.Climate.TEMPERATE), "roof planks go");
            assertEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.DOOR, 1, RuinRules.BURNT, RuinRules.Climate.TEMPERATE));
            assertEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.LOG, 9, RuinRules.RUINED, RuinRules.Climate.TEMPERATE), "log above any cap goes");
            assertNotEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.COBBLE, 0, RuinRules.RUINED, RuinRules.Climate.TEMPERATE));
            assertNotEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.STONE_BRICKS, 1, RuinRules.BURNT, RuinRules.Climate.TEMPERATE));
            assertNotEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.LOG, 1, RuinRules.RUINED, RuinRules.Climate.TEMPERATE), "a post stays at the foot");
            assertEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.STONE_BRICKS, 12, RuinRules.RUINED, RuinRules.Climate.TEMPERATE), "stone above the cap goes");
            assertNotEquals(Act.REMOVE, RuinRules.razeAct(1L, i, 70, i, Family.STONE_BRICKS, 12, RuinRules.RUINED, RuinRules.Climate.TEMPERATE, true), "a retaining wall is never cut");
        }
    }

    @Test void razeHeightsVarySmoothlyAndTimberKeepsPosts() {
        int[] h = new int[9];
        for (int i = 0; i < 3000; i++) h[RuinRules.stoneCap(7L, i, i * 3)]++;
        for (int k = 1; k <= 5; k++) assertTrue(h[k] > 50, "stone cap " + k + " " + java.util.Arrays.toString(h));
        // neighbouring columns break alike: a step of more than 2 between adjacent columns is rare (damage is per wall segment, not per column)
        int jumps = 0, n = 0;
        for (int x = 0; x < 200; x++) for (int z = 0; z < 200; z++) { n++; if (Math.abs(RuinRules.stoneCap(3L, x, z) - RuinRules.stoneCap(3L, x + 1, z)) > 2) jumps++; }
        assertTrue(jumps < n / 20, "ragged columns: " + jumps + " of " + n);
        int postsKept = 0, burnLogs = 0;
        for (int i = 0; i < 3000; i++) {
            if (RuinRules.razeAct(7L, i, 70, i * 5, Family.LOG, 2, RuinRules.RUINED, RuinRules.Climate.TEMPERATE) != Act.REMOVE) postsKept++;
            if (RuinRules.razeAct(7L, i, 70, i * 5, Family.LOG, 1, RuinRules.BURNT, RuinRules.Climate.TEMPERATE) == Act.BURN) burnLogs++;
        }
        assertTrue(postsKept > 1500, "timber keeps posts at reduced height: " + postsKept);
        assertTrue(burnLogs > 2400, "burnt posts are charred: " + burnLogs);
    }

    @Test void mossFollowsClimate() {
        int jungle = 0, desert = 0;
        for (int i = 0; i < 3000; i++) {
            if (RuinRules.razeAct(2L, i, 70, i, Family.COBBLE, 0, RuinRules.RUINED, RuinRules.Climate.JUNGLE) == Act.MOSSY) jungle++;
            if (RuinRules.razeAct(2L, i, 70, i, Family.COBBLE, 0, RuinRules.RUINED, RuinRules.Climate.DRY) == Act.MOSSY) desert++;
        }
        assertTrue(jungle > 2300 && desert < 150, jungle + " " + desert);
    }

    @Test void supportPassRemovesFloatingBlocks() {
        // 2 = carries, 1 = does not: stone, air gap, stone on stone, a plant on a gap
        assertArrayEquals(new boolean[]{false, false, false, true, true}, RuinRules.unsupported(new int[]{2, 2, 0, 2, 2}, true));
        assertArrayEquals(new boolean[]{false, false, false, true}, RuinRules.unsupported(new int[]{2, 2, 1, 2}, true));
        assertArrayEquals(new boolean[]{true, true}, RuinRules.unsupported(new int[]{2, 2}, false));
        assertArrayEquals(new boolean[]{false, false}, RuinRules.unsupported(new int[]{1, 0}, true));
    }

    @Test void coverFollowsClimate() {
        java.util.Set<String> dry = new java.util.HashSet<>(), wet = new java.util.HashSet<>(), snow = new java.util.HashSet<>();
        for (int i = 0; i < 1000; i++) {
            dry.add(String.valueOf(RuinRules.cover(RuinRules.Climate.DRY, RuinRules.Surface.SOIL, i / 1000.0)));
            wet.add(String.valueOf(RuinRules.cover(RuinRules.Climate.JUNGLE, RuinRules.Surface.SOIL, i / 1000.0)));
            snow.add(String.valueOf(RuinRules.cover(RuinRules.Climate.SNOWY, RuinRules.Surface.STONE, i / 1000.0)));
        }
        assertTrue(dry.contains("dead_bush") && dry.contains("sand") && !dry.contains("fern"), dry.toString());
        assertTrue(wet.contains("fern") && wet.contains("moss_carpet") && !wet.contains("dead_bush"), wet.toString());
        assertTrue(snow.contains("snow"), snow.toString());
        assertTrue(RuinRules.density(RuinRules.Climate.JUNGLE) > 2 * RuinRules.density(RuinRules.Climate.DRY));
    }

    @Test void mostBuildingsKeepOneEndStanding() {
        int kept = 0;
        for (long seed = 0; seed < 1000; seed++) {
            RuinRules.Outline o = RuinRules.outline(seed, 0, 60, 0, 12, 71, 8);
            if (o == null) continue;
            kept++;
            int near = 0, far = Integer.MAX_VALUE;
            for (int x = 0; x <= 12; x++) for (int z = 0; z <= 8; z++) { int c = o.cap(seed, x, z); near = Math.max(near, c); far = Math.min(far, c); }
            assertTrue(near >= 11, "the standing end reaches the roof: " + near);
            assertTrue(far <= 5, "the other end is broken down: " + far);
        }
        assertTrue(kept > 800 && kept < 900, kept + " of 1000");
        assertNull(RuinRules.outline(1, 0, 60, 0, 3, 70, 3), "too narrow to break down");
    }

    @Test void aWreckedWheelStandsWithOneShoulderBroken() {
        for (int r = 1; r <= 3; r += 2) for (boolean right : new boolean[]{true, false}) {
            int left = 0, rightSide = 0;
            for (int a = -4; a <= 4; a++) for (int y = -4; y <= 4; y++) if (RuinMachines.stands(a, y, r, right)) {
                assertTrue(Math.abs(a) <= r && Math.abs(y) <= r);
                if (a < 0) left++; else if (a > 0) rightSide++;
            }
            assertTrue(right ? left > rightSide : rightSide > left, "one side is broken: " + left + " " + rightSide);
            for (int k = 1; k <= r; k++) assertTrue(RuinMachines.stands(0, k, r, right) && RuinMachines.stands(0, -k, r, right), "stands on its spokes");
        }
    }
}
