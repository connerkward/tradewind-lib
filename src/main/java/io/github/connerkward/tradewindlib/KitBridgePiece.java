package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;

/**
 * One tools/canal-city/kit bridge template (vanilla blocks only, walk-gated: no rise over half a block). Contract
 * (kit/README.md): local +x crosses the water, {@code anchor} = (cx, 1, cz) is the crossing centre at water level,
 * local y 1 = the water surface. bridge_canal_7: 9 x 6 x 7, span 7, anchor (4, 1, 3), flat deck 5 wide between the parapets (a Trotting Wagons wagon needs 4), 2 air over the water (deck top at water + 3).
 */
public final class KitBridgePiece extends TemplateStructurePiece implements PieceBeardifierModifier {
    /** The piece type registered by canal-towns as tradewind_canal_villages:kit_bridge (the id in saves). */
    public static volatile java.util.function.Supplier<net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType> KIT_BRIDGE = () -> { throw new IllegalStateException("kit_bridge piece type not registered"); };

    public static final BlockPos ANCHOR_CANAL_7 = new BlockPos(4, 1, 3);

    public static KitBridgePiece create(StructureTemplateManager mgr, String id, BlockPos crossingAtWater, Direction across) {
        Rotation rot = switch (across) {
            case EAST -> Rotation.NONE; case SOUTH -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180; default -> Rotation.COUNTERCLOCKWISE_90;
        };
        StructurePlaceSettings s = settings(rot);
        BlockPos rel = StructureTemplate.calculateRelativePosition(s, ANCHOR_CANAL_7);
        BlockPos origin = crossingAtWater.subtract(rel);
        return new KitBridgePiece(mgr, ResourceLocation.fromNamespaceAndPath(TradewindLib.CANAL_NAMESPACE, id), origin, rot);
    }

    private KitBridgePiece(StructureTemplateManager mgr, ResourceLocation id, BlockPos origin, Rotation rot) {
        super(KIT_BRIDGE.get(), 0, mgr, id, id.toString(), settings(rot), origin);
    }

    public KitBridgePiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(KIT_BRIDGE.get(), tag, ctx.structureTemplateManager(),
                id -> settings(Rotation.valueOf(tag.getString("Rot"))));
    }

    private static StructurePlaceSettings settings(Rotation rot) {
        return new StructurePlaceSettings().setRotation(rot).addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super.addAdditionalSaveData(ctx, tag);
        tag.putString("Rot", this.placeSettings.getRotation().name());
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox box) {}

    @Override public BoundingBox getBeardifierBox() { return getBoundingBox(); }
    @Override public TerrainAdjustment getTerrainAdjustment() { return TerrainAdjustment.NONE; }
    @Override public int getGroundLevelDelta() { return 0; }
}
