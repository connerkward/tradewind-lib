package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RivalExistenceTest {
    @Test void memoComputesOncePerKey() {
        RivalExistence.clear();
        AtomicInteger n = new AtomicInteger();
        var k = new RivalExistence.Key(null, 1L, 2, 3L);
        assertFalse(RivalExistence.memo(k, () -> { n.incrementAndGet(); return false; }));
        assertFalse(RivalExistence.memo(k, () -> { n.incrementAndGet(); return true; }));
        assertEquals(1, n.get());
        assertTrue(RivalExistence.memo(new RivalExistence.Key(null, 1L, 2, 4L), () -> true));
    }

    @Test void memoIsBounded() {
        RivalExistence.clear();
        for (int i = 0; i < RivalExistence.MAX * 2 + 5; i++) RivalExistence.memo(new RivalExistence.Key(null, 0L, 0, i), () -> true);
        assertTrue(RivalExistence.size() <= RivalExistence.MAX);
    }

    @Test void ghostRivalDoesNotVeto() {
        // a rival that does not exist is simply left out of the list handed to MajorSpacing: no veto
        var own = new MajorSpacing.Entry(0, 5, "a:town", false);
        var ghost = new MajorSpacing.Entry(0, 1, "a:bridge", false);
        assertTrue(MajorSpacing.veto(own, java.util.List.of(new MajorSpacing.Rival(ghost, 2)), 8, 8));
        assertFalse(MajorSpacing.veto(own, java.util.List.of(), 8, 8));
    }
}
