// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class WorldFactsTest {
    @TempDir Path dir;

    private Path saved() throws IOException {
        WorldFacts f = new WorldFacts();
        for (int i = 0; i < 5000; i++) f.floor.put(LongInts.key(i - 2500, -i), i % 300 - 64);
        f.table("no mine").put(7L, 1);
        Path p = dir.resolve("data/facts.bin");
        assertEquals(5001, f.save(p, "land", "sites"));
        assertEquals(-1, f.save(p, "land", "sites"));
        return p;
    }

    private static WorldFacts read(Path p, String land, String sites) throws IOException { WorldFacts f = new WorldFacts(); f.load(p, land, sites); return f; }

    @Test void aRestartKnowsEveryHeightAndAnswer() throws IOException {
        WorldFacts f = read(saved(), "land", "sites");
        for (int i = 0; i < 5000; i++) assertEquals(i % 300 - 64, f.floor.get(LongInts.key(i - 2500, -i)));
        assertEquals(1, f.table("no mine").get(7L));
        assertEquals(LongInts.NONE, f.surface.get(LongInts.key(0, 0)));
    }

    @Test void aNewBuildingModKeepsTheGroundAndDropsTheAnswers() throws IOException {
        WorldFacts f = read(saved(), "land", "other sites");
        assertEquals(5000, f.floor.size());
        assertEquals(0, f.table("no mine").size());
    }

    @Test void otherTerrainKeepsNothing() throws IOException {
        WorldFacts f = read(saved(), "other land", "sites");
        assertEquals(0, f.floor.size() + f.table("no mine").size());
    }

    @Test void aCutFileAddsNothing() throws IOException {
        Path p = saved();
        byte[] b = Files.readAllBytes(p);
        Files.write(p, Arrays.copyOf(b, b.length * 2 / 3));
        WorldFacts f = new WorldFacts();
        assertThrows(IOException.class, () -> f.load(p, "land", "sites"));
        assertEquals(0, f.floor.size());
    }

    @Test void itNeverGrowsPastItsSizeAndManyThreadsAgree() {
        LongInts t = new LongInts(64_000);
        IntStream.range(0, 400_000).parallel().forEach(i -> { t.put(LongInts.key(i, i * 3), i); int v = t.get(LongInts.key(i, i * 3)); assertTrue(v == i || v == LongInts.NONE); });
        assertTrue(t.size() <= 64_000, "size " + t.size());
    }
}
