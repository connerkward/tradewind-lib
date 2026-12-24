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

    /** For a template that has a ruin's shape already (MM-640): nothing is taken away, its blocks only char, moss over and get overgrown. Not saved by a processor list. */
    static StructureProcessor weathering(long salt) {
        return new StructureProcessor() {
            @Override public List<StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pos, List<StructureBlockInfo> original,
                                                                         List<StructureBlockInfo> processed, StructurePlaceSettings settings) { return weather(level, processed, salt); }
            @Override protected StructureProcessorType<?> getType() { return TYPE; }
        };
    }

    static List<StructureBlockInfo> weather(ServerLevelAccessor level, List<StructureBlockInfo> blocks, long salt) {
        long seed = 0x52756e31L ^ salt;
        Map<Long, StructureBlockInfo> map = new LinkedHashMap<>();
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (StructureBlockInfo i : blocks) {
            BlockPos p = i.pos();
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        if (blocks.isEmpty()) return blocks;
        RuinRules.Climate climate = RuinGrowth.climate(level, new BlockPos((x0 + x1) / 2, y0, (z0 + z1) / 2));
        for (StructureBlockInfo i : blocks) {
            BlockPos p = i.pos();
            RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(i.state()));
            double r = RuinRules.unit(seed, p.getX(), p.getY(), p.getZ(), 4);
            RuinRules.Act a = RuinRules.isWood(f) ? (r < 0.55 ? RuinRules.Act.BURN : RuinRules.Act.KEEP)
                    : !RuinRules.isStone(f) || f == RuinRules.Family.MASONRY ? RuinRules.Act.KEEP
                    : f == RuinRules.Family.STONE_BRICKS && r < 0.2 ? RuinRules.Act.CRACKED : r < RuinRules.mossShare(climate) ? RuinRules.Act.MOSSY : RuinRules.Act.KEEP;
            BlockState n = a == RuinRules.Act.KEEP ? i.state() : RuinBlocks.apply(a, f, i.state());
            map.put(p.asLong(), n.isAir() || n == i.state() ? i : new StructureBlockInfo(p, n, i.nbt()));
        }
        final int fx0 = x0, fy0 = y0, fz0 = z0, fx1 = x1, fy1 = y1, fz1 = z1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinGrowth.Cells cells = new RuinGrowth.Cells() {
            public BlockState get(int x, int y, int z) { StructureBlockInfo i = map.get(m.set(x, y, z).asLong()); return i == null ? RuinGrowth.AIR : i.state(); }
            public void set(int x, int y, int z, BlockState s) { map.put(m.set(x, y, z).asLong(), new StructureBlockInfo(new BlockPos(x, y, z), s, null)); }
            public boolean writable(int x, int y, int z) { return x >= fx0 && x <= fx1 && z >= fz0 && z <= fz1 && y >= fy0 && y <= fy1; }
            public boolean ground(int x, int y, int z) { return false; }
        };
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (map.containsKey(m.set(x, y0, z).asLong())) RuinGrowth.column(cells, climate, RuinRules.RUINED, seed, x, z, y0, y1, null);
        return new ArrayList<>(map.values());
    }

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
        Map<BlockPos, StructureBlockInfo> machines = new LinkedHashMap<>();   // water wheels, windmill bearings and sails: left as wrecks, see RuinMachines
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (StructureBlockInfo i : processed) {
            BlockState s = i.state();
            if (passThrough(s)) { keep.add(i); continue; }
            if (s.isAir()) continue;
            BlockPos p = i.pos();
            // Create machinery of an add-on: bearings, sails and wheels are gone, the rest loses its block entity data (nothing assembles, nothing turns)
            CreateRuin.Fate cf = CreateRuin.fate(RuinBlocks.idOf(s), (salt ^ 0x43524154L), p.getX(), p.getY(), p.getZ());
            CreateRuin.Machine mc = CreateRuin.machine(RuinBlocks.idOf(s));
            if (mc != null) machines.put(p, i);
            if (cf == CreateRuin.Fate.REMOVE) continue;
            if (cf == CreateRuin.Fate.INERT) i = new StructureBlockInfo(p, s, null);
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
            map.put(p.asLong(), i);
        }
        if (map.isEmpty()) return processed;
        final int fx0 = minX, fy0 = baseY != null ? baseY : minY, fz0 = minZ, fx1 = maxX, fy1 = maxY, fz1 = maxZ;
        RuinRules.Climate climate = RuinGrowth.climate(level, new BlockPos((minX + maxX) / 2, minY, (minZ + maxZ) / 2));
        RuinRules.Outline mill = RuinMachines.outline(machines, fx0, fz0, fx1, fz1, fy1 - fy0 + 1);   // a windmill stands on the side that carries the sails
        final RuinRules.Outline outline = mill != null ? mill : RuinRules.outline(seed, fx0, fy0, fz0, fx1, fy1, fz1);
        // 1. per block: raze rule against the height above the column's own lowest block (the ruin model, RuinRules)
        List<StructureBlockInfo> all = new ArrayList<>(map.values());
        final int w = fx1 - fx0 + 1, dd = fz1 - fz0 + 1;
        int[] lowest = new int[w * dd];
        java.util.Arrays.fill(lowest, Integer.MIN_VALUE);
        for (StructureBlockInfo i : all) { int ci = (i.pos().getX() - fx0) * dd + (i.pos().getZ() - fz0); lowest[ci] = lowest[ci] == Integer.MIN_VALUE ? i.pos().getY() : Math.min(lowest[ci], i.pos().getY()); }
        boolean[] sup = new boolean[w * dd];
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int ci = 0; ci < sup.length; ci++) if (lowest[ci] != Integer.MIN_VALUE) {
            int gx = fx0 + ci / dd, gz = fz0 + ci % dd;
            sup[ci] = !level.hasChunk(gx >> 4, gz >> 4) || RuinGrowth.bearing(level.getBlockState(q.set(gx, lowest[ci] - 1, gz)));
        }
        int[] bases = RuinRules.columnBases(w, dd, lowest, sup);
        Map<Long, Integer> colBase = new java.util.HashMap<>();
        for (int ci = 0; ci < bases.length; ci++) if (bases[ci] != Integer.MIN_VALUE) colBase.put(((long) (fx0 + ci / dd) << 32) ^ ((fz0 + ci % dd) & 0xFFFFFFFFL), baseY != null ? baseY : bases[ci]);
        all.sort(java.util.Comparator.comparingInt((StructureBlockInfo i) -> i.pos().getX()).thenComparingInt(i -> i.pos().getZ()).thenComparingInt(i -> i.pos().getY()));
        long cutCol = Long.MIN_VALUE;   // column whose load-bearing block was removed: everything above it goes too
        long prevCol = Long.MIN_VALUE; int prevY = Integer.MIN_VALUE; boolean prevStruct = false;
        for (StructureBlockInfo i : all) {
            BlockPos p = i.pos();
            long ck = ((long) p.getX() << 32) ^ (p.getZ() & 0xFFFFFFFFL);
            RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(i.state()));
            int cb = colBase.get(ck);
            boolean hanging = p.getY() > cb && !(prevCol == ck && prevY == p.getY() - 1 && prevStruct);   // the cell below was open
            prevCol = ck; prevY = p.getY(); prevStruct = RuinRules.structural(f);
            RuinRules.Act a = cutCol == ck ? RuinRules.Act.REMOVE : RuinRules.razeAct(seed, p.getX(), p.getY(), p.getZ(), f, p.getY() - cb, variant, climate, false, hanging, outline, RuinBlocks.across(i.state(), p.getX(), p.getZ()));
            if (a == RuinRules.Act.REMOVE && RuinRules.structural(f)) cutCol = ck;
            if (a == RuinRules.Act.KEEP) continue;
            BlockState n = RuinBlocks.apply(a, f, i.state());
            if (n.isAir()) map.remove(p.asLong());
            else if (n != i.state()) map.put(p.asLong(), new StructureBlockInfo(p, n, i.nbt()));
        }
        final java.util.Set<Long> wheel = RuinMachines.wrecks(map, machines, seed);
        // 2. connection pass (what the template itself left hanging goes), 3. per column: overgrowth (cells outside the template's box are not written)
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinGrowth.Cells cells = new RuinGrowth.Cells() {
            public BlockState get(int x, int y, int z) { StructureBlockInfo i = map.get(m.set(x, y, z).asLong()); return i == null ? RuinGrowth.AIR : i.state(); }
            public void set(int x, int y, int z, BlockState s) {
                if (!s.isAir() && !wheel.isEmpty()) for (int h = 0; h <= 2; h++) if (wheel.contains(BlockPos.asLong(x, y - h, z))) return;   // no rubble on the wrecked wheel
                long k = m.set(x, y, z).asLong();
                if (s.isAir()) map.remove(k); else map.put(k, new StructureBlockInfo(new BlockPos(x, y, z), s, null));
            }
            public boolean writable(int x, int y, int z) { return (writable == null || writable.test(new BlockPos(x, y, z))) && x >= fx0 - 1 && x <= fx1 + 1 && z >= fz0 - 1 && z <= fz1 + 1 && y >= fy0 && y <= fy1 + 2; }
            public boolean ground(int x, int y, int z) {
                if (!level.hasChunk(x >> 4, z >> 4)) return true;
                return RuinGrowth.bearing(level.getBlockState(m.set(x, y, z)));
            }
            public boolean fabric(int x, int y, int z) { return map.containsKey(m.set(x, y, z).asLong()) && (writable == null || writable.test(new BlockPos(x, y, z))); }
            public boolean beyond(int x, int y, int z) { return writable != null && !writable.test(new BlockPos(x, y, z)); }   // outside the chunk being generated: judged with its own chunk
            public boolean anchor(int x, int y, int z) { return beyond(x, y, z) || (!map.containsKey(m.set(x, y, z).asLong()) && ground(x, y, z)); }
        };
        RuinGrowth.prune(cells, fx0, fy0, fz0, fx1, fy1 + 2, fz1);
        java.util.Set<Long> cols = new java.util.LinkedHashSet<>();
        for (StructureBlockInfo i : all) cols.add(((long) i.pos().getX() << 32) ^ (i.pos().getZ() & 0xFFFFFFFFL));
        for (long c : cols) RuinGrowth.column(cells, climate, variant, seed, (int) (c >> 32), (int) c, colBase.get(c), fy1 + 2, null);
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
