package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The razed-village column pass on a real block grid (map of cells): hillsides are kept, streets over a ravine are propped, floating fabric still goes. */
class RuinGrowthTest {
    @BeforeAll static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    static final class Grid implements RuinGrowth.Cells {
        final Map<Long, BlockState> m = new HashMap<>();
        final int floor;   // y of the highest natural block of the terrain (everything at or below is stone), except cells listed in m
        Grid(int floor) { this.floor = floor; }
        static long k(int x, int y, int z) { return net.minecraft.core.BlockPos.asLong(x, y, z); }
        public BlockState get(int x, int y, int z) { BlockState s = m.get(k(x, y, z)); return s != null ? s : RuinGrowth.AIR; }
        public void set(int x, int y, int z, BlockState s) { m.put(k(x, y, z), s); }
        public boolean writable(int x, int y, int z) { return true; }
        public boolean ground(int x, int y, int z) { return RuinGrowth.bearing(get(x, y, z)); }
        public boolean keep(int x, int y, int z) { return RuinGrowth.natural(get(x, y, z)); }
        public boolean fillable(int x, int y, int z) { return get(x, y, z).isAir(); }
    }

    /** What the callers run per column: street prop, connection pass, overgrowth. */
    static void razeColumn(Grid g, int yMin, int yMax) {
        RuinGrowth.fill(g, 0, 0, yMin, yMax);
        RuinGrowth.prune(g, 0, yMin - 30, 0, 0, yMax, 0);
        RuinGrowth.column(g, RuinRules.Climate.TEMPERATE, RuinRules.RUINED, 1L, 0, 0, yMin, yMax, null);
    }

    @Test void naturalTerrainIsNotVillageFabric() {
        assertTrue(RuinGrowth.natural(Blocks.ANDESITE.defaultBlockState()));
        assertTrue(RuinGrowth.natural(Blocks.GRAVEL.defaultBlockState()));
        assertTrue(RuinGrowth.natural(Blocks.STONE.defaultBlockState()));
        assertFalse(RuinGrowth.natural(Blocks.COBBLESTONE.defaultBlockState()));
        assertFalse(RuinGrowth.natural(Blocks.OAK_PLANKS.defaultBlockState()));
        assertFalse(RuinGrowth.natural(Blocks.SANDSTONE.defaultBlockState()));
    }

    @Test void hillOverhangAboveARazedCavitySurvives() {
        // a house cut into an andesite hill: the cavity (air, 11..13) is under natural stone that used to be deleted as "unsupported"
        Grid g = new Grid(9);
        for (int y = 5; y <= 10; y++) g.set(0, y, 0, Blocks.STONE.defaultBlockState());
        for (int y = 14; y <= 16; y++) g.set(0, y, 0, Blocks.ANDESITE.defaultBlockState());
        razeColumn(g, 10, 16);
        for (int y = 14; y <= 16; y++) assertEquals(Blocks.ANDESITE, g.get(0, y, 0).getBlock(), "y " + y);
    }

    @Test void razeActWouldDeleteHillsideStoneSoTheHouseSkipsNaturalBlocks() {
        // RuinPiece.house skips RuinGrowth.natural blocks before razeAct; razeAct itself removes anything of an unknown family above the lowest layer
        assertEquals(RuinRules.Act.REMOVE, RuinRules.razeAct(1L, 0, 14, 0, RuinRules.family("minecraft:andesite"), 4, RuinRules.RUINED, RuinRules.Climate.TEMPERATE));
        assertEquals(RuinRules.Act.REMOVE, RuinRules.razeAct(1L, 0, 14, 0, RuinRules.family("minecraft:gravel"), 4, RuinRules.RUINED, RuinRules.Climate.TEMPERATE));
        assertTrue(RuinGrowth.natural(Blocks.ANDESITE.defaultBlockState()) && RuinGrowth.natural(Blocks.GRAVEL.defaultBlockState()));
    }

    @Test void streetOverARavineIsPropped() {
        Grid g = new Grid(40);
        for (int y = 30; y <= 40; y++) g.set(0, y, 0, Blocks.STONE.defaultBlockState());   // ravine floor at 40, street at 52
        g.set(0, 52, 0, Blocks.DIRT_PATH.defaultBlockState());
        razeColumn(g, 52, 53);
        assertFalse(g.get(0, 52, 0).isAir(), "street kept");
        for (int y = 41; y <= 51; y++) assertFalse(g.get(0, y, 0).isAir(), "prop at " + y);
    }

    @Test void floatingPlanksStillGoAndCanFail() {
        Grid g = new Grid(40);
        for (int y = 30; y <= 40; y++) g.set(0, y, 0, Blocks.STONE.defaultBlockState());
        g.set(0, 45, 0, Blocks.OAK_PLANKS.defaultBlockState());   // planks hanging 4 above the ground, lowest layer 45
        razeColumn(g, 45, 46);
        assertTrue(g.get(0, 45, 0).isAir(), "wood over a hollow is removed (not a street material)");
    }
}
