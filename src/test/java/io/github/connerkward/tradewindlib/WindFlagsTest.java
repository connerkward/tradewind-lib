package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WindFlagsTest {
    @BeforeAll
    static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void absentModPlacesNothing() {
        assertTrue(WindFlags.block().isEmpty(), "no aeronauticswinds in the test classpath");
    }

    @Test
    void openStateClearsPoweredAndIgnoresMissingProps() {
        var on = Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.POWERED, true);
        assertTrue(on.getValue(BlockStateProperties.POWERED));
        assertFalse(WindFlags.openState(Blocks.LEVER).getValue(BlockStateProperties.POWERED));
        assertEquals(Blocks.STONE.defaultBlockState(), WindFlags.openState(Blocks.STONE)); // no furled/powered: untouched
    }

    @Test
    void dataIsDyeNameAndNullDefaultsToWhite() {
        CompoundTag t = WindFlags.data(DyeColor.RED, BannerPatternLayers.EMPTY, null);
        assertEquals("red", t.getString("Base"));
        assertFalse(t.contains("Patterns"));
        assertEquals("white", WindFlags.data(null, null, null).getString("Base"));
    }

    @Test
    void layerCapMatchesTheFlagEntity() {
        assertEquals(16, WindFlags.MAX_LAYERS);
    }

    /** MM-361: the raiders' design lay on its side on the outpost flag. */
    @Test
    void raiderDesignStandsUpright() {
        var patterns = net.minecraft.data.registries.VanillaRegistries.createLookup().lookupOrThrow(net.minecraft.core.registries.Registries.BANNER_PATTERN);
        var lead = net.minecraft.world.entity.raid.Raid.getLeaderBannerInstance(patterns).get(net.minecraft.core.component.DataComponents.BANNER_PATTERNS);
        var got = WindFlags.upright(lead, patterns).layers().stream()
                .map(l -> l.color().getSerializedName() + " " + l.pattern().unwrapKey().orElseThrow().location().getPath()).toList();
        assertEquals(java.util.List.of("cyan rhombus", "light_gray stripe_left", "gray stripe_middle", "light_gray border",
                "black stripe_center", "light_gray half_vertical_right", "light_gray circle", "black border"), got);
    }
}
