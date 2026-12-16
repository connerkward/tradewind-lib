package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import java.util.ArrayList;
import java.util.List;

/**
 * The raze pass of a razed canal/river town (DECISIONS 2026-12-08). The last piece of the start, so in
 * every chunk it runs after the houses and bridges it works on (worldgen and /canaltowns place alike). It carries the
 * boxes of the village's house pieces and of the kit bridges, and per column rewrites what those pieces placed with
 * {@link RuinRules}: missing roofs, holes in walls, mossy/cracked stone, doors and lights gone, cobwebs, vines, moss
 * and (burnt) charring and ash. The first bridge stays whole so one crossing is walkable; the others lose a
 * stretch of deck. Streets, quays, piers and the silted canals are done by canal-towns' RuinCity inside the old-city piece. Shared by every village mod through Tradewind Lib (razed-village overlay, MM-D538).
 */
public final class RuinPiece extends StructurePiece {
    final int variant;
    final long seed;
    final int waterY;
    final List<BoundingBox> houses;
    final List<BoundingBox> bridges;
    /** Razed ordinary village: chests are swapped to the 'looted' table. */
    public boolean looted;

    /** Piece types: {@code tradewind_lib:ruin} (new razed villages) and canal-towns' legacy {@code tradewind_canal_villages:ruin} (saved worlds); both load as this class. */
    public RuinPiece(StructurePieceType type, int variant, long seed, int waterY, List<BoundingBox> houses, List<BoundingBox> bridges, BoundingBox all) {
        super(type, 0, all);
        this.variant = variant; this.seed = seed; this.waterY = waterY; this.houses = houses; this.bridges = bridges;
    }

    public RuinPiece(StructurePieceType type, CompoundTag t) {
        super(type, t);
        this.variant = t.getInt("variant"); this.seed = t.getLong("seed"); this.waterY = t.getInt("waterY");
        this.houses = boxes(t.getList("houses", Tag.TAG_INT_ARRAY));
        this.bridges = boxes(t.getList("bridges", Tag.TAG_INT_ARRAY));
        this.looted = t.getBoolean("looted");
    }

    private static List<BoundingBox> boxes(ListTag l) {
        List<BoundingBox> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) { int[] a = l.getIntArray(i); out.add(new BoundingBox(a[0], a[1], a[2], a[3], a[4], a[5])); }
        return out;
    }
    private static ListTag tag(List<BoundingBox> boxes) {
        ListTag l = new ListTag();
        for (BoundingBox b : boxes) l.add(new IntArrayTag(new int[]{b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()}));
        return l;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putInt("variant", variant); t.putLong("seed", seed); t.putInt("waterY", waterY);
        t.put("houses", tag(houses)); t.put("bridges", tag(bridges)); t.putBoolean("looted", looted);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        for (BoundingBox b : houses) house(level, b, chunkBox);
        overlapped(level, sm, chunkBox, chunkPos);
        for (int i = 0; i < bridges.size(); i++) bridge(level, bridges.get(i), i == 0, chunkBox);
    }

    // ---- villages underneath ---------------------------------------------------------------------------------------------

    /**
     * MM-103: a razed town hand-placed (/canaltowns place) into a chunk that already holds a village leaves that village's buildings
     * standing among the razed ones (the third-party village under river-town NW / E). Natural generation never gets here (the village set picks
     * one structure per cell), but the town must not look half razed: every piece of any village start in this chunk whose box meets this
     * piece's box is razed with the same rule as the town's own houses.
     */
    private void overlapped(WorldGenLevel level, StructureManager sm, BoundingBox chunkBox, ChunkPos chunkPos) {
        var reg = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        BoundingBox mine = getBoundingBox();
        for (var start : sm.startsForStructure(chunkPos, st -> reg.wrapAsHolder(st).is(net.minecraft.tags.StructureTags.VILLAGE))) {
            if (!start.isValid()) continue;
            for (StructurePiece p : start.getPieces()) {
                if (p instanceof AddonPiece) continue;   // add-ons are ruins of themselves, or intact on purpose (their mod's flag): not razed a second time
                BoundingBox pb = p.getBoundingBox();
                if (pb.intersects(mine) && pb.intersects(chunkBox)) house(level, pb, chunkBox);
            }
        }
    }

    // ---- houses -----------------------------------------------------------------------------------------------------

    /** Raze one house box: stone down to its foundation and stubs (burnt: plus charred log stubs), nothing floating, biome overgrowth. */
    private void house(WorldGenLevel level, BoundingBox b, BoundingBox cb) {
        // razed town: about 30% of the buildings also get charred touches (log stubs, ash, a fallen beam); Burnt-mod blocks only if that mod is loaded
        final int variant = (touched(b) || this.variant == RuinRules.BURNT) ? RuinRules.BURNT : RuinRules.RUINED;
        int x0 = Math.max(b.minX(), cb.minX()), x1 = Math.min(b.maxX(), cb.maxX());
        int z0 = Math.max(b.minZ(), cb.minZ()), z1 = Math.min(b.maxZ(), cb.maxZ());
        if (x0 > x1 || z0 > z1) return;
        RuinRules.Climate climate = RuinGrowth.climate(level, new BlockPos((x0 + x1) / 2, b.minY(), (z0 + z1) / 2));
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinGrowth.Cells cells = new RuinGrowth.Cells() {
            public BlockState get(int x, int y, int z) { return level.getBlockState(m.set(x, y, z)); }
            public void set(int x, int y, int z, BlockState s) { level.setBlock(m.set(x, y, z), s, Block.UPDATE_CLIENTS); }
            public boolean writable(int x, int y, int z) { return cb.isInside(x, y, z) && y >= b.minY() - 1; }
            public boolean ground(int x, int y, int z) { return RuinGrowth.bearing(level.getBlockState(m.set(x, y, z))); }
        };
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            for (int y = b.maxY(); y >= b.minY(); y--) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (s.isAir() || !s.getFluidState().isEmpty()) continue;
                RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(s));
                RuinRules.Act a = RuinRules.razeAct(seed, x, y, z, f, y - b.minY(), variant, climate);
                if (a == RuinRules.Act.KEEP) continue;
                BlockState n = RuinBlocks.apply(a, f, s);
                if (n != s) level.setBlock(m, n, Block.UPDATE_CLIENTS);
            }
            RuinGrowth.column(cells, climate, variant, seed, x, z, b.minY(), b.maxY());
        }
        if (looted) loot(level, b, cb);
    }

    static final net.minecraft.resources.ResourceLocation LOOTED = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tradewind_canal_villages", "chests/looted");

    /** Razed village: every loot container in the box already ransacked (a few scraps). */
    private void loot(WorldGenLevel level, BoundingBox b, BoundingBox cb) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int x0 = Math.max(b.minX(), cb.minX()), x1 = Math.min(b.maxX(), cb.maxX());
        int z0 = Math.max(b.minZ(), cb.minZ()), z1 = Math.min(b.maxZ(), cb.maxZ());
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = b.minY(); y <= b.maxY(); y++) {
            if (!(level.getBlockState(m.set(x, y, z)).getBlock() instanceof net.minecraft.world.level.block.BaseEntityBlock)) continue;
            if (level.getBlockEntity(m) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity c && c.getLootTable() != null)
                c.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, LOOTED), RuinRules.unit(seed, x, y, z, 77) > 0.5 ? 1L : 2L);
        }
    }

    /** Does this building / bridge get the charred touches? Same answer in every chunk. */
    private boolean touched(BoundingBox b) { return RuinRules.unit(seed, b.minX(), b.minY(), b.minZ(), 70) < RuinRules.TOUCH_SHARE; }

    // ---- bridges ----------------------------------------------------------------------------------------------------

    /**
     * Kit bridge (bridge_canal_7: flat deck, top at water + 3, parapet above). Every bridge loses part of its parapet; all but
     * the first lose the deck over the water in a clean gap of 2-3 blocks either side of the centre (so what is left stays
     * joined to its bank, and the piers stand as stubs to the water line); burnt bridges get fallen charred beams on the deck.
     */
    private void bridge(WorldGenLevel level, BoundingBox b, boolean whole, BoundingBox cb) {
        int x0 = Math.max(b.minX(), cb.minX()), x1 = Math.min(b.maxX(), cb.maxX());
        int z0 = Math.max(b.minZ(), cb.minZ()), z1 = Math.min(b.maxZ(), cb.maxZ());
        if (x0 > x1 || z0 > z1) return;
        boolean alongX = b.getXSpan() >= b.getZSpan();
        int centre = alongX ? (b.minX() + b.maxX()) / 2 : (b.minZ() + b.maxZ()) / 2;
        int gap = 2 + (RuinRules.unit(seed, b.minX(), b.minY(), b.minZ(), 12) < 0.5 ? 0 : 1);
        double parapetLoss = 0.45;
        final boolean touch = touched(b) || variant == RuinRules.BURNT;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinGrowth.Cells cells = new RuinGrowth.Cells() {
            public BlockState get(int x, int y, int z) { return level.getBlockState(m.set(x, y, z)); }
            public void set(int x, int y, int z, BlockState s) { level.setBlock(m.set(x, y, z), s, Block.UPDATE_CLIENTS); }
            public boolean writable(int x, int y, int z) { return cb.isInside(x, y, z) && b.isInside(x, y, z); }
            public boolean ground(int x, int y, int z) { return true; }
        };
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int off = Math.abs((alongX ? x : z) - centre);
            for (int y = b.minY(); y <= b.maxY(); y++) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (s.isAir() || !s.getFluidState().isEmpty()) continue;
                boolean parapet = y >= waterY + 4;
                if ((!whole && y >= waterY && off <= gap) || (parapet && RuinRules.unit(seed, x, y, z, 9) < parapetLoss)) {
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    continue;
                }
                RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(s));
                RuinRules.Act a = RuinRules.act(seed, x, y, z, f, 9, 0, 0, variant);
                if (a == RuinRules.Act.KEEP) continue;
                BlockState n = RuinBlocks.apply(a, f, s);
                if (n != s) level.setBlock(m, n, Block.UPDATE_CLIENTS);
            }
            if (touch && RuinRules.unit(seed, x, 0, z, 53) < 0.03) {
                int top = Integer.MIN_VALUE;
                for (int y = b.maxY(); y >= b.minY(); y--) { BlockState s = level.getBlockState(m.set(x, y, z)); if (!s.isAir() && s.getFluidState().isEmpty()) { top = y; break; } }
                if (top != Integer.MIN_VALUE && top <= waterY + 3) RuinGrowth.beam(cells, x, top, z, seed);
            }
        }
    }
}
