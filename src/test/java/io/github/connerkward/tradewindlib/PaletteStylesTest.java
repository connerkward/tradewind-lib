package io.github.connerkward.tradewindlib;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The style of a village's building set, and that the woods callers set an axis or a half on are what they expect (MM-341). */
class PaletteStylesTest {
    @BeforeAll
    static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void aVillageSetHasItsOwnStyle() {
        String[][] sets = {{"minecraft:village/plains/", "plains"}, {"minecraft:village/desert/", "desert"}, {"minecraft:village/savanna/", "savanna"},
                {"minecraft:village/snowy/", "snowy"}, {"minecraft:village/taiga/", "taiga"}, {"ctov:village/swamp_fortified/", "ctov_swamp"},
                {"ctov:village/desert_oasis/", "ctov_desert"}, {"ctov:village/plains_fortified/", "ctov_plains_fortified"},
                {"ctov:village/plains/", "ctov_plains"}, {"tradewind_epic:village/savanna/", "epic_savanna"}};
        for (String[] s : sets) assertEquals(s[1], Palettes.poolStyle(s[0], null), s[0]);
        assertNull(Palettes.poolStyle("othermod:towns/harbour/", null));
        assertEquals("plains", Palettes.poolStyle(null, "plains"));
        assertEquals("ctov_taiga", Palettes.styleId("ctov:small/village_taiga", "plains"), "structure rules unchanged");
    }

    @Test
    void theOldCityWoodsAreTheOnesItHadByHand() {
        Block[][] want = {{Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_LOG, Blocks.JUNGLE_FENCE},
                {Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_LOG, Blocks.ACACIA_FENCE},
                {Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_FENCE},
                {Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_FENCE},
                {Blocks.OAK_PLANKS, Blocks.OAK_STAIRS, Blocks.OAK_LOG, Blocks.OAK_FENCE}};
        String[] styles = {"desert", "savanna", "taiga", "snowy", "plains"}, roles = {"planks", "stairs", "log", "fence"};
        for (int i = 0; i < styles.length; i++) for (int k = 0; k < roles.length; k++)
            assertEquals(want[i][k], Palettes.block(styles[i], roles[k], Blocks.AIR), styles[i] + " " + roles[k]);
    }

    @Test
    void everyStylesWoodsHaveTheShapeOfTheirRole() throws Exception {
        java.nio.file.Path dir = java.nio.file.Path.of(Palettes.class.getResource("/tradewind/palettes/_index.json").toURI()).getParent();
        int n = 0;
        try (var files = java.nio.file.Files.list(dir)) {
            for (java.nio.file.Path f : files.toList()) {
                String style = f.getFileName().toString().replace(".json", "");
                if (style.startsWith("_") || !java.nio.file.Files.readString(f).contains("\"roles\"")) continue;
                n++;
                assertTrue(Palettes.block(style, "log", Blocks.AIR) instanceof RotatedPillarBlock, style + " log");
                assertTrue(Palettes.block(style, "slab", Blocks.AIR) instanceof SlabBlock, style + " slab");
                assertTrue(Palettes.block(style, "fence", Blocks.AIR) instanceof FenceBlock, style + " fence");
                assertTrue(Palettes.block(style, "planks", Blocks.AIR).defaultBlockState().isSolid(), style + " planks");
            }
        }
        assertTrue(n >= 20, "styles checked: " + n);
    }
}
