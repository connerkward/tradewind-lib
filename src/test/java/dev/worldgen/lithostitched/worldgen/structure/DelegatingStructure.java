// Conner Ward via Opus 5.5 2026
package dev.worldgen.lithostitched.worldgen.structure;

import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/** Test stand-in for Lithostitched 1.8.1's DelegatingStructure (class name, config(), delegate()). */
public class DelegatingStructure extends Structure {
    private final DelegatingConfig config;
    private final Structure delegate;
    public DelegatingStructure(Structure delegate, DelegatingConfig config) { super(new StructureSettings(delegate.biomes(), delegate.spawnOverrides(), delegate.step(), delegate.terrainAdaptation())); this.delegate = delegate; this.config = config; }
    public DelegatingConfig config() { return config; }
    public Structure delegate() { return delegate; }
    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) { return Optional.empty(); }
    @Override public StructureType<?> type() { return null; }
}
