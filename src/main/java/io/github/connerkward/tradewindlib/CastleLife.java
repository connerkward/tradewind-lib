package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * The guards and the chest of a castle that generates whole (MM-645). Runs once for every chunk the castle lies in and only sets what stands in that chunk.
 * Guard Villagers is a soft dependency: found by its entity id, no guards without it.
 */
final class CastleLife {
    static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath("tradewind", "chests/village_castle"));
    /** On every guard of a castle. */
    static final String TAG = "tradewind_castle_guard";
    private static final ResourceLocation GUARD = ResourceLocation.fromNamespaceAndPath("guardvillagers", "guard");

    static void settle(WorldGenLevel level, BoundingBox cb, CastlePlan.Node n, int top) {
        if (WallConfig.CASTLE_CHEST.get()) {
            int[] c = CastleBuild.chest(n);
            if (in(cb, c)) {
                BlockPos p = new BlockPos(c[0], c[1], c[2]);
                level.setBlock(p, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, CastleBuild.chestFacing(n)), Block.UPDATE_CLIENTS);
                RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), p, LOOT);
            }
        }
        int want = WallConfig.CASTLE_GUARDS.get();
        EntityType<?> type = want == 0 ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(GUARD).orElse(null);
        if (type == null) return;
        int[][] at = CastleBuild.guards(n, top);
        for (int i = 0; i < Math.min(want, at.length); i++) {
            if (!in(cb, at[i])) continue;
            BlockPos p = new BlockPos(at[i][0], at[i][1], at[i][2]);
            if (!(type.create(level.getLevel()) instanceof Mob guard)) return;
            guard.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            guard.finalizeSpawn(level, level.getCurrentDifficultyAt(p), MobSpawnType.STRUCTURE, null);      // its gear comes from the mod's own loot table
            guard.setPersistenceRequired();
            guard.addTag(TAG);
            level.addFreshEntityWithPassengers(guard);
        }
    }

    private static boolean in(BoundingBox cb, int[] p) { return p[0] >= cb.minX() && p[0] <= cb.maxX() && p[2] >= cb.minZ() && p[2] <= cb.maxZ(); }

    private CastleLife() {}
}
