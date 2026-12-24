package io.github.connerkward.tradewindlib;

import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Wind-animated flag for generated structures (MM-344, MM-D593). The pack's only flag that streams
 * with the wind is Create Atmospherics' {@code aeronauticswinds:flag} (a block entity holding a banner
 * design, drawn client-side as simulated cloth). Soft dependency: no compile link, and when the mod is
 * absent nothing is placed (never a wool block or plain banner stand-in).
 */
public final class WindFlags {
    public static final ResourceLocation FLAG_ID = ResourceLocation.fromNamespaceAndPath("aeronauticswinds", "flag");
    /** Layer cap of the flag's block entity (FlagBlockEntity.MAX_LAYERS). */
    public static final int MAX_LAYERS = 16;

    private WindFlags() {}

    /** The flag block, or empty when Create Atmospherics is not loaded. */
    public static Optional<Block> block() {
        return BuiltInRegistries.BLOCK.getOptional(FLAG_ID);
    }

    /** Unfurled, unpowered state; properties the block lacks are ignored. */
    public static BlockState openState(Block b) {
        BlockState s = b.defaultBlockState();
        for (String name : new String[] {"furled", "powered"}) {
            Property<?> p = b.getStateDefinition().getProperty(name);
            if (p instanceof BooleanProperty bp) s = s.setValue(bp, false);
        }
        return s;
    }

    /** Block-entity data the flag reads: {@code Base} as dye name, optional {@code Patterns}. */
    public static CompoundTag data(DyeColor base, BannerPatternLayers patterns, RegistryOps<net.minecraft.nbt.Tag> ops) {
        CompoundTag t = new CompoundTag();
        t.putString("Base", (base == null ? DyeColor.WHITE : base).getSerializedName());
        if (patterns != null && !patterns.equals(BannerPatternLayers.EMPTY)) {
            BannerPatternLayers cut = patterns.layers().size() > MAX_LAYERS
                    ? new BannerPatternLayers(patterns.layers().subList(0, MAX_LAYERS)) : patterns;
            BannerPatternLayers.CODEC.encodeStart(ops, cut).result().ifPresent(tag -> t.put("Patterns", tag));
        }
        return t;
    }

    /**
     * The flag draws a banner design lying on its side: the banner's top edge is at the mast and its right edge is the flag's upper edge.
     * These are the patterns to swap so that a left-right symmetric design (the raiders' face) stands upright on the flag, seen from
     * either side (MM-361). A pattern not listed keeps its own shape.
     */
    static final Map<ResourceKey<BannerPattern>, ResourceKey<BannerPattern>> UPRIGHT = Map.of(
            BannerPatterns.HALF_HORIZONTAL, BannerPatterns.HALF_VERTICAL_MIRROR,
            BannerPatterns.HALF_HORIZONTAL_MIRROR, BannerPatterns.HALF_VERTICAL,
            BannerPatterns.STRIPE_TOP, BannerPatterns.STRIPE_RIGHT,
            BannerPatterns.STRIPE_BOTTOM, BannerPatterns.STRIPE_LEFT,
            BannerPatterns.STRIPE_CENTER, BannerPatterns.STRIPE_MIDDLE,
            BannerPatterns.STRIPE_MIDDLE, BannerPatterns.STRIPE_CENTER);

    /** The design with its patterns swapped by {@link #UPRIGHT}, so it reads upright on the flag. */
    public static BannerPatternLayers upright(BannerPatternLayers design, HolderGetter<BannerPattern> patterns) {
        BannerPatternLayers.Builder b = new BannerPatternLayers.Builder();
        for (BannerPatternLayers.Layer l : design.layers()) {
            ResourceKey<BannerPattern> to = l.pattern().unwrapKey().map(UPRIGHT::get).orElse(null);
            b.add(to == null ? l.pattern() : patterns.getOrThrow(to), l.color());
        }
        return b.build();
    }

    /** Places one flag. Returns false and changes nothing when the mod is absent. */
    public static boolean place(WorldGenLevel level, BlockPos pos, DyeColor base, BannerPatternLayers patterns) {
        Optional<Block> b = block();
        if (b.isEmpty()) return false;
        level.setBlock(pos, openState(b.get()), 2);
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null) {
            var prov = level.registryAccess();
            CompoundTag t = data(base, patterns, prov.createSerializationContext(NbtOps.INSTANCE));
            t.putString("id", net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).toString());
            be.loadWithComponents(t, prov);
            be.setChanged();
        }
        return true;
    }
}
