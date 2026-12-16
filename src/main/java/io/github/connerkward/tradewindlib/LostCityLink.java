package io.github.connerkward.tradewindlib;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * MM-D525 soft link to lostcities-fixes ({@code io.github.connerkward.lcfixes.CityChunks}) by reflection: absent or older
 * lostcities-fixes means "no city chunks known" and the lost-city rule never fires. Handles are resolved once; the calls are
 * thread-safe and never generate or load a chunk.
 */
public final class LostCityLink {
    private LostCityLink() {}

    private static volatile MethodHandle isCity, exempt, enabled;
    private static volatile boolean resolved;

    private static void resolve() {
        if (resolved) return;
        synchronized (LostCityLink.class) {
            if (resolved) return;
            try {
                Class<?> c = Class.forName("io.github.connerkward.lcfixes.CityChunks", true, LostCityLink.class.getClassLoader());
                var l = MethodHandles.publicLookup();
                isCity = l.findStatic(c, "isCityChunk", MethodType.methodType(boolean.class, ChunkGenerator.class, int.class, int.class));
                exempt = l.findStatic(c, "exemptId", MethodType.methodType(boolean.class, String.class));
                enabled = l.findStatic(c, "enabled", MethodType.methodType(boolean.class));
            } catch (ReflectiveOperationException | LinkageError e) {
                isCity = exempt = enabled = null;   // lostcities-fixes absent or older than 0.4.0
            }
            resolved = true;
        }
    }

    public static boolean available() { resolve(); return isCity != null; }

    /** lostcities-fixes' cityWins switch (false when absent). */
    public static boolean enabled() {
        resolve();
        try { return enabled != null && (boolean) enabled.invoke(); } catch (Throwable t) { return false; }
    }

    /** True when the id is in the cities' avoid list (avoidStructures / villageStructures): the city moves away from it already. */
    public static boolean exemptId(String id) {
        resolve();
        try { return exempt != null && (boolean) exempt.invoke(id); } catch (Throwable t) { return false; }
    }

    /** True when Lost Cities makes (cx, cz) a city chunk on this generator's level. */
    public static boolean isCityChunk(ChunkGenerator gen, int cx, int cz) {
        resolve();
        try { return isCity != null && (boolean) isCity.invoke(gen, cx, cz); } catch (Throwable t) { return false; }
    }
}
