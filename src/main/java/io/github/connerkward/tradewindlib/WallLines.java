package io.github.connerkward.tradewindlib;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Which columns of the ground a village's wall stands on (MM-336): a siege may break a wall and nothing beside it. A wall that came with its village, or a palisade
 * raised later, is read from the village's own pieces; one that {@link WallApi#build} put up is no piece of it, so its columns are written down here.
 */
final class WallLines extends SavedData {
    static final int PALISADE = 1, STONE = 2;

    private record Line(int kind, int[] box, LongOpenHashSet columns) {
        boolean around(int x, int z) { return x >= box[0] && z >= box[1] && x <= box[2] && z <= box[3]; }
    }

    private final List<Line> lines = new ArrayList<>();
    /** Columns of villages' own walls that were taken down since ({@link WallJoin}). */
    private final LongOpenHashSet gone = new LongOpenHashSet();
    private static final Map<TownWallPiece, LongOpenHashSet> PIECES = Collections.synchronizedMap(new WeakHashMap<>());

    static WallLines of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(WallLines::new, WallLines::load), "tradewind_wall_lines");
    }

    /** Written down when a wall is built; one standing on the same box before is forgotten. */
    void add(int kind, LongOpenHashSet columns) {
        if (columns.isEmpty()) return;
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long k : columns) { int x = x(k), z = z(k); b[0] = Math.min(b[0], x); b[1] = Math.min(b[1], z); b[2] = Math.max(b[2], x); b[3] = Math.max(b[3], z); }
        lines.removeIf(l -> l.kind == kind && java.util.Arrays.equals(l.box, b));
        gone.removeAll(columns);
        lines.add(new Line(kind, b, columns));
        setDirty();
    }

    /** The palisade on this ring is gone. */
    void forgetPalisade(int[] ring) {
        int cx = ring[0] + ring[2] / 2, cz = ring[1] + ring[3] / 2;
        if (lines.removeIf(l -> l.kind == PALISADE && l.around(cx, cz))) setDirty();
    }

    static void add(LongOpenHashSet to, int x, int z, int r) { for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) to.add(key(x + a, z + b)); }

    /** Every column of a built curtain: three blocks deep, its round towers; the openings and gatehouses are not wall. */
    static LongOpenHashSet columns(CurtainPlan p) {
        LongOpenHashSet out = new LongOpenHashSet();
        for (int i = 0; i < p.cells.size(); i++) if (!p.open[i]) for (int d = 0; d < 3; d++) { CurtainPlan.Cell c = p.cells.get(i); out.add(key(c.x() - c.nx() * d, c.z() - c.nz() * d)); }
        for (int t : p.towers) { int[] m = p.middle(t); add(out, m[0], m[1], t == p.watch ? CurtainPlan.STRONG : CurtainPlan.TOWER); }
        return out;
    }

    /** The same for a wall that is a piece of its village: the post lines (and what leans on them), or the thick stone ring. */
    static LongOpenHashSet columns(TownWallPiece w) {
        return PIECES.computeIfAbsent(w, k -> {
            if (w.curtain != null) return columns(w.curtain);
            LongOpenHashSet out = w.fort != null ? new LongOpenHashSet() : ring(w.site, w.cells, w.palisade ? 0 : 3);
            if (w.fort != null) for (FortPlan.Loop l : w.fort.loops) for (int i = 0; i < l.length(); i++) if (!l.gap[i]) add(out, l.x[i], l.z[i], 1);
            if (w.fort != null) for (int i = 0; i + 2 < w.cells.length; i += 3) if (w.cells[i + 2] == TownWallPiece.GATE) out.remove(key(w.site.x(w.cells[i], w.cells[i + 1]), w.site.z(w.cells[i], w.cells[i + 1])));
            return out;
        });
    }

    /** The columns of a ring of cells {u, v, kind}, {@code r} blocks to each side, without its gates. A canal town's wall lies turned or mirrored: only its site knows where a cell is. */
    static LongOpenHashSet ring(Site site, int[] cells, int r) {
        LongOpenHashSet out = new LongOpenHashSet();
        for (int i = 0; i + 2 < cells.length; i += 3) if (cells[i + 2] != TownWallPiece.GATE) add(out, site.x(cells[i], cells[i + 1]), site.z(cells[i], cells[i + 1]), r);
        for (int i = 0; i + 2 < cells.length; i += 3) if (cells[i + 2] == TownWallPiece.GATE) out.remove(key(site.x(cells[i], cells[i + 1]), site.z(cells[i], cells[i + 1])));
        return out;
    }

    private static TownWallPiece piece(StructureStart st) {
        if (st != null) for (StructurePiece p : st.getPieces()) if (p instanceof TownWallPiece w && !w.ruined) return w;
        return null;
    }

    /** 0 no wall of this village in the column, else {@link #PALISADE} or {@link #STONE}. */
    static int at(ServerLevel level, StructureStart village, int x, int z) {
        long k = key(x, z);
        for (Line l : of(level).lines) if (l.columns.contains(k)) return l.kind;
        TownWallPiece w = piece(village);
        return w != null && !of(level).gone.contains(k) && columns(w).contains(k) ? w.palisade ? PALISADE : STONE : 0;
    }

    /** Every column of this village's stone wall that stands; empty when it has none, or an old one that is no curtain. */
    LongOpenHashSet stone(StructureStart village, int cx, int cz) {
        for (Line l : lines) if (l.kind == STONE && l.around(cx, cz)) return new LongOpenHashSet(l.columns);
        TownWallPiece w = piece(village);
        LongOpenHashSet out = new LongOpenHashSet();
        if (w != null && !w.palisade && w.curtain != null) for (long k : columns(w)) if (!gone.contains(k)) out.add(k);
        return out;
    }

    /** These columns are wall no more. */
    void takeDown(LongOpenHashSet columns) {
        for (Line l : lines) l.columns.removeAll(columns);
        gone.addAll(columns);
        setDirty();
    }

    static int around(ServerLevel level, StructureStart village, int cx, int cz) {
        TownWallPiece w = piece(village);
        int kind = w == null ? 0 : w.palisade ? PALISADE : STONE;
        for (Line l : of(level).lines) if (l.around(cx, cz)) kind = Math.max(kind, l.kind);
        return kind;
    }

    static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    private static int x(long k) { return (int) (k >> 32); }
    private static int z(long k) { return (int) k; }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider access) {
        ListTag list = new ListTag();
        for (Line l : lines) { CompoundTag c = new CompoundTag(); c.putInt("kind", l.kind); c.putIntArray("box", l.box); c.putLongArray("columns", l.columns.toLongArray()); list.add(c); }
        tag.put("walls", list);
        if (!gone.isEmpty()) tag.putLongArray("gone", gone.toLongArray());
        return tag;
    }

    static WallLines load(CompoundTag tag, HolderLookup.Provider access) {
        WallLines w = new WallLines();
        for (Tag t : tag.getList("walls", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) t; w.lines.add(new Line(c.getInt("kind"), c.getIntArray("box"), new LongOpenHashSet(c.getLongArray("columns")))); }
        w.gone.addAll(new LongOpenHashSet(tag.getLongArray("gone")));
        return w;
    }
}
