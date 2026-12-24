// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** A place -> number table for many threads, about 16 bytes an entry. Full: the part that is full starts over, so it never grows past its size. */
public final class LongInts {
    /** "Not known". */
    public static final int NONE = Integer.MIN_VALUE;
    private static final int PARTS = 64;

    private final Long2IntOpenHashMap[] parts = new Long2IntOpenHashMap[PARTS];
    private final int most;
    private volatile boolean changed;

    public LongInts(int max) {
        most = Math.max(1, max / PARTS);
        for (int i = 0; i < PARTS; i++) { parts[i] = new Long2IntOpenHashMap(); parts[i].defaultReturnValue(NONE); }
    }

    public static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    private Long2IntOpenHashMap part(long k) { return parts[(int) (it.unimi.dsi.fastutil.HashCommon.mix(k) >>> 58)]; }

    public int get(long k) { var p = part(k); synchronized (p) { return p.get(k); } }

    public void put(long k, int v) {
        var p = part(k);
        synchronized (p) {
            if (p.size() >= most && !p.containsKey(k)) p.clear();
            if (p.put(k, v) != v) changed = true;
        }
    }

    public int size() { int n = 0; for (var p : parts) synchronized (p) { n += p.size(); } return n; }

    boolean takeChanged() { boolean c = changed; changed = false; return c; }
    void markChanged() { changed = true; }

    void addAll(LongInts o) {
        for (var p : o.parts) synchronized (p) {
            for (var e : p.long2IntEntrySet()) {
                var mine = part(e.getLongKey());
                synchronized (mine) { if (mine.size() < most) mine.putIfAbsent(e.getLongKey(), e.getIntValue()); }
            }
        }
    }

    int write(DataOutput out) throws IOException {
        int n = 0;
        for (var p : parts) {
            long[] k; int[] v;
            synchronized (p) { k = p.keySet().toLongArray(); v = new int[k.length]; for (int i = 0; i < k.length; i++) v[i] = p.get(k[i]); }
            out.writeInt(k.length);
            for (int i = 0; i < k.length; i++) { out.writeLong(k[i]); out.writeInt(v[i]); }
            n += k.length;
        }
        return n;
    }

    /** Adds what was saved; an answer of this run stays. */
    void read(DataInput in) throws IOException {
        for (int i = 0; i < PARTS; i++) for (int n = in.readInt(); n > 0; n--) {
            long k = in.readLong(); int v = in.readInt();
            var p = part(k);
            synchronized (p) { if (p.size() < most) p.putIfAbsent(k, v); }
        }
    }
}
