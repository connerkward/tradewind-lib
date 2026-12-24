package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Country Roads runs the scan on several threads (countryroads.scanThreads); the memos our site rules keep must give the single-thread answers. */
class ScanThreadSafetyTest {
    static final int THREADS = 8, KEYS = 300;

    /** The pure decision the memo stands in for. */
    private static boolean truth(int i) { return (i * 31 + 7) % 3 != 0; }

    @Test void rivalMemoComputesOncePerKeyAndAgreesWithSingleThread() throws Exception {
        RivalExistence.clear();
        Map<Integer, AtomicInteger> calls = new ConcurrentHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<boolean[]>> fs = new ArrayList<>();
        for (int t = 0; t < THREADS; t++) {
            final int off = t * 37;
            fs.add(pool.submit(() -> {
                go.await();
                boolean[] out = new boolean[KEYS];
                for (int n = 0; n < KEYS; n++) {
                    int i = (n + off) % KEYS;   // every thread walks the same keys from a different start: they collide
                    out[i] = RivalExistence.memo(new RivalExistence.Key(null, 1L, 2, i), () -> {
                        calls.computeIfAbsent(i, k -> new AtomicInteger()).incrementAndGet();
                        try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                        return truth(i);
                    });
                }
                return out;
            }));
        }
        go.countDown();
        for (Future<boolean[]> f : fs) {
            boolean[] got = f.get();
            for (int i = 0; i < KEYS; i++) assertEquals(truth(i), got[i], "key " + i);
        }
        pool.shutdown();
        for (int i = 0; i < KEYS; i++) assertEquals(1, calls.get(i).get(), "key " + i + " computed more than once");
    }

    @Test void rivalMemoDoesNotRememberAFailure() {
        RivalExistence.clear();
        var k = new RivalExistence.Key(null, 9L, 9, 9);
        assertThrows(IllegalStateException.class, () -> RivalExistence.memo(k, () -> { throw new IllegalStateException("x"); }));
        assertTrue(RivalExistence.memo(k, () -> true));
    }

    @Test void villageBiomeKeysSeparateLevelsAndStructures() {
        var a = RivalExistenceTest.plain();
        var b = RivalExistenceTest.plain();
        // the memo key names the level: same structure and coordinates in two levels are two answers
        assertNotEquals(new VillageBiome.Key(a, 1, 0, 0, 5, 5), new VillageBiome.Key(a, 2, 0, 0, 5, 5));
        assertEquals(new VillageBiome.Key(a, 1, 0, 0, 5, 5), new VillageBiome.Key(a, 1, 0, 0, 5, 5));
        assertNotEquals(new VillageBiome.SKey(1, 0, 0, 48), new VillageBiome.SKey(2, 0, 0, 48));
        // eligibility is per structure object, never per identityHashCode (two objects can collide on that)
        assertNotEquals(new VillageBiome.EKey(a, "minecraft:plains"), new VillageBiome.EKey(b, "minecraft:plains"));
        assertEquals(new VillageBiome.EKey(a, "minecraft:plains"), new VillageBiome.EKey(a, "minecraft:plains"));
    }
}
