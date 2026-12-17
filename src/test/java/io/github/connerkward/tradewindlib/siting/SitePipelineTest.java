package io.github.connerkward.tradewindlib.siting;

import io.github.connerkward.tradewindlib.streams.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

/** The rules run on a FakeTerrain; each test has a case that must fail and a case that must pass. */
class SitePipelineTest {
    /** terrain defined by two functions */
    record Fake(BiFunction<Integer, Integer, Integer> g, BiFunction<Integer, Integer, Integer> s) implements TerrainView {
        @Override public int ground(int x, int z) { return g.apply(x, z); }
        @Override public int surface(int x, int z) { return s.apply(x, z); }
        @Override public int sea() { return 63; }
    }
    static Fake flat(int y) { return new Fake((x, z) -> y, (x, z) -> y); }
    static Grid grid(TerrainView v) { return Grid.sample(v, Footprint.of(-48, -48, 48, 48, 8, 169)); }
    static SiteSpec spec(int floor) { return new SiteSpec(24, 0.15, 0, floor, 0.30, 0.05, 10); }

    @Test void footprintGridCoversTheWholeBoxAndRespectsTheCap() {
        Footprint f = Footprint.of(0, 0, 200, 200, 8, 169);
        assertTrue(f.nx() * f.nz() <= 169, "capped");
        assertEquals(0, f.x(0)); assertEquals(200, f.x(f.nx() - 1), "the far edge is sampled, not just the centre");
    }

    @Test void g1Relief() {
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g1Relief(grid(flat(70)), spec(70)));
        Verdict v = PlacementRules.g1Relief(grid(new Fake((x, z) -> 70 + x / 2, (x, z) -> 70 + x / 2)), spec(70));
        assertEquals("G1 relief", ((Verdict.Fail) v).rule());
    }

    @Test void g3WetShareSeesAPondEdgeThatACentrePointMisses() {
        // water over the west 30% of the footprint, dry centre: the old centre/corner test passes this, the footprint share does not
        Fake lake = new Fake((x, z) -> x < -19 ? 50 : 70, (x, z) -> x < -19 ? 63 : 70);
        assertEquals("G3 dry-pad", ((Verdict.Fail) PlacementRules.g3DryPad(grid(lake), spec(70))).rule());
        Fake pond = new Fake((x, z) -> x < -40 ? 50 : 70, (x, z) -> x < -40 ? 63 : 70);   // 1 sample column of 13 (~8%)
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g3DryPad(grid(pond), spec(70)));
    }

    @Test void g3sShallowRiverThatG3Misses() {
        // a 1 deep river over the west 31%: not "deep water" for G3 (depth over 2), but a third of the village would stand in a river
        Fake river = new Fake((x, z) -> 70, (x, z) -> x < -20 ? 71 : 70);
        SiteSpec strict = new SiteSpec(24, 0.15, 0, 70, 0.30, 0.05, 10, 0.25);
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g3DryPad(grid(river), strict), "G3 alone lets it through (red)");
        assertEquals("G3s shallow-water", ((Verdict.Fail) PlacementRules.g3sShallowWater(grid(river), strict)).rule());
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g3sShallowWater(grid(new Fake((x, z) -> 70, (x, z) -> x < -40 ? 71 : 70)), strict), "a ford at the edge (about 8%) is fine");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g3sShallowWater(grid(river), spec(70)), "seven-argument spec: shallow water not checked");
    }

    @Test void g4PadStandingInWater() {
        Fake lake = new Fake((x, z) -> 55, (x, z) -> 66);          // 11 deep everywhere, surface at the pad floor
        assertEquals("G4 no-water-under-pad", ((Verdict.Fail) PlacementRules.g4NoWaterUnderPad(grid(lake), spec(66))).rule());
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g4NoWaterUnderPad(grid(lake), spec(90)), "water far below the pad is a bridge, not a pad in a lake");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g4NoWaterUnderPad(grid(lake), spec(SiteSpec.NO_FLOOR)), "unknown floor: skipped");
    }

    @Test void g6PadSupportCatchesTheCampOnTheCliffEdge() {
        // pad floor y 150, ground 150 on the east half and 118 on the west half: half the columns hang 32 blocks over air (the 2802,-2522 camp)
        Fake edge = new Fake((x, z) -> x < 0 ? 118 : 150, (x, z) -> x < 0 ? 118 : 150);
        Verdict v = PlacementRules.g6PadSupport(grid(edge), spec(150));
        assertEquals("G6 pad-support", ((Verdict.Fail) v).rule());
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g6PadSupport(grid(flat(150)), spec(150)));
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g6PadSupport(grid(new Fake((x, z) -> 152, (x, z) -> 152)), spec(150)), "ground above the floor is buried, not hanging");
    }

    @Test void c1BiomeGate() {
        Grid g = grid(flat(70));
        assertEquals("C1 biome-gate", ((Verdict.Fail) PlacementRules.c1BiomeGate(g, (x, z) -> x == 48 && z == 0)).rule());
        assertInstanceOf(Verdict.Pass.class, PlacementRules.c1BiomeGate(g, (x, z) -> false));
    }

    @Test void d1IsUnknownWithoutTectonicAndFailsOnTheShelf() {
        Footprint f = new Footprint(-8, -8, 8, 8, 8);
        assertInstanceOf(Verdict.Unknown.class, PlacementRules.d1ContinentDry(f, (x, z) -> Double.NaN));
        assertEquals("D1 continent-dry", ((Verdict.Fail) PlacementRules.d1ContinentDry(f, (x, z) -> -0.30)).rule());
        assertInstanceOf(Verdict.Pass.class, PlacementRules.d1ContinentDry(f, (x, z) -> 0.3));
        assertInstanceOf(Verdict.Pass.class, PlacementRules.d1ContinentDry(f, (x, z) -> -0.131), "gen7 flower forest (inland land) reads -0.131: not refused");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.d1ContinentDry(f, (x, z) -> -0.067), "gen7 plains village reads -0.067: not refused");
    }

    /** a plan with one channel column band */
    record PlanStub(boolean ready, boolean water) implements StreamsPlan {
        @Override public boolean ready(int a, int b, int c, int d) { return ready; }
        @Override public boolean waterWithin(int a, int b, int c, int d, int pad, int minY) { return water; }
        @Override public List<Falls.Fall> falls(int a, int b, int c, int d) { return List.of(); }
        @Override public Cell cell(int x, int z) { return null; }
        @Override public String name() { return "stub"; }
    }

    @Test void streamRules() {
        Footprint f = new Footprint(0, 0, 40, 40, 8);
        assertEquals("S1 stream-keepoff", ((Verdict.Fail) PlacementRules.s1StreamKeepOff(new PlanStub(true, true), f, spec(70))).rule());
        assertInstanceOf(Verdict.Pass.class, PlacementRules.s1StreamKeepOff(new PlanStub(true, false), f, spec(70)));
        assertInstanceOf(Verdict.Unknown.class, PlacementRules.s1StreamKeepOff(NoPlan.INSTANCE, f, spec(70)), "no plan: unknown, never a silent pass");
        Verdict v = PlacementRules.s2StreamVetoMirror(new PlanStub(true, true), f, 80, false, false);
        assertTrue(((Verdict.Fail) v).why().startsWith("sr-would-delete"));
        assertInstanceOf(Verdict.Pass.class, PlacementRules.s2StreamVetoMirror(new PlanStub(true, true), f, 80, true, false), "jigsaw: SR trims pieces instead of deleting");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.s2StreamVetoMirror(new PlanStub(true, true), f, 80, false, true), "always_generates id");
    }

    @Test void k1Overlap() {
        Footprint f = new Footprint(0, 0, 20, 20, 8);
        assertEquals("K1 overlap", ((Verdict.Fail) PlacementRules.k1Overlap(f, List.of(new int[]{22, 22, 40, 40}))).rule(), "inside the 2 block margin");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.k1Overlap(f, List.of(new int[]{30, 30, 40, 40})));
    }

    @Test void pipelineStopsAtTheFirstFailureAndLogsTheRuleNoFallback() {
        List<String> log = new ArrayList<>();
        int[] ran = {0};
        Verdict v = SitePipeline.run("pillagers:camp", "[1, 2]", List.of(
                SitePipeline.Rule.of("G1 relief", () -> { ran[0]++; return Verdict.fail("G1 relief", "has 40 blocks of relief"); }),
                SitePipeline.Rule.of("G3 dry-pad", () -> { ran[0]++; return Verdict.PASS; })), log::add);
        assertInstanceOf(Verdict.Fail.class, v);
        assertEquals(1, ran[0], "later rules never run once one rejects");
        assertEquals(List.of("site pillagers:camp [1, 2]: reject G1 relief has 40 blocks of relief"), log, "one log line, naming the rule");
    }

    @Test void unknownIsSkippedUnlessTheRuleIsStrict() {
        List<String> log = new ArrayList<>();
        assertInstanceOf(Verdict.Pass.class, SitePipeline.run("g", "c", List.of(SitePipeline.Rule.of("S1", () -> Verdict.unknown("S1", "no plan"))), log::add));
        assertTrue(log.get(0).contains("ok 0 rules, skipped S1"));
        log.clear();
        Verdict v = SitePipeline.run("rugged_waterfall", "c", List.of(SitePipeline.Rule.strict("S3", () -> Verdict.unknown("S3", "no plan"))), log::add);
        assertInstanceOf(Verdict.Fail.class, v, "a waterfall village that cannot see a plan does not start");
        assertTrue(log.get(0).contains("reject S3"));
    }

    // ---- MM-D557: G3 25%, G3s 30%, G4 interior only ----

    @Test void g4IgnoresABankAlongTheEdgeButNotALakeInTheMiddle() {
        // deep water (11) at the floor along the west quarter: a river bank, G3's to judge (about 23% of the columns)
        Fake bank = new Fake((x, z) -> x < -26 ? 55 : 66, (x, z) -> 66);
        SiteSpec s = spec(66);
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g4NoWaterUnderPad(grid(bank), s), "edge water is not a pad in a lake");
        Fake pond = new Fake((x, z) -> Math.abs(x) < 12 && Math.abs(z) < 12 ? 55 : 66, (x, z) -> 66);
        assertEquals("G4 no-water-under-pad", ((Verdict.Fail) PlacementRules.g4NoWaterUnderPad(grid(pond), s)).rule(), "a pond under the middle still fails");
    }

    @Test void defaultsLetA25PercentBankSitePassG3AndG3sButKeepThe35PercentSunkenVillageOut() {
        io.github.connerkward.tradewindlib.VetoSettings d = new DefaultsOnly();
        SiteSpec s = new SiteSpec(40, Math.min(0.3, d.footprintMaxWetShare()), 0, 60, d.footprintMaxHangShare(), 0.05, 10, d.footprintMaxShallowShare());
        // west 23% deep (a river along the bank): refused by the old 15%, passes G3, G3s and G4 now
        Fake bank = new Fake((x, z) -> x < -26 ? 55 : 66, (x, z) -> x < -26 ? 63 : 66);
        Grid g = grid(bank);
        assertInstanceOf(Verdict.Fail.class, PlacementRules.g3DryPad(g, spec(60)), "the old 15% refused it");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g3DryPad(g, s), PlacementRules.shares(g, s));
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g3sShallowWater(g, s), PlacementRules.shares(g, s));
        assertInstanceOf(Verdict.Pass.class, PlacementRules.g4NoWaterUnderPad(g, s), PlacementRules.shares(g, s));
        // gen7 -480,-2624: a third of the footprint in a 1-2 deep river
        Fake sunken = new Fake((x, z) -> 62, (x, z) -> x < -15 ? 63 : 62);
        assertEquals("G3s shallow-water", ((Verdict.Fail) PlacementRules.g3sShallowWater(grid(sunken), s)).rule(), PlacementRules.shares(grid(sunken), s));
        // 29% deep (264,-762 before the change) still fails G3 at 25%
        Fake epic = new Fake((x, z) -> x < -20 ? 55 : 66, (x, z) -> x < -20 ? 63 : 66);
        assertEquals("G3 dry-pad", ((Verdict.Fail) PlacementRules.g3DryPad(grid(epic), s)).rule(), PlacementRules.shares(grid(epic), s));
    }

    /** VetoSettings with only the abstract methods filled: the defaults under test are the interface's own */
    static final class DefaultsOnly implements io.github.connerkward.tradewindlib.VetoSettings {
        public int keepAreaBuffer() { return -1; }
        public java.util.regex.Pattern keepExceptPattern() { return null; }
        public boolean majorSpacingEnabled() { return false; }
        public List<? extends String> majorStructureSpacing() { return List.of(); }
        public int majorSpacingChunks() { return 0; }
        public int majorSpacingUndergroundChunks() { return 0; }
        public java.util.Set<String> oceanAdjacentIds() { return java.util.Set.of(); }
        public boolean noFloatOnWater() { return true; }
        public java.util.regex.Pattern floatAllowPattern() { return null; }
        public java.util.regex.Pattern siteCheckPattern() { return null; }
        public java.util.regex.Pattern siteFlatPattern() { return null; }
        public int siteMaxRelief() { return 40; }
        public int siteFlatMaxRelief() { return 24; }
        public double siteMaxWetShare() { return 0.3; }
        public boolean lostCityVeto() { return false; }
    }

    // ---- W1 surface-water ----

    /** the labyrinth tower box, relative: x 0..20, z 0..15 */
    static final List<int[]> TOWER = List.of(new int[]{0, 0, 20, 15});

    @Test void w1RefusesTheLabyrinthOnDryNoiseGroundBesideARiverBiome() {
        Fake bankFlush = new Fake((x, z) -> 62, (x, z) -> 62);                    // noise: dry ground at sea - 1, flush with the river
        BiPredicateStub riverEast = new BiPredicateStub(20);                       // river biome from x 20 on
        Verdict v = PlacementRules.w1SurfaceWater(TOWER, bankFlush, riverEast, NoPlan.INSTANCE, 22, 0.10);
        assertEquals("W1 surface-water", ((Verdict.Fail) v).rule(), "Navigable Rivers' disks will widen the river over this footprint");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.w1SurfaceWater(TOWER, bankFlush, new BiPredicateStub(80), NoPlan.INSTANCE, 22, 0.10), "river 60 blocks away: dry");
        Fake highBank = new Fake((x, z) -> 72, (x, z) -> 72);
        assertInstanceOf(Verdict.Pass.class, PlacementRules.w1SurfaceWater(TOWER, highBank, riverEast, NoPlan.INSTANCE, 22, 0.10), "ground 9 over the river: out of the disks' band");
    }

    @Test void w1RefusesNoiseWaterAndPlannedStreams() {
        Fake half = new Fake((x, z) -> x > 10 ? 58 : 66, (x, z) -> x > 10 ? 62 : 66);   // the east half of the pad is river in the noise
        assertEquals("W1 surface-water", ((Verdict.Fail) PlacementRules.w1SurfaceWater(TOWER, half, new BiPredicateStub(999), NoPlan.INSTANCE, 22, 0.10)).rule());
        Fake dry = new Fake((x, z) -> 66, (x, z) -> 66);
        assertInstanceOf(Verdict.Pass.class, PlacementRules.w1SurfaceWater(TOWER, dry, new BiPredicateStub(999), NoPlan.INSTANCE, 22, 0.10));
        assertEquals("W1 surface-water", ((Verdict.Fail) PlacementRules.w1SurfaceWater(TOWER, dry, new BiPredicateStub(999), new PlanStub(true, true), 60, 0.10)).rule(), "a Streams channel beside it");
        assertInstanceOf(Verdict.Pass.class, PlacementRules.w1SurfaceWater(List.of(), half, new BiPredicateStub(0), NoPlan.INSTANCE, 22, 0.10), "nothing at the surface");
    }

    @Test void surfaceBoxesKeepTheTowerAndDropTheBuriedHalls() {
        var tower = new net.minecraft.world.level.levelgen.structure.BoundingBox(268, 22, -704, 288, 83, -689);
        var hall = new net.minecraft.world.level.levelgen.structure.BoundingBox(275, 24, -715, 285, 32, -705);
        List<int[]> s = io.github.connerkward.tradewindlib.StartVeto.surfaceBoxes(List.of(tower, hall), (x, z) -> 62);
        assertEquals(1, s.size());
        assertArrayEquals(new int[]{268, -704, 288, -689}, s.get(0));
    }

    record BiPredicateStub(int riverFromX) implements java.util.function.BiPredicate<Integer, Integer> {
        @Override public boolean test(Integer x, Integer z) { return x >= riverFromX; }
    }
}
