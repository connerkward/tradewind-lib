// Conner Ward via Opus 5.5 2026
package dev.worldgen.lithostitched.worldgen.structure;

import dev.worldgen.lithostitched.api.worldgen.placementcondition.PlacementCondition;

import java.util.Optional;

/** Test stand-in for Lithostitched 1.8.1's DelegatingConfig. */
public final class DelegatingConfig {
    private final Optional<PlacementCondition> spawnCondition;
    public DelegatingConfig(Optional<PlacementCondition> c) { this.spawnCondition = c; }
    public Optional<PlacementCondition> spawnCondition() { return spawnCondition; }
}
