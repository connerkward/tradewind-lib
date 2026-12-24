package io.github.connerkward.tradewindlib;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Minecraft side of {@link RuinRules}: an Act becomes a block state. Burnt blocks come from whichever mod is installed. */
public final class RuinBlocks {
    private RuinBlocks() {}

    private static final Map<String, Optional<Block>> CACHE = new ConcurrentHashMap<>();

    public static Optional<Block> block(String id) {
        return CACHE.computeIfAbsent(id, k -> {
            ResourceLocation rl = ResourceLocation.tryParse(k);
            return rl == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(rl);
        });
    }

    public static String idOf(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }

    /** First existing block of {@code ids}, carrying over every property both blocks share (axis, facing, half, shape...). */
    public static BlockState first(List<String> ids, BlockState from) {
        for (String id : ids) {
            Optional<Block> b = block(id);
            if (b.isEmpty()) continue;
            BlockState t = b.get().defaultBlockState();
            if (from != null) t = copyProps(from, t);
            return t;
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState copyProps(BlockState from, BlockState to) {
        for (Property<?> p : from.getProperties()) {
            Property<?> q = to.getBlock().getStateDefinition().getProperty(p.getName());
            if (q == null) continue;
            Optional v = q.getValue(((Property) p).getName(from.getValue(p)));
            if (v.isPresent()) to = to.setValue((Property) q, (Comparable) v.get());
        }
        return to;
    }

    /** The replacement for {@code s} under {@code act}; the same state when nothing applies. */
    public static BlockState apply(RuinRules.Act act, RuinRules.Family f, BlockState s) {
        switch (act) {
            case REMOVE: return s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : s.getFluidState().createLegacyBlock();
            case MOSSY: case CRACKED: {
                String id = idOf(s), ns = id.substring(0, id.indexOf(':')), path = id.substring(id.indexOf(':') + 1);
                if (!ns.equals("minecraft")) return s;
                String to = act == RuinRules.Act.MOSSY ? RuinRules.mossyOf(path) : RuinRules.crackedOf(path);
                if (to == null) return s;
                BlockState t = first(List.of("minecraft:" + to), s);
                return t == null ? s : t;
            }
            case BURN: {
                BlockState t = first(RuinRules.burntCandidates(f), s);
                return t == null ? s : t;
            }
            default: return s;
        }
    }

    /** Coordinate along the ridge of a roof stair (rafters are every third row of them); {@code Integer.MIN_VALUE} for a block that is no stair. */
    static int across(BlockState s, int x, int z) {
        if (!(s.getBlock() instanceof net.minecraft.world.level.block.StairBlock)) return Integer.MIN_VALUE;
        return s.getValue(net.minecraft.world.level.block.StairBlock.FACING).getAxis() == net.minecraft.core.Direction.Axis.X ? z : x;
    }

    /** Ash on a floor: soot from Immersive Weathering when installed, else grey carpet. */
    public static BlockState ash() { BlockState t = first(RuinRules.ASH_CARPET, null); return t == null ? Blocks.AIR.defaultBlockState() : t; }

    /** Which mod supplied the burnt wood (for the log line). */
    public static String burntSource() {
        if (block("burnt:burnt_planks").isPresent()) return "burnt";
        if (block("immersive_weathering:charred_planks").isPresent()) return "immersive_weathering";
        return "vanilla";
    }
}
