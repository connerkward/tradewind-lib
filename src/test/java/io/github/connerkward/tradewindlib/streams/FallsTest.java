package io.github.connerkward.tradewindlib.streams;

import org.junit.jupiter.api.Test;

import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;

import static org.junit.jupiter.api.Assertions.*;

class FallsTest {
    /** a straight channel along +x, one segment per 0.6 blocks, surface y(s) at path length s, constant half-width */
    static List<Falls.Seg> chain(int length, IntToDoubleFunction y, double hw) {
        List<Falls.Seg> out = new ArrayList<>();
        for (double s = 0; s < length; s += 0.6) out.add(new Falls.Seg(s, 0, y.applyAsDouble((int) s), hw, s + 0.6, 0, y.applyAsDouble((int) (s + 0.6)), hw));
        return out;
    }

    @Test void oneBigDropIsAFall() {
        // 126 -> 113 over 10 blocks starting at s=20
        List<Falls.Fall> f = Falls.find(chain(60, s -> s < 20 ? 126 : s > 30 ? 113 : 126 - (s - 20) * 1.3, 1.5));
        assertEquals(1, f.size());
        assertTrue(f.get(0).drop() >= 12 && f.get(0).drop() <= 14, "drop " + f.get(0).drop());
        assertEquals(126, f.get(0).top(), 1.0);
    }

    @Test void cascadeOfSmallerStepsCountsTowardTheTotal() {
        // four steps of 2.5 (steep 3 block runs) with 4 blocks of flat between: total 10 within 24 blocks
        IntToDoubleFunction y = s -> {
            double h = 100;
            for (int k = 0; k < 4; k++) { int a = 10 + k * 7; h -= Math.max(0, Math.min(3, s - a)) / 3.0 * 2.5; }
            return h;
        };
        List<Falls.Fall> f = Falls.find(chain(60, y, 1.5));
        assertEquals(1, f.size(), "a cascade of 4 x 2.5 inside 24 blocks is one fall");
        assertEquals(10, f.get(0).drop(), 1.0);
    }

    @Test void stepsFarApartDoNotAddUp() {
        // two 5 block drops 40 blocks apart: neither alone reaches 8
        IntToDoubleFunction y = s -> 100 - Math.max(0, Math.min(3, s - 10)) / 3.0 * 5 - Math.max(0, Math.min(3, s - 50)) / 3.0 * 5;
        assertTrue(Falls.find(chain(90, y, 1.5)).isEmpty());
    }

    @Test void aGentleSlopeIsNotAFall() {
        assertTrue(Falls.find(chain(120, s -> 140 - s * 0.2, 1.5)).isEmpty(), "24 blocks of fall over 120 blocks of path is a hill stream");
    }

    @Test void stepsBelowTwoDoNotCount() {
        // a staircase of 1-block steps, 5 blocks apart (12 blocks over 60): total passes 8 but no step reaches 2
        IntToDoubleFunction y = s -> 100 - Math.floor(Math.min(s, 60) / 5.0);
        assertTrue(Falls.find(chain(70, y, 1.5)).isEmpty());
    }

    @Test void aNarrowChannelIsNotAFall() {
        assertTrue(Falls.find(chain(60, s -> s < 20 ? 126 : s > 30 ? 113 : 126 - (s - 20) * 1.3, 0.8)).isEmpty());
    }

    @Test void srFileRoundTripAndTheRealPlan() throws Exception {
        Path dir = Files.createTempDirectory("srn");
        try {
            Path f = dir.resolve("r.0.0.srn");
            List<Falls.Seg> segs = chain(60, s -> s < 20 ? 126 : s > 30 ? 113 : 126 - (s - 20) * 1.3, 1.5);
            try (DataOutputStream o = new DataOutputStream(Files.newOutputStream(f))) {
                o.writeInt(0x53524E31); o.writeInt(33); o.writeLong(1L); o.writeInt(segs.size());
                for (Falls.Seg s : segs) { for (double d : new double[]{s.x0(), s.z0(), s.y0(), s.hw0(), s.x1(), s.z1(), s.y1(), s.hw1(), 1, 1}) o.writeDouble(d); }
            }
            SrFile plan = new SrFile(dir);
            assertTrue(plan.ready(0, 0, 60, 5));
            assertFalse(plan.ready(0, 0, 900, 5), "the plate to the east is not built");
            assertFalse(plan.waterWithin(40, 20, 50, 30, 10, 100), "channel at z 0 is 20 blocks off: not within 10");
            assertTrue(plan.waterWithin(30, 5, 40, 12, 10, 100));
            assertFalse(plan.waterWithin(30, 30, 40, 40, 10, 100));
            assertNotNull(plan.cell(10, 0));
            assertNull(plan.cell(10, 8));
            assertEquals(1, plan.falls(0, -10, 60, 10).size());
            assertEquals(0, plan.falls(40, -10, 60, 10).size(), "the lip is outside this window");
        } finally {
            try (var s = Files.walk(dir)) { s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        }
    }

    /** gen8 (2026-12-16): SR creates its plate directory seconds after server start; a plan made at start must still see plates written later. */
    @Test void planMadeBeforeTheDirectoryExistsSeesLaterPlates() throws Exception {
        Path root = Files.createTempDirectory("srroot");
        try {
            Path dir = root.resolve("streamsreflowing").resolve("minecraft_overworld");
            StreamsPlan plan = StreamsPlans.forWorld(dir, true, () -> null);
            assertNotSame(NoPlan.INSTANCE, plan, "Streams loaded: a file plan even with no directory yet");
            assertFalse(plan.ready(0, 0, 60, 5));
            Files.createDirectories(dir);
            List<Falls.Seg> segs = chain(60, s -> s < 20 ? 126 : s > 30 ? 113 : 126 - (s - 20) * 1.3, 1.5);
            try (DataOutputStream o = new DataOutputStream(Files.newOutputStream(dir.resolve("r.0.0.srn")))) {
                o.writeInt(0x53524E31); o.writeInt(33); o.writeLong(1L); o.writeInt(segs.size());
                for (Falls.Seg s : segs) { for (double d : new double[]{s.x0(), s.z0(), s.y0(), s.hw0(), s.x1(), s.z1(), s.y1(), s.hw1(), 1, 1}) o.writeDouble(d); }
            }
            assertTrue(plan.ready(0, 0, 60, 5));
            assertEquals(1, plan.falls(0, -10, 60, 10).size());
            assertSame(NoPlan.INSTANCE, StreamsPlans.forWorld(dir, false, () -> null), "Streams not loaded: no plan");
        } finally {
            try (var s = Files.walk(root)) { s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        }
    }

    /** the gen7 plan (private; set -Dtradewind.test.gen7plan=<plate dir>): the cascade at 2328,-303 that the old 48 block window missed, and nothing near the fake fall at 2440,-2883 */
    @Test void gen7PlanWhenPresent() {
        Path dir = Path.of(System.getProperty("tradewind.test.gen7plan", "/nonexistent"));
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isDirectory(dir));
        SrFile plan = new SrFile(dir);
        assertTrue(plan.ready(2200, -500, 2600, -100));
        List<Falls.Fall> near = plan.falls(2250, -400, 2450, -200);
        assertTrue(near.stream().anyMatch(f -> Math.hypot(f.x() - 2328, f.z() + 303) < 12 && f.drop() >= 40), "the 48 block cascade near 2328,-303: " + near);
        assertTrue(plan.falls(2340, -2980, 2540, -2780).isEmpty(), "no planned fall within 100 blocks of the fake waterfall village at 2440,-2883");
        assertNotNull(plan.cell(2383, -347), "the stream the village at 2475,-301 missed");
    }
}
