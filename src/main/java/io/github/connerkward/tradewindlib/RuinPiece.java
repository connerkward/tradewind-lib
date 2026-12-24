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
 *
 * <p>No beard (2026-12-17): its box is the WHOLE village, and the Beardifier turns any piece that is neither a pool element nor a
 * {@code PieceBeardifierModifier} into a rigid box with the structure's own terrain adaptation. A razed beard_thin village therefore had its whole
 * footprint dug flat down to the box's bottom: below sea level that became a straight-edged pond (a medium plains village:
 * a 46 x 28 pond 2 deep, its south and east shores exactly on the village box). The overlay only rewrites blocks the house pieces placed.
 */
public final class RuinPiece extends StructurePiece implements net.neoforged.neoforge.common.world.PieceBeardifierModifier {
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

    /** For a road mod (see {@link TownWallPiece#roadRing}): the ruin of an ordinary village only changes its houses, so nothing of it stands in a road's way (empty). Null in a canal town. */
    public int[] roadRing() { return looted ? new int[0] : null; }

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
        List<Ctx> cs = new ArrayList<>();
        for (BoundingBox b : houses) { Ctx c = raze(level, b, chunkBox); if (c != null) cs.add(c); }
        overlapped(level, sm, chunkBox, chunkPos, cs);
        pruneAll(level, cs, chunkBox);   // one connection test over every box, so two adjacent buildings cannot hold each other up
        for (Ctx c : cs) grow(level, c, chunkBox);
        for (int i = 0; i < bridges.size(); i++) bridge(level, bridges.get(i), i == 0, chunkBox);
    }

    // ---- villages underneath ---------------------------------------------------------------------------------------------

    /**
     * MM-103: a razed town hand-placed (/canaltowns place) into a chunk that already holds a village leaves that village's buildings
     * standing among the razed ones (the third-party village under river-town NW / E). Natural generation never gets here (the village set picks
     * one structure per cell), but the town must not look half razed: every piece of any village start in this chunk whose box meets this
     * piece's box is razed with the same rule as the town's own houses.
     */
    private void overlapped(WorldGenLevel level, StructureManager sm, BoundingBox chunkBox, ChunkPos chunkPos, List<Ctx> cs) {
        var reg = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        BoundingBox mine = getBoundingBox();
        for (var start : sm.startsForStructure(chunkPos, st -> reg.wrapAsHolder(st).is(net.minecraft.tags.StructureTags.VILLAGE))) {
            if (!start.isValid()) continue;
            for (StructurePiece p : start.getPieces()) {
                if (p instanceof AddonPiece || p instanceof TownWallPiece) continue;   // a wall's box is the whole village, and it breaks down by itself (MM-629)
                 // add-ons are ruins of themselves, or intact on purpose (their mod's flag): not razed a second time
                BoundingBox pb = p.getBoundingBox();
                if (pb.intersects(mine) && pb.intersects(chunkBox)) { Ctx c = raze(level, pb, chunkBox); if (c != null) cs.add(c); }
            }
        }
    }

    // ---- houses -----------------------------------------------------------------------------------------------------

    /** What {@link #raze} leaves for {@link #grow}: the box, the chunk part of it, each column's base, the timber each column lost. */
    private static final class Ctx {
        BoundingBox b; int x0, x1, z0, z1, dd, variant; RuinRules.Climate climate; int[] base; BlockState[] debris; RuinGrowth.Cells cells;
    }

    /** Raze one house box with the ruin model (per-column bases, damage per wall segment) and prop streets over hollows; the connection pass and overgrowth follow ({@link #pruneAll}, {@link #grow}). */
    private Ctx raze(WorldGenLevel level, BoundingBox b, BoundingBox cb) {
        // razed town: about 30% of the buildings also get charred touches (log stubs, ash, a fallen beam); Burnt-mod blocks only if that mod is loaded
        final int variant = (touched(b) || this.variant == RuinRules.BURNT) ? RuinRules.BURNT : RuinRules.RUINED;
        int x0 = Math.max(b.minX(), cb.minX()), x1 = Math.min(b.maxX(), cb.maxX());
        int z0 = Math.max(b.minZ(), cb.minZ()), z1 = Math.min(b.maxZ(), cb.maxZ());
        if (x0 > x1 || z0 > z1) return null;
        RuinRules.Climate climate = RuinGrowth.climate(level, new BlockPos((x0 + x1) / 2, b.minY(), (z0 + z1) / 2));
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinGrowth.Cells cells = new RuinGrowth.Cells() {
            public BlockState get(int x, int y, int z) { return level.getBlockState(m.set(x, y, z)); }
            public void set(int x, int y, int z, BlockState s) { level.setBlock(m.set(x, y, z), s, Block.UPDATE_CLIENTS); }
            public boolean writable(int x, int y, int z) { return cb.isInside(x, y, z) && b.isInside(x, y, z); }
            public boolean ground(int x, int y, int z) { return RuinGrowth.bearing(level.getBlockState(m.set(x, y, z))); }
            // the hillside a building is cut into is terrain, not building: razing it dug a pit the shape of the village boxes (gen7 "hole in earth")
            public boolean keep(int x, int y, int z) { return RuinGrowth.natural(level.getBlockState(m.set(x, y, z))); }
            // across the chunk edge, inside this house box: a neighbour chunk that already placed its half is read as it stands (and joins the connection test); one that has not continues the building
            public boolean beyond(int x, int y, int z) { return !cb.isInside(x, y, z) && b.isInside(x, y, z) && !placed(level, x, z); }
            public boolean fabric(int x, int y, int z) {
                BlockState st = level.getBlockState(m.set(x, y, z));
                if (st.isAir() || !st.getFluidState().isEmpty() || RuinGrowth.natural(st)) return false;
                return cb.isInside(x, y, z) ? y >= b.minY() && y <= b.maxY() : b.isInside(x, y, z) && placed(level, x, z);
            }
            public boolean fillable(int x, int y, int z) {
                if (!cb.isInside(x, y, z)) return false;
                BlockState s = level.getBlockState(m.set(x, y, z));
                return s.isAir() || !s.getFluidState().isEmpty();
            }
        };
        // 1. per column: the base is the column's own lowest building block (terraces and cut-in houses start at different heights); damage by the ruin model
        final int w = x1 - x0 + 1, dd = z1 - z0 + 1;
        int[] lowest = new int[w * dd];
        boolean[] sup = new boolean[w * dd];
        BlockState[] debris = new BlockState[w * dd];
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int ci = (x - x0) * dd + (z - z0);
            lowest[ci] = Integer.MIN_VALUE;
            for (int y = b.minY(); y <= b.maxY(); y++) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (s.isAir() || !s.getFluidState().isEmpty() || RuinGrowth.natural(s)) continue;
                lowest[ci] = y; sup[ci] = cells.ground(x, y - 1, z); break;
            }
        }
        int[] base = RuinRules.columnBases(w, dd, lowest, sup);
        final RuinRules.Outline outline = RuinRules.outline(seed, b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());   // from the whole box, so both sides of a chunk edge agree
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int ci = (x - x0) * dd + (z - z0);
            int bs = base[ci];
            if (bs == Integer.MIN_VALUE) continue;
            boolean cut = false;   // a load-bearing block of this column is gone: nothing above it stays (stone never hangs over removed timber)
            boolean belowStruct = true;   // the original cell below is load-bearing (a lintel has an open cell below it)
            for (int y = b.minY(); y <= b.maxY(); y++) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (s.isAir() || !s.getFluidState().isEmpty()) { belowStruct = false; continue; }
                if (RuinGrowth.natural(s)) { belowStruct = true; continue; }
                RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(s));
                boolean hanging = !belowStruct && y > bs;
                belowStruct = RuinRules.structural(f);
                boolean terrace = RuinRules.isStone(f) && retained(level, x, y, z);
                RuinRules.Act a = cut && !terrace ? RuinRules.Act.REMOVE : RuinRules.razeAct(seed, x, y, z, f, y - bs, variant, climate, terrace, hanging, outline, RuinBlocks.across(s, x, z));
                if (a == RuinRules.Act.REMOVE && RuinRules.structural(f)) cut = true;
                if (a == RuinRules.Act.KEEP) continue;
                BlockState n = RuinBlocks.apply(a, f, s);
                if (n.isAir() && debris[ci] == null && (f == RuinRules.Family.PLANKS || f == RuinRules.Family.WOOD_SLAB || f == RuinRules.Family.LOG)) debris[ci] = s;
                if (n != s) level.setBlock(m, n, Block.UPDATE_CLIENTS);
            }
        }
        // 2. streets over a hollow are propped; 3. whatever the building itself left hanging goes (connection to ground, not column-wise); 4. rubble and overgrowth
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int bs = base[(x - x0) * dd + (z - z0)];
            if (bs != Integer.MIN_VALUE) RuinGrowth.fill(cells, x, z, bs, b.maxY());
        }
        Ctx c = new Ctx();
        c.b = b; c.x0 = x0; c.x1 = x1; c.z0 = z0; c.z1 = z1; c.dd = dd; c.variant = variant; c.climate = climate; c.base = base; c.debris = debris; c.cells = cells;
        return c;
    }

    /**
     * The connection pass over the whole razed village in this chunk: fabric of every box (and of the already-placed halves in the neighbouring chunks, so a
     * fragment straddling a chunk edge is judged whole) that is not 26-connected to terrain, to something outside the boxes, or to the unplaced rest of a box
     * goes. One test over the union, not one per box: adjacent buildings cannot anchor each other.
     */
    private void pruneAll(WorldGenLevel level, List<Ctx> cs, BoundingBox cb) {
        if (cs.isEmpty()) return;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (Ctx c : cs) {
            minX = Math.min(minX, c.b.minX()); maxX = Math.max(maxX, c.b.maxX()); minZ = Math.min(minZ, c.b.minZ()); maxZ = Math.max(maxZ, c.b.maxZ());
            minY = Math.min(minY, c.b.minY()); maxY = Math.max(maxY, c.b.maxY());
        }
        final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinGrowth.Cells u = new RuinGrowth.Cells() {
            boolean inBoxes(int x, int y, int z) { for (Ctx c : cs) if (c.b.isInside(x, y, z)) return true; return false; }
            public BlockState get(int x, int y, int z) { return level.getBlockState(m.set(x, y, z)); }
            public void set(int x, int y, int z, BlockState st) { level.setBlock(m.set(x, y, z), st, Block.UPDATE_CLIENTS); }
            public boolean writable(int x, int y, int z) { return cb.isInside(x, y, z) && inBoxes(x, y, z); }
            public boolean ground(int x, int y, int z) { return RuinGrowth.bearing(level.getBlockState(m.set(x, y, z))); }
            public boolean keep(int x, int y, int z) { return RuinGrowth.natural(level.getBlockState(m.set(x, y, z))); }
            public boolean beyond(int x, int y, int z) { return !cb.isInside(x, y, z) && inBoxes(x, y, z) && !placed(level, x, z); }
            public boolean fabric(int x, int y, int z) {
                BlockState st = level.getBlockState(m.set(x, y, z));
                if (st.isAir() || !st.getFluidState().isEmpty() || RuinGrowth.natural(st) || !inBoxes(x, y, z)) return false;
                return cb.isInside(x, y, z) || placed(level, x, z);
            }
        };
        RuinGrowth.prune(u, Math.max(minX, cb.minX() - 16), minY, Math.max(minZ, cb.minZ() - 16), Math.min(maxX, cb.maxX() + 16), maxY, Math.min(maxZ, cb.maxZ() + 16));
    }

    /** Rubble and overgrowth over a razed box (after the connection pass), and the looted chests. */
    private void grow(WorldGenLevel level, Ctx c, BoundingBox cb) {
        for (int x = c.x0; x <= c.x1; x++) for (int z = c.z0; z <= c.z1; z++) {
            int ci = (x - c.x0) * c.dd + (z - c.z0);
            if (c.base[ci] != Integer.MIN_VALUE) RuinGrowth.column(c.cells, c.climate, c.variant, seed, x, z, c.base[ci], c.b.maxY(), c.debris[ci]);
        }
        if (looted) loot(level, c.b, cb);
    }

    /** Has the chunk holding column (x, z) finished its feature step (so its half of every structure is placed and final)? */
    private static boolean placed(WorldGenLevel level, int x, int z) {
        try { return level.getChunk(x >> 4, z >> 4).getPersistedStatus().isOrAfter(net.minecraft.world.level.chunk.status.ChunkStatus.FEATURES); }
        catch (RuntimeException e) { return false; }
    }

    /** A retaining wall: masonry with natural terrain beside it at its own height (a terrace cut into the hill). Never cut down by the raze. */
    private static boolean retained(WorldGenLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();   // its own cursor: the caller's still points at the block being razed
        return RuinGrowth.natural(level.getBlockState(m.set(x + 1, y, z))) || RuinGrowth.natural(level.getBlockState(m.set(x - 1, y, z)))
                || RuinGrowth.natural(level.getBlockState(m.set(x, y, z + 1))) || RuinGrowth.natural(level.getBlockState(m.set(x, y, z - 1)));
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

    @Override public BoundingBox getBeardifierBox() { return getBoundingBox(); }
    @Override public net.minecraft.world.level.levelgen.structure.TerrainAdjustment getTerrainAdjustment() { return net.minecraft.world.level.levelgen.structure.TerrainAdjustment.NONE; }
    @Override public int getGroundLevelDelta() { return 0; }
}
