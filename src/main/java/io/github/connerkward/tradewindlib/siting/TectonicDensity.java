package io.github.connerkward.tradewindlib.siting;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.function.BiFunction;

/**
 * The density source of rule D1 (continent-dry), read through Java: the noise router's {@code continents} function of the world's {@link RandomState}, which
 * Tectonic defines as {@code tectonic:noise/full_continents} (docs/research/terrain/tectonic.md). It is the same wired function the biome source reads, so it
 * needs no datapack and no Lithostitched. Without Tectonic the registry has no {@code tectonic:} density functions and every answer is NaN (D1 is then Unknown and skipped).
 */
public final class TectonicDensity {
    private TectonicDensity() {}

    public static final ResourceLocation MARKER = ResourceLocation.parse("tectonic:noise/raw_continents");

    public static boolean present(RegistryAccess access) {
        try { return access.registryOrThrow(Registries.DENSITY_FUNCTION).containsKey(MARKER); }
        catch (RuntimeException e) { return false; }
    }

    /** (x, z) -> continents density, or NaN everywhere when Tectonic is absent */
    public static BiFunction<Integer, Integer, Double> continents(RegistryAccess access, RandomState rs) {
        if (!present(access)) return (x, z) -> Double.NaN;
        DensityFunction f = rs.router().continents();
        return (x, z) -> f.compute(new DensityFunction.SinglePointContext(x, 0, z));
    }
}
