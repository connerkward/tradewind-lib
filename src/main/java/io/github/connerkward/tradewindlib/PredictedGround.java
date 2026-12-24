// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

/** Is this thread inside Country Roads' quick village search, where heights are predictions and answers are placeholders? False without that mod. */
public final class PredictedGround {
    private PredictedGround() {}

    /** Country Roads is here but its marker could not be read: then nobody can tell a prediction from a real height, and none is kept. */
    private static boolean blind;
    private static final ThreadLocal<int[]> DEPTH = depth();

    @SuppressWarnings("unchecked")
    private static ThreadLocal<int[]> depth() {
        try {
            var f = Class.forName("io.github.profetgit.countryroads.world.FastHeights").getDeclaredField("DEPTH");
            f.setAccessible(true);
            return (ThreadLocal<int[]>) f.get(null);
        } catch (ClassNotFoundException e) {
            return null;   // no Country Roads
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            blind = true;
            org.slf4j.LoggerFactory.getLogger("tradewind_lib").warn("Country Roads' height prediction marker was not found; ground heights are not remembered", e);
            return null;
        }
    }

    public static boolean on() {
        if (DEPTH == null) return blind;
        int[] d = DEPTH.get();
        return d != null && d[0] > 0;
    }
}
