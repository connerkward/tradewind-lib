package io.github.connerkward.tradewindlib.streams;

import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Supplier;

/**
 * Streams plan through Streams Reflowing's own engine by reflection ({@code StreamsWorldgen.engineIfPresent(ServerLevel)}, {@code RiverEngine.plan(x,z)},
 * {@code platesTouchingBox}, {@code platesReady}; names verified with javap on 2.17.5, not published API). Used as the spike backend
 * ({@code -Dtradewind.streams.backend=reflect}): column answers and plate readiness come from the engine, everything geometric (falls, water-within) from
 * the plate files via {@code files}. Any reflection failure disables this backend for the run and is logged once.
 */
public final class SrReflect implements StreamsPlan {
    private final SrFile files;
    private final Supplier<Object> serverLevel;       // the overworld ServerLevel, resolved lazily (levels are not built at ServerAboutToStart)
    private volatile boolean broken;
    private Method engineIfPresent, plan, platesTouchingBox, platesReady, inChannel, waterSurfaceY, flowDirX, flowDirZ;
    private volatile int checks;

    public SrReflect(SrFile files, Supplier<Object> serverLevel) { this.files = files; this.serverLevel = serverLevel; }

    private Object engine() {
        if (broken) return null;
        try {
            if (engineIfPresent == null) {
                Class<?> w = Class.forName("dev.streamsreflowing.worldgen.StreamsWorldgen"), e = Class.forName("dev.streamsreflowing.core.RiverEngine"),
                        c = Class.forName("dev.streamsreflowing.core.compose.ColumnPlan");
                engineIfPresent = w.getMethod("engineIfPresent", Class.forName("net.minecraft.server.level.ServerLevel"));
                plan = e.getMethod("plan", int.class, int.class);
                platesTouchingBox = e.getMethod("platesTouchingBox", int.class, int.class, int.class, int.class);
                platesReady = e.getMethod("platesReady", Class.forName("[Ldev.streamsreflowing.core.plate.PlateKey;"));
                inChannel = c.getMethod("inChannel"); waterSurfaceY = c.getMethod("waterSurfaceY");
                flowDirX = c.getMethod("flowDirX"); flowDirZ = c.getMethod("flowDirZ");
            }
            Object lvl = serverLevel.get();
            return lvl == null ? null : engineIfPresent.invoke(null, lvl);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            io.github.connerkward.tradewindlib.TradewindLib.LOGGER.warn("streams reflect backend disabled: {}", e.toString());
            return null;
        }
    }

    @Override public boolean ready(int minX, int minZ, int maxX, int maxZ) {
        Object eng = engine();
        if (eng == null) return files.ready(minX, minZ, maxX, maxZ);
        try {
            boolean r = (boolean) platesReady.invoke(eng, platesTouchingBox.invoke(eng, minX, minZ, maxX, maxZ));
            if (checks < 6) {                                   // spike evidence: engine vs plate file at structure start
                checks++;
                int cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
                Object p = plan.invoke(eng, cx, cz);
                Cell f = files.cell(cx, cz);
                io.github.connerkward.tradewindlib.TradewindLib.LOGGER.info("streams reflect check box {},{}..{},{}: engine ready={} file ready={}; centre column engine inChannel={} y={} / file {}",
                        minX, minZ, maxX, maxZ, r, files.ready(minX, minZ, maxX, maxZ), inChannel.invoke(p), waterSurfaceY.invoke(p), f);
            }
            return r;
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            io.github.connerkward.tradewindlib.TradewindLib.LOGGER.warn("streams reflect backend disabled: {}", e.toString());
            return files.ready(minX, minZ, maxX, maxZ);
        }
    }

    @Override public Cell cell(int x, int z) {
        Object eng = engine();
        if (eng == null) return files.cell(x, z);
        try {
            Object p = plan.invoke(eng, x, z);
            if (!(boolean) inChannel.invoke(p)) return null;
            return new Cell((int) waterSurfaceY.invoke(p), 0, (double) flowDirX.invoke(p), (double) flowDirZ.invoke(p));
        } catch (ReflectiveOperationException | RuntimeException e) { broken = true; return files.cell(x, z); }
    }

    @Override public boolean waterWithin(int a, int b, int c, int d, int pad, int minY) { return files.waterWithin(a, b, c, d, pad, minY); }
    @Override public List<Falls.Fall> falls(int a, int b, int c, int d) { return files.falls(a, b, c, d); }
    @Override public String name() { return "SrReflect+" + files.name(); }
}
