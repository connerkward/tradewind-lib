package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class MajorMatcherTest {
    @Test void cachedMatchesUncached() {
        List<String> rx = List.of("^tradewind_canal_villages:", "village", "[unclosed", "castle$");
        MajorMatcher m = MajorMatcher.of(rx);
        var plain = MajorSpacing.compile(rx);
        for (String id : List.of("tradewind_canal_villages:canal_town", "minecraft:village_plains", "x:old_castle", "x:nothing", "minecraft:village_plains"))
            assertEquals(MajorSpacing.priority(plain, id), m.priority(id), id);
        assertSame(m, MajorMatcher.of(List.of("^tradewind_canal_villages:", "village", "[unclosed", "castle$")));
        assertNotSame(m, MajorMatcher.of(List.of("village")));
        assertEquals(-1, MajorMatcher.of(List.of("village")).priority("x:old_castle"));
    }
}
