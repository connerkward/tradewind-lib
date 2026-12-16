package io.github.connerkward.tradewindlib;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code tradewind_canal_villages:ruin}: razes a template (a ruined or burnt variant of any building, {@code tradewind_canal_villages:ruin} /
 * {@code tradewind_canal_villages:ruin_burnt}). It works on the whole processed block list ({@code finalizeProcessing}): per block
 * {@link RuinRules#razeAct} against the height above the template's lowest layer, then {@link RuinGrowth#column} per column
 * (support pass, biome overgrowth). Deterministic: a block's fate is a hash of its world position. Jigsaw and structure
 * void blocks pass through untouched. Not wired into any other mod's pools.
 */
public final class RuinProcessor extends StructureProcessor {
    public static final MapCodec<RuinProcessor> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.BOOL.optionalFieldOf("burnt", false).forGetter(p -> p.burnt),
            Codec.LONG.optionalFieldOf("salt", 0L).forGetter(p -> p.salt)).apply(i, RuinProcessor::new));
    public static final StructureProcessorType<RuinProcessor> TYPE = () -> CODEC;

    public final boolean burnt;
    public final long salt;

    RuinProcessor(boolean burnt, long salt) { this.burnt = burnt; this.salt = salt; }

    /** A ruin processor for code that builds an add-on template as a ruin of itself (no datapack processor list needed). */
    public static RuinProcessor of(boolean burnt, long salt) { return new RuinProcessor(burnt, salt); }

    private static boolean passThrough(BlockState s) { return s.is(Blocks.STRUCTURE_VOID) || s.is(Blocks.JIGSAW); }

    @Override
    public List<StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pos,
                                                       List<StructureBlockInfo> original, List<StructureBlockInfo> processed,
                                                       StructurePlaceSettings settings) {
        return raze(level, processed, burnt, salt, null, null);
    }

    /**
     * The raze pass over a plain block list: the template processor above, and the one procedural add-on pieces use to be ruins of themselves
     * (a drawbridge that places its blocks in code collects them and runs them through here, MM-D538).
     * @param baseY height of the "lowest layer" for the raze rule; null = the lowest block of the list
     * @param writable extra limit on where overgrowth and the support pass may write (a generation chunk's box); null = no limit
     */
    public static List<StructureBlockInfo> raze(ServerLevelAccessor level, List<StructureBlockInfo> processed, boolean burnt, long salt,
                                                Integer baseY, java.util.function.Predicate<BlockPos> writable) {
        long seed = 0x52756e31L ^ salt;
        int variant = burnt ? RuinRules.BURNT : RuinRules.RUINED;
        List<StructureBlockInfo> keep = new ArrayList<>();
        Map<Long, StructureBlockInfo> map = new LinkedHashMap<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (StructureBlockInfo i : processed) {
            BlockState s = i.state();
            if (passThrough(s)) { keep.add(i); continue; }
            if (s.isAir()) continue;
            BlockPos p = i.pos();
            // Create machinery of an add-on: bearings, sails and wheels are gone, the rest loses its block entity data (nothing assembles, nothing turns)
            CreateRuin.Fate cf = CreateRuin.fate(RuinBlocks.idOf(s), (salt ^ 0x43524154L), p.getX(), p.getY(), p.getZ());
            if (cf == CreateRuin.Fate.REMOVE) continue;
            if (cf == CreateRuin.Fate.INERT) i = new StructureBlockInfo(p, s, null);
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
            map.put(p.asLong(), i);
        }
        if (map.isEmpty()) return processed;
        final int fx0 = minX, fy0 = baseY != null ? baseY : minY, fz0 = minZ, fx1 = maxX, fy1 = maxY, fz1 = maxZ;
        RuinRules.Climate climate = RuinGrowth.climate(level, new BlockPos((minX + maxX) / 2, minY, (minZ + maxZ) / 2));
        // 1. per block: raze rule against the height above the lowest layer
        List<StructureBlockInfo> all = new ArrayList<>(map.values());
        for (StructureBlockInfo i : all) {
            BlockPos p = i.pos();
            RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(i.state()));
            RuinRules.Act a = RuinRules.razeAct(seed, p.getX(), p.getY(), p.getZ(), f, p.getY() - fy0, variant, climate);
            if (a == RuinRules.Act.KEEP) continue;
            BlockState n = RuinBlocks.apply(a, f, i.state());
            if (n.isAir()) map.remove(p.asLong());
            else if (n != i.state()) map.put(p.asLong(), new StructureBlockInfo(p, n, i.nbt()));
        }
        // 2. per column: support pass, overgrowth (cells outside the template's box are not written)
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinGrowth.Cells cells = new RuinGrowth.Cells() {
            public BlockState get(int x, int y, int z) { StructureBlockInfo i = map.get(m.set(x, y, z).asLong()); return i == null ? RuinGrowth.AIR : i.state(); }
            public void set(int x, int y, int z, BlockState s) {
                long k = m.set(x, y, z).asLong();
                if (s.isAir()) map.remove(k); else map.put(k, new StructureBlockInfo(new BlockPos(x, y, z), s, null));
            }
            public boolean writable(int x, int y, int z) { return (writable == null || writable.test(new BlockPos(x, y, z))) && x >= fx0 - 1 && x <= fx1 + 1 && z >= fz0 - 1 && z <= fz1 + 1 && y >= fy0 && y <= fy1 + 2; }
            public boolean ground(int x, int y, int z) {
                if (!level.hasChunk(x >> 4, z >> 4)) return true;
                return RuinGrowth.bearing(level.getBlockState(m.set(x, y, z)));
            }
        };
        java.util.Set<Long> cols = new java.util.LinkedHashSet<>();
        for (StructureBlockInfo i : all) cols.add(((long) i.pos().getX() << 32) ^ (i.pos().getZ() & 0xFFFFFFFFL));
        for (long c : cols) RuinGrowth.column(cells, climate, variant, seed, (int) (c >> 32), (int) c, fy0, fy1 + 2);
        List<StructureBlockInfo> out = new ArrayList<>(keep);
        out.addAll(map.values());
        return out;
    }

    @Override
    public StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureBlockInfo raw,
                                           StructureBlockInfo info, StructurePlaceSettings settings) {
        return info;
    }

    @Override protected StructureProcessorType<?> getType() { return TYPE; }
}
