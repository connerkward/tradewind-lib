// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * The last noise cells a thread worked out (MM-383). For one ground height the game fills the noise at the four corners of a 4x4 block cell, from bottom to top, and
 * throws it away: the next block costs the same again. A bridge or bank search reads whole rows and patches, so here the cell is kept and the next block in it only
 * interpolates. The game's own loop still reads it, so the answer is the same block for block ({@code -Dtradewind.checkCells=true} compares every one).
 */
public final class NoiseCells {
    private NoiseCells() {}

    public static final boolean CHECK = Boolean.getBoolean("tradewind.checkCells");
    public static final AtomicLong REUSED = new AtomicLong(), MADE = new AtomicLong(), WRONG = new AtomicLong();
    private static final int KEEP = 32;

    private record Key(Object generator, int x, int z, NoiseSettings shape) {}

    private static final class Cell {
        final NoiseChunk noise;
        boolean filled, busy;
        Cell(NoiseChunk n) { noise = n; }
    }

    private static final class Mine {
        RandomState world;
        int off;
        final Map<Key, Cell> cells = new LinkedHashMap<>(64, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Key, Cell> e) { return size() > KEEP; }
        };
        /** Cells being read now, innermost last: working out a height may ask for another one. Null = not kept. */
        final java.util.ArrayList<Cell> open = new java.util.ArrayList<>();
    }

    private static final ThreadLocal<Mine> MINE = ThreadLocal.withInitial(Mine::new);

    public static NoiseChunk get(Object generator, RandomState world, int x, int z, NoiseSettings shape, java.util.function.Supplier<NoiseChunk> make) {
        Mine m = MINE.get();
        if (m.off > 0 || !RazedConfig.keepNoiseCells()) { m.open.add(new Cell(make.get())); return m.open.getLast().noise; }
        if (m.world != world) { m.cells.clear(); m.open.clear(); m.world = world; }
        Key k = new Key(generator, x, z, shape);
        Cell c = m.cells.get(k);
        if (c == null || c.busy) {   // busy: being read further up this call, or its reader failed
            c = new Cell(make.get());
            m.cells.put(k, c);
            MADE.incrementAndGet();
        } else REUSED.incrementAndGet();
        c.busy = true;
        m.open.add(c);
        return c.noise;
    }

    /** Has this cell still to be filled? */
    public static boolean empty(NoiseChunk n) { Cell c = of(n); return c == null || !c.filled; }

    public static void filled(NoiseChunk n) { Cell c = of(n); if (c != null) c.filled = true; }

    public static void close(NoiseChunk n) {
        var open = MINE.get().open;
        while (!open.isEmpty()) {
            Cell c = open.removeLast();
            if (c.noise == n) { c.busy = false; return; }
        }
    }

    private static Cell of(NoiseChunk n) {
        var open = MINE.get().open;
        for (int i = open.size() - 1; i >= 0; i--) if (open.get(i).noise == n) return open.get(i);
        return null;
    }

    /** Runs it the game's way, with nothing kept. */
    public static <T> T without(java.util.function.Supplier<T> work) {
        Mine m = MINE.get();
        m.off++;
        try { return work.get(); } finally { m.off--; }
    }
}
