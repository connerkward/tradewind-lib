package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SupportTaperTest {
    @Test void builtPartIsCapped() {
        // floor carried at y=117, ground at 50: built part is y 112..117 (6 blocks), natural mound starts at 111
        assertEquals(112, SupportTaper.builtBottom(117, 6));
        assertEquals(111, SupportTaper.moundTop(117, 6));
        assertEquals(6, 117 - SupportTaper.builtBottom(117, 6) + 1);
    }

    @Test void moundWidensTowardGround() {
        int prev = -1;
        for (int ground = 110; ground >= 100; ground--) {
            int r = SupportTaper.radius(117, 6, ground, 10);
            assertTrue(r >= prev); prev = r;
        }
        assertEquals(10, SupportTaper.radius(117, 6, 50, 10));
        assertEquals(0, SupportTaper.radius(117, 6, 111, 10), "ground meets the built part: no mound");
        // slope 1:1 - each step out lowers the natural top by one
        assertEquals(111, SupportTaper.topAt(117, 6, 0));
        assertEquals(106, SupportTaper.topAt(117, 6, 5));
    }

    @Test void naturalBlocksFollowLocalSurface() {
        assertEquals("minecraft:grass_block", SupportTaper.natural("minecraft:grass_block", 0));
        assertEquals("minecraft:dirt", SupportTaper.natural("minecraft:grass_block", 2));
        assertEquals("minecraft:stone", SupportTaper.natural("minecraft:grass_block", 6));
        assertEquals("minecraft:sandstone", SupportTaper.natural("minecraft:sand", 7));
        assertEquals("minecraft:snow_block", SupportTaper.natural("minecraft:snow_block", 0));
        assertEquals("minecraft:granite", SupportTaper.natural("minecraft:granite", 9));
    }

    @Test void configDefaults() {
        assertEquals(24, SupportTaper.fillDepth);
    }
}
