package io.github.connerkward.tradewindlib.streams;

import java.util.List;

/** No Streams plan (SR not loaded, or no plate files): everything is unknown. */
public final class NoPlan implements StreamsPlan {
    public static final NoPlan INSTANCE = new NoPlan();
    private NoPlan() {}
    @Override public boolean ready(int a, int b, int c, int d) { return false; }
    @Override public boolean waterWithin(int a, int b, int c, int d, int pad, int minY) { return false; }
    @Override public List<Falls.Fall> falls(int a, int b, int c, int d) { return List.of(); }
    @Override public Cell cell(int x, int z) { return null; }
    @Override public String name() { return "none"; }
}
