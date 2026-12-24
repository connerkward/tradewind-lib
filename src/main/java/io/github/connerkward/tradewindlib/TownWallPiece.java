package io.github.connerkward.tradewindlib;






import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import java.util.ArrayList;
import java.util.List;

/**
 * The fortified bridge town's walls (DrawbridgePiece {@code fort}; DECISIONS 2026-12-08 23:55): a plain crenellated stone wall
 * round one bank's platform on its land sides, a lower crenellated wall along the quay edge, square towers at the four corners,
 * and an open gate (lintel over a 3-high passage) wherever a street or the bank path leaves the town. The bridge itself carries
 * the bridgehead gatehouses. Not the offline wall planner's layout: one simple wall, on purpose. Since 0.2.17 its height and stone follow
 * the context style rules ({@link StyleRules}): height above the ground = the town's median house height clamped to the size tier's
 * [hMin, hMax], corner towers towerUp above the wall top, stone from the village palette with the climate's moss. Pieces saved before
 * that (no "look" tag) keep the old fixed wall.
 */
public final class TownWallPiece extends StructurePiece {
    public static final int WALL = 0, GATE = 1, QUAY = 2, TOWER = 3;

    public final Site site;
    public final String palette;
    public final int[] cells;
    /** MM-D628: a closed ring (a village wall: four sides, front wall and all) instead of the canal town's open quay ring. */
    public final boolean closed;
    /** MM-D628: a one-thick wooden palisade (log posts, fence cap; gates are plain openings, MM-D625) instead of the walkable stone wall. */
    public final boolean palisade;        // (u, v, type) triples
    /** Passage floor y per cell (same index as the triple), planned at generation; only GATE cells use it. Empty on pieces saved before 0.2.26: the gate floor is then read from the ground when placed. */
    int[] floors = new int[0];
    final boolean legacy;
    final boolean walkable;   // 0.2.26: 3-thick walkable wall (WallLayout); pieces saved before keep the thin wall
    final WallLayout lay;
    int[] wallTop, gateFloor, gh;
    /** Ring cells left out because the wall would stand in water there, and the towers that finish it on the shore (MM-619). Village walls only: a canal town's platform is built over water. */
    private boolean[] gap;
    private List<Integer> shore = List.of();
    /** The round palisade with its towers, walkway and fort (MM-620); null for every other wall. */
    final FortPlan fort;
    /** The climbing wall of a village on a steep hillside, the same as a grown town's ({@link Curtain}, MM-522); null for every other wall. */
    final CurtainPlan curtain;
    /** Castles and great towers in a stone village wall (MM-635). */
    final List<CastlePlan.Node> castles;
    /** The village's structure id: its gatehouses are of the wood its houses are built of. Empty on a wall without any. */
    String village = "";
    private boolean[] held;
    private int[] castleTop;
    /** Of {@link #castles}, those that are built. */
    private List<CastlePlan.Node> strong = List.of();
    /** Ground by the noise where a gatehouse reaches into a neighbour chunk. */
    private final java.util.Map<Long, Integer> far = new java.util.concurrent.ConcurrentHashMap<>();
    private FortBuild.Wood wood;
    public int height;               // wall top above the ground (set from the median house height once the town's houses stand)
    final int hMin, hMax, towerUp;
    final double moss, cracked, mossyShare, band;
    /** The wall of a razed village (MM-629): built as planned, then broken down by {@link WallRuin}. */
    boolean ruined;
    TownWallPiece ruin() { ruined = true; return this; }

    TownWallPiece(StructurePieceType type, Site site, String palette, int[] cells, StyleRules.Look l, java.util.function.BiPredicate<Integer, Integer> innerOk, boolean closed, boolean palisade) {
        this(type, site, palette, cells, l, innerOk, closed, palisade, List.of());
    }

    TownWallPiece(StructurePieceType type, Site site, String palette, int[] cells, StyleRules.Look l, java.util.function.BiPredicate<Integer, Integer> innerOk, boolean closed, boolean palisade, List<CastlePlan.Node> castles) {
        super(type, 0, palisade ? box(site, cells, false) : box(site, cells, true));
        this.castles = castles;
        if (!castles.isEmpty()) boundingBox = new BoundingBox(boundingBox.minX(), boundingBox.minY(), boundingBox.minZ(), boundingBox.maxX(), boundingBox.maxY() + 24, boundingBox.maxZ());
        this.site = site; this.palette = palette; this.cells = cells; this.legacy = false; this.walkable = true; this.closed = closed; this.palisade = palisade; this.fort = null; this.curtain = null;
        this.lay = new WallLayout(cells, closed); this.lay.plan(Math.max(2, Math.min(3, l.towerUp())), innerOk);
        this.hMin = l.wallHMin(); this.hMax = l.wallHMax(); this.height = l.wallHeight() > 0 ? l.wallHeight() : l.wallHMin(); this.towerUp = Math.max(2, l.towerUp());
        this.moss = l.moss(); this.cracked = l.cracked(); this.mossyShare = l.mossyShare(); this.band = l.mossBand();
    }

    /** A round palisade (MM-620). {@code palette} is the village's structure id: the wood follows it. */
    TownWallPiece(StructurePieceType type, FortPlan fort, String palette) {
        super(type, 0, box(fort));
        int[] b = fort.box();
        FortPlan.Loop l = fort.loops.get(0);
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        for (int i = 0; i < l.length(); i++) { x0 = Math.min(x0, l.x[i]); z0 = Math.min(z0, l.z[i]); }
        this.site = new Site(true, 1, x0, z0, (boundingBox.minY() + boundingBox.maxY()) / 2, 0, false);
        this.cells = new int[l.length() * 3];
        for (int i = 0; i < l.length(); i++) {
            FortPlan.Node n = l.node[i] < 0 ? null : fort.nodes.get(l.node[i]);
            boolean gate = n != null && n.kind() == FortPlan.GATE && Math.abs((l.x[i] - n.x()) * n.nz() + (l.z[i] - n.z()) * n.nx()) <= FortPlan.OPEN;
            cells[3 * i] = l.x[i] - x0; cells[3 * i + 1] = l.z[i] - z0; cells[3 * i + 2] = gate ? GATE : WALL;
        }
        this.fort = fort; this.curtain = null; this.palette = palette; this.legacy = false; this.walkable = false; this.closed = true; this.palisade = true; this.lay = null; this.castles = List.of();
        this.hMin = this.hMax = this.towerUp = 0; this.moss = this.cracked = this.mossyShare = this.band = 0;
    }

    /** A climbing wall round a hillside village (MM-522). {@code village} is its structure id. */
    TownWallPiece(StructurePieceType type, CurtainPlan p, String village, String palette, StyleRules.Look l) {
        super(type, 0, box(p, TownGate.look(Curtain.Mat.of(village))));
        int low = Integer.MAX_VALUE;
        for (int i = 0; i < p.ground.length; i++) if (!p.open[i]) low = Math.min(low, p.ground[i]);
        this.site = new Site(true, 1, p.box[0], p.box[1], low - 1, 0, false);
        this.cells = new int[p.cells.size() * 3];
        this.floors = new int[cells.length];
        for (int i = 0; i < p.cells.size(); i++) { cells[3 * i] = p.cells.get(i).x() - p.box[0]; cells[3 * i + 1] = p.cells.get(i).z() - p.box[1]; cells[3 * i + 2] = WALL; }
        for (CurtainPlan.Gate g : p.gates) for (int k = -1; k <= 1; k++) { int i = Math.floorMod(g.at() + k, p.cells.size()); cells[3 * i + 2] = GATE; floors[3 * i] = p.ground[g.at()]; }
        this.fort = null; this.curtain = p; this.village = village; this.palette = palette; this.legacy = false; this.walkable = false; this.closed = true; this.palisade = false; this.lay = null; this.castles = List.of();
        this.hMin = l.wallHMin(); this.hMax = l.wallHMax(); this.height = l.wallHMin(); this.towerUp = Math.max(2, l.towerUp());
        this.moss = l.moss(); this.cracked = l.cracked(); this.mossyShare = l.mossyShare(); this.band = l.mossBand();
    }

    /** The masonry fits in this square: then the piece is cut to it, and at most the far end of a gate's road, laid over the open ground, stays as the land was. */
    boolean fitTo(int x0, int z0, int x1, int z1) {
        int[] b = {curtain.box[0] - 6, curtain.box[1] - 6, curtain.box[2] + 6, curtain.box[3] + 6};
        if (b[0] < x0 || b[1] < z0 || b[2] > x1 || b[3] > z1) return false;
        BoundingBox o = boundingBox;
        boundingBox = new BoundingBox(Math.max(o.minX(), x0), o.minY(), Math.max(o.minZ(), z0), Math.min(o.maxX(), x1), o.maxY(), Math.min(o.maxZ(), z1));
        return true;
    }

    private static BoundingBox box(CurtainPlan p, int look) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int i = 0; i < p.ground.length; i++) if (!p.open[i]) { lo = Math.min(lo, p.ground[i]); hi = Math.max(hi, p.top[i]); }
        int[] b = {p.box[0] - 6, p.box[1] - 6, p.box[2] + 6, p.box[3] + 6};
        for (CurtainPlan.Gate g : p.gates) {
            CurtainPlan.Cell c = p.cells.get(g.at());
            int[] r = TownGate.reach(c.x() - c.nx(), c.z() - c.nz(), c.nx(), c.nz(), look, 0);
            b[0] = Math.min(b[0], r[0]); b[1] = Math.min(b[1], r[1]); b[2] = Math.max(b[2], r[2]); b[3] = Math.max(b[3], r[3]);
        }
        return new BoundingBox(b[0], lo - 30, b[1], b[2], hi + 30, b[3]);
    }

    /** What of the ground this wall really takes, in boxes: along the ring, its towers and castles, not the village inside it (MM-640). */
    List<BoundingBox> takes() {
        List<BoundingBox> out = new ArrayList<>();
        BoundingBox b = boundingBox;
        if (!site.alongX || site.vSign != 1) return List.of(b);   // a canal town's
        int r = palisade ? 3 : 5;
        if (fort != null) {
            for (FortPlan.Loop l : fort.loops) for (int i = 0; i < l.length(); i++) if (i % 3 == 0) out.add(new BoundingBox(l.x[i] - 4, b.minY(), l.z[i] - 4, l.x[i] + 4, b.maxY(), l.z[i] + 4));
            for (FortPlan.Node n : fort.nodes) out.add(new BoundingBox(n.x() - 7, b.minY(), n.z() - 7, n.x() + 7, b.maxY(), n.z() + 7));
            return out;
        }
        for (int i = 0; i + 2 < cells.length; i += 9) {
            if (curtain != null && curtain.open[i / 3]) continue;
            int x = site.ox + cells[i], z = site.oz + cells[i + 1];
            out.add(new BoundingBox(x - r, b.minY(), z - r, x + r, b.maxY(), z + r));
        }
        for (int x = b.minX(); x <= b.maxX() && !castles.isEmpty(); x += 3) for (int z = b.minZ(); z <= b.maxZ(); z += 3)
            for (CastlePlan.Node n : castles) if (n.kind() != CastlePlan.GATE && n.holds(x, z, 4)) { out.add(new BoundingBox(x - 2, b.minY(), z - 2, x + 2, b.maxY(), z + 2)); break; }
        for (CastlePlan.Node n : castles) if (n.kind() == CastlePlan.GATE && !ruined) {
            int[] g = TownGate.footprint(n.x(), n.z(), n.nx(), n.nz(), n.way()[0], n.way()[1]);
            out.add(new BoundingBox(g[0], b.minY(), g[1], g[2], b.maxY(), g[3]));
        }
        if (curtain != null) for (CurtainPlan.Gate g : curtain.gates) if (g.house()) {
            CurtainPlan.Cell c = curtain.cells.get(g.at());
            int[] f = TownGate.footprint(c.x() - c.nx(), c.z() - c.nz(), c.nx(), c.nz(), TownGate.look(Curtain.Mat.of(village)), 0);
            out.add(new BoundingBox(f[0], b.minY(), f[1], f[2], b.maxY(), f[3]));
        }
        return out;
    }

    private static BoundingBox box(FortPlan f) {
        int[] b = f.box();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (FortPlan.Loop l : f.loops) for (int i = 0; i < l.length(); i++) if (!l.gap[i]) { lo = Math.min(lo, l.g[i]); hi = Math.max(hi, Math.max(l.g[i], l.h2[i] / 2)); }
        for (FortPlan.Node n : f.nodes) hi = Math.max(hi, n.floor() + 12);
        return new BoundingBox(b[0], lo - 24, b[1], b[2], hi + 12, b[3]);
    }

    /** The wall height from the town's median house height (blocks above the ground), clamped to the tier. */
    public void median(double h) { if (!Double.isNaN(h)) height = Math.max(hMin, Math.min(hMax, (int) Math.floor(h + 0.5))); }

    public TownWallPiece(StructurePieceType type, StructurePieceSerializationContext ctx, CompoundTag t) {
        super(type, t);
        this.closed = t.getBoolean("closed"); this.palisade = t.getBoolean("palisade");
        this.site = new Site(t.getBoolean("alongX"), t.getInt("vSign"), t.getInt("ox"), t.getInt("oz"), t.getInt("waterY"),
                t.getInt("riverWidth"), t.getBoolean("coastal"));
        this.palette = t.getString("palette");
        this.cells = t.getIntArray("cells");
        this.floors = t.getIntArray("floors");
        this.legacy = !t.contains("look");
        this.walkable = t.getBoolean("walkable");
        this.ruined = t.getBoolean("ruined");
        this.fort = t.contains("fort") ? FortPlan.load(t.getIntArray("fort")) : null;
        this.curtain = t.contains("curtain") ? CurtainPlan.load(t.getIntArray("curtain")) : null;
        this.castles = CastlePlan.load(t.getIntArray("castles"));
        this.village = t.getString("village");
        if (walkable) {
            this.lay = new WallLayout(cells, closed);
            int[] f = t.getIntArray("flights");
            for (int i = 0; i + 3 < f.length; i += 4) lay.flights.add(new int[]{f[i], f[i + 1], f[i + 2], f[i + 3]});
        } else this.lay = null;
        CompoundTag l = t.getCompound("look");
        this.height = l.getInt("h"); this.hMin = l.getInt("hMin"); this.hMax = l.getInt("hMax"); this.towerUp = l.getInt("towerUp");
        this.moss = l.getDouble("moss"); this.cracked = l.getDouble("cracked"); this.mossyShare = l.getDouble("mossyShare"); this.band = l.getDouble("band");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putBoolean("alongX", site.alongX); t.putInt("vSign", site.vSign); t.putInt("ox", site.ox); t.putInt("oz", site.oz);
        t.putInt("waterY", site.waterY); t.putInt("riverWidth", site.riverWidth); t.putBoolean("coastal", site.coastal);
        t.putString("palette", palette);
        if (fort != null) t.putIntArray("fort", fort.save());
        if (curtain != null) t.putIntArray("curtain", curtain.save());
        if (!castles.isEmpty()) t.putIntArray("castles", CastlePlan.save(castles));
        if (!village.isEmpty()) t.putString("village", village);
        t.putIntArray("cells", cells);
        if (ruined) t.putBoolean("ruined", true);
        if (floors.length > 0) t.putIntArray("floors", floors);
        t.putBoolean("walkable", walkable);
        t.putBoolean("closed", closed); t.putBoolean("palisade", palisade);
        if (walkable) {
            int[] f = new int[lay.flights.size() * 4];
            for (int i = 0; i < lay.flights.size(); i++) System.arraycopy(lay.flights.get(i), 0, f, i * 4, 4);
            t.putIntArray("flights", f);
        }
        if (!legacy) {
            CompoundTag l = new CompoundTag();
            l.putInt("h", height); l.putInt("hMin", hMin); l.putInt("hMax", hMax); l.putInt("towerUp", towerUp);
            l.putDouble("moss", moss); l.putDouble("cracked", cracked); l.putDouble("mossyShare", mossyShare); l.putDouble("band", band);
            t.put("look", l);
        }
    }

    /**
     * The line of a village's wall for a road mod (Caravan Roads reads it by name, MM-615): {@code {minX, minZ, maxX, maxZ, thickness}}, the thickness
     * counted outward. The piece's own box is no use for that: it covers the whole village and the earth bank outside. Null for a canal town's open wall.
     */
    public int[] roadRing() {
        if (!closed) return null;
        int u = 0, v = 0;
        for (int i = 0; i + 2 < cells.length; i += 3) { u = Math.max(u, cells[i]); v = Math.max(v, cells[i + 1]); }
        return new int[]{site.ox, site.oz, site.ox + u, site.oz + v, palisade ? 1 : 3};
    }

    /** The gates it was built with, their middles in the middle of the wall. None in a ruin: those are bare openings. */
    List<WallRoads.Gate> gatehouses() {
        List<WallRoads.Gate> out = new ArrayList<>();
        if (ruined) return out;
        for (CastlePlan.Node n : castles) if (n.kind() == CastlePlan.GATE) out.add(new WallRoads.Gate(n.x(), n.z(), n.nx(), n.nz(), n.way()[0], n.way()[1]));
        if (curtain != null) for (CurtainPlan.Gate g : curtain.gates) {
            CurtainPlan.Cell c = curtain.cells.get(g.at());
            out.add(new WallRoads.Gate(c.x() - c.nx(), c.z() - c.nz(), c.nx(), c.nz(), g.house() ? TownGate.look(Curtain.Mat.of(village)) : -1, 0));
        }
        return out;
    }

    /**
     * The same as {@link #roadRing}, for a wall that bends along water (MM-619): {@code {minX, minZ, maxX, maxZ}} of the wall itself for every straight side, one after
     * the other. Null for a canal town's open wall.
     */
    public int[] roadLines() {
        if (fort != null) {                                    // a round line in short stretches
            List<int[]> out = new ArrayList<>();
            for (FortPlan.Loop l : fort.loops) for (int i = 0; i < l.length(); i += 4) {
                int[] b = null;
                for (int j = i; j < Math.min(i + 5, l.length()); j++) if (!l.gap[j]) b = b == null ? new int[]{l.x[j], l.z[j], l.x[j], l.z[j]} : new int[]{Math.min(b[0], l.x[j]), Math.min(b[1], l.z[j]), Math.max(b[2], l.x[j]), Math.max(b[3], l.z[j])};
                if (b != null) out.add(b);
            }
            return out.stream().flatMapToInt(java.util.Arrays::stream).toArray();
        }
        if (curtain != null) {                                 // every straight stretch of standing wall, three thick
            List<int[]> out = new ArrayList<>();
            for (int[] s : curtain.sides()) for (int i = s[0], end = s[0] + s[1]; i < end; i++) {
                if (curtain.open[i]) continue;
                int j = i;
                while (j + 1 < end && !curtain.open[j + 1]) j++;
                CurtainPlan.Cell a = curtain.cells.get(i), b = curtain.cells.get(j);
                int x = a.nx() * 2, z = a.nz() * 2;
                out.add(new int[]{Math.min(Math.min(a.x(), b.x()), a.x() - x), Math.min(Math.min(a.z(), b.z()), a.z() - z), Math.max(Math.max(a.x(), b.x()), a.x() - x), Math.max(Math.max(a.z(), b.z()), a.z() - z)});
                i = j;
            }
            for (WallRoads.Gate g : gatehouses()) if (g.style() >= 0) out.addAll(List.of(TownGate.flanks(g.x(), g.z(), g.nx(), g.nz(), g.style(), g.e())));
            return out.stream().flatMapToInt(java.util.Arrays::stream).toArray();
        }
        if (!closed || lay == null) return null;
        int t = palisade ? 0 : 2, k = 0;
        List<int[]> sides = lay.sides(), short4 = new ArrayList<>();
        for (int[] s : lay.slants()) for (int i = 0; i < s[1]; i += 8) {               // aslant: short boxes along it
            int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int j = i; j <= Math.min(i + 8, s[1] - 1); j++) { int c = (s[0] + j) % lay.n; for (int d = 0; d <= t; d += 2) {
                int x = site.ox + lay.u[c] + lay.du[c] * d, z = site.oz + lay.v[c] + lay.dv[c] * d;
                b[0] = Math.min(b[0], x); b[1] = Math.min(b[1], z); b[2] = Math.max(b[2], x); b[3] = Math.max(b[3], z); } }
            short4.add(b);
        }
        List<CastlePlan.Node> strong = castles.stream().filter(n -> n.kind() != CastlePlan.GATE).toList();   // a gatehouse is part of its side
        for (WallRoads.Gate g : gatehouses()) short4.addAll(List.of(TownGate.flanks(g.x(), g.z(), g.nx(), g.nz(), g.style(), g.e())));   // whose towers stand out in front of it
        int[] out = new int[(sides.size() + short4.size() + 4 * strong.size()) * 4];
        for (int[] b : short4) for (int q : b) out[k++] = q;
        for (int[] s : sides) {
            int a = s[0] - s[2] * t, b = s[1] - s[3] * t, c = s[0] + s[2] * (s[4] + t), d = s[1] + s[3] * (s[4] + t), e = s[5] * t, f = s[6] * t;   // a little past both corners, as thick as the wall
            out[k++] = site.ox + Math.min(Math.min(a, c), Math.min(a, c) + e); out[k++] = site.oz + Math.min(Math.min(b, d), Math.min(b, d) + f);
            out[k++] = site.ox + Math.max(Math.max(a, c), Math.max(a, c) + e); out[k++] = site.oz + Math.max(Math.max(b, d), Math.max(b, d) + f);
        }
        for (CastlePlan.Node n : strong) {                     // their own walls, one box a side
            int r = n.half() + 1;
            for (int[] q : new int[][]{{-r, -r, r, -r + 3}, {-r, r - 3, r, r}, {-r, -r, -r + 3, r}, {r - 3, -r, r, r}}) { out[k++] = n.x() + q[0]; out[k++] = n.z() + q[1]; out[k++] = n.x() + q[2]; out[k++] = n.z() + q[3]; }
        }
        return out;
    }

    private static BoundingBox box(Site s, int[] c, boolean walkable) {
        int w = s.waterY, r = walkable ? 32 : 1;   // walkable: the outer earth plinth reaches up to 28 blocks out
        BoundingBox b = null;
        for (int i = 0; i + 2 < c.length; i += 3) {
            BoundingBox one = BoundingBox.fromCorners(s.pos(c[i] - r, w - 24, c[i + 1] - r), s.pos(c[i] + r, w + 30, c[i + 1] + r));
            if (b == null) b = one; else b.encapsulate(one);
        }
        return b == null ? BoundingBox.fromCorners(s.pos(0, w, 0), s.pos(0, w, 0)) : b;
    }

    /** The wall round a plan's platform (its LOT/STREET/MARKET/CANAL extent from the quay row to vEnd), gates where streets leave. */
    public static TownWallPiece of(StructurePieceType type, Site site, Plan p, String palette, StyleRules.Look look, net.minecraft.world.level.levelgen.structure.Structure.GenerationContext ctx) {
        int[] c = WallRing.ringCells(p);
        int mw = WallRing.mainGateWidth(c, p.vEnd + 1);
        if (mw > 0 && mw < WagonGate.MAIN_W) TradewindLib.LOGGER.warn("[walls] main gate {} wide, a wagon needs {} (MM-D497)", mw, WagonGate.MAIN_W);
        TownWallPiece w = new TownWallPiece(type, site, palette, c, look, (a, b) -> { byte t = p.get(a, b); return t == Plan.LOT || t == Plan.STREET || t == Plan.MARKET; }, false, false);
        w.planFloors(ctx);
        return w;
    }

    /**
     * Plans each gate's passage floor from the noise terrain at generation (so the road planner can read it, see {@link TownRoads}):
     * the ground clamped to {@code waterY + 1 .. waterY + 4}, one value per gate run (the middle cell's) so the passage is level.
     * postProcess uses this floor instead of reading the ground again.
     */
    void planFloors(net.minecraft.world.level.levelgen.structure.Structure.GenerationContext ctx) {
        planFloors((x, z) -> Site.probe(ctx, x, z).top());
    }

    /** As {@link #planFloors(net.minecraft.world.level.levelgen.structure.Structure.GenerationContext)}, with the ground top y read from {@code topAt(x, z)} (a village wall has no generation context). */
    void planFloors(java.util.function.IntBinaryOperator topAt) {
        int w = site.waterY;
        int[] f = new int[cells.length / 3];
        int i = 0;
        while (i < f.length) {
            if (cells[3 * i + 2] != GATE) { i++; continue; }
            int j = i;
            while (j + 1 < f.length && cells[3 * (j + 1) + 2] == GATE
                    && Math.abs(cells[3 * (j + 1)] - cells[3 * j]) + Math.abs(cells[3 * (j + 1) + 1] - cells[3 * j + 1]) == 1) j++;
            int m = (i + j) / 2;
            int top = topAt.applyAsInt(site.x(cells[3 * m], cells[3 * m + 1]), site.z(cells[3 * m], cells[3 * m + 1]));
            int floor = Math.max(w + 1, Math.min(top, w + 4));
            for (int k = i; k <= j; k++) f[k] = floor;
            i = j + 1;
        }
        floors = new int[cells.length];
        for (int k = 0; k < f.length; k++) floors[3 * k] = f[k];
    }

    /** The planned passage floor of the gate cell at world (x, z), or -1 (no plan: piece from before 0.2.26, or not a gate cell). */
    public int gateFloorAt(int x, int z) {
        if (floors.length != cells.length) return -1;
        for (int i = 0; i + 2 < cells.length; i += 3) {
            if (cells[i + 2] == GATE && site.x(cells[i], cells[i + 1]) == x && site.z(cells[i], cells[i + 1]) == z) return floors[i];
        }
        return -1;
    }


    /** Plan cells the wall's access stairs rise from (gate and mid-wall flights): house placement must keep them free. */
    public List<int[]> accessCells() {
        List<int[]> out = new ArrayList<>();
        if (!walkable) return out;
        for (int[] f : lay.flights) {
            if (f[3] == WallLayout.TOWER_FLIGHT) continue;
            for (int k = 0; k < f[2]; k++) { int i = f[0] + f[1] * k; out.add(lay.inner(i)); }
        }
        // and the way down inside each gate (innerRamp)
        for (int i = 0; i < lay.n; i++) if (lay.type[i] == GATE && !lay.covered[i]) for (int s = 1; s <= 5; s++) out.add(new int[] {lay.u[i] - lay.du[i] * s, lay.v[i] - lay.dv[i] * s});
        return out;
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                            BoundingBox cb, ChunkPos chunkPos, BlockPos pivot) {
        if (fort != null) {
            FortSpot spot = new FortSpot(level, cb, false);
            if (!ruined) { FortBuild.build(fort, wood(), spot); return; }
            FortRuin r = new FortRuin(fort, spot, ruinSeed());
            FortBuild.build(fort, wood(), r);
            r.finish();
            return;
        }
        if (curtain != null) { climbing(level, gen, cb); if (ruined) breakDown(level, cb); return; }
        if (palisade) { palisade(level, cb); return; }
        if (walkable) { List<int[]> shells = walkable(level, gen, cb); if (ruined) breakDown(level, cb, shells); return; }
        int w = site.waterY;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i + 2 < cells.length; i += 3) {
            int u = cells[i], v = cells[i + 1], type = cells[i + 2];
            if (type == TOWER) {
                for (int du = -1; du <= 1; du++) for (int dv = -1; dv <= 1; dv++) {
                    int x = site.x(u + du, v + dv), z = site.z(u + du, v + dv);
                    if (!in(cb, x, z)) continue;   // other chunks build their part; reading outside cb throws mid-generation
                    int top = legacy ? Math.max(w + 8, surface(level, x, z) + 5) : Math.max(w + 3 + height + towerUp - 1, surface(level, x, z) + height + towerUp - 1);
                    column(level, cb, m, x, z, top);
                    if ((du != 0 || dv != 0) && Math.floorMod(du + dv, 2) == 0) put(level, cb, m.set(x, top + 1, z), stone(x, top + 1, z));
                    if (du == 0 && dv == 0) put(level, cb, m.set(x, top + 1, z), Blocks.LANTERN.defaultBlockState());
                }
                continue;
            }
            int x = site.x(u, v), z = site.z(u, v);
            if (!in(cb, x, z)) continue;
            int g = surface(level, x, z);
            switch (type) {
                case WALL -> {
                    int top = legacy ? Math.max(w + 5, g + 3) : Math.max(w + 2 + height - 1, g + height - 1);
                    column(level, cb, m, x, z, top);
                    if (Math.floorMod(u + v, 2) == 0) put(level, cb, m.set(x, top + 1, z), stone(x, top + 1, z));
                }
                case QUAY -> {
                    for (int y = w + 2; y <= w + 3; y++) put(level, cb, m.set(x, y, z), stone(x, y, z));
                    if (Math.floorMod(u, 2) == 0) put(level, cb, m.set(x, w + 4, z), stone(x, w + 4, z));
                }
                case GATE -> {
                    int floor = floors.length == cells.length && floors[i] > 0 ? floors[i] : Math.max(w + 1, Math.min(g, w + 4));
                    for (int y = floor + 1; y <= floor + 3; y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
                    int gTop = legacy ? floor + 5 : Math.max(floor + 4, floor + height - 1);
                    for (int y = floor + 4; y <= gTop; y++) put(level, cb, m.set(x, y, z), stone(x, y, z));
                    if (Math.floorMod(u + v, 2) == 0) put(level, cb, m.set(x, gTop + 1, z), stone(x, gTop + 1, z));
                }
                default -> {}
            }
        }
    }


    // ---- round palisade (MM-620) ----
    private FortBuild.Wood wood() { if (wood == null) wood = FortBuild.Wood.of(palette); return wood; }

    /** One chunk of the world as the builder sees it, or, for taking the wall down, every loaded one: then a block goes only where the wall's own stands. */
    private static final class FortSpot implements FortBuild.Out {
        private final WorldGenLevel level; private final BoundingBox cb; private final boolean undo;
        private final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        private final java.util.Map<Long, Integer> ground = new java.util.HashMap<>();
        int taken;
        /** In a town where people live: only air, plants and leaves give way, and what this wall itself put there. */
        private final java.util.Set<BlockPos> mine;
        /** Columns somebody built on: nothing of the wall goes there, not even under a roof. */
        private final java.util.Set<Long> built = new java.util.HashSet<>();
        private boolean taken(int x, int z) { ground(x, z); return built.contains(FortPlan.key(x, z)); }
        private final List<BlockPos> joins = new ArrayList<>();
        FortSpot(WorldGenLevel level, BoundingBox cb, boolean undo) { this(level, cb, undo, false); }
        FortSpot(WorldGenLevel level, BoundingBox cb, boolean undo, boolean lived) { this.level = level; this.cb = cb; this.undo = undo; this.mine = lived ? new java.util.HashSet<>() : null; }

        @Override public boolean in(int x, int z) { return undo || mine != null ? ((net.minecraft.server.level.ServerLevel) level).getChunkSource().getChunkNow(x >> 4, z >> 4) != null : TownWallPiece.in(cb, x, z); }
        /** Read once per column, before anything of the wall stands there. */
        @Override public int ground(int x, int z) { return ground.computeIfAbsent(FortPlan.key(x, z), k -> {
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
            if (undo || mine != null) y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            for (int q = 0; q < 48 && y > level.getMinBuildHeight(); q++, y--) { BlockState s = level.getBlockState(m.set(x, y, z)); if (earth(s) || !s.getFluidState().isEmpty()) break; if (mine != null && !free(s) && !s.is(net.minecraft.tags.BlockTags.LOGS)) built.add(k); }
            if (mine != null && !soil(level.getBlockState(m.set(x, y, z)))) built.add(k);
            return y;
        }); }
        private static boolean soil(BlockState s) { return natural(s) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.DIRT_PATH); }
        private static boolean earth(BlockState s) { return natural(s) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || WallRoads.road(s) || s.is(Blocks.BEDROCK); }
        private boolean free(BlockState s) { return s.isAir() || s.canBeReplaced() || s.is(net.minecraft.tags.BlockTags.LEAVES) || mine == null && s.is(net.minecraft.tags.BlockTags.LOGS) || s.getBlock() instanceof net.minecraft.world.level.block.BushBlock; }

        @Override public void put(int x, int y, int z, BlockState s) {
            int g = ground(x, z);
            boolean earth = s.is(Blocks.DIRT_PATH);
            if (undo) { if (!earth && y > g && level.getBlockState(m.set(x, y, z)).is(s.getBlock())) { level.setBlock(m, Blocks.AIR.defaultBlockState(), 2); taken++; } return; }
            if (y <= g && !earth || built.contains(FortPlan.key(x, z))) return;
            BlockState was = level.getBlockState(m.set(x, y, z));
            if (!was.getFluidState().isEmpty() || !earth && !own(was) && !free(was) || mine != null && earth && !soil(was) && !free(was)) return;
            if (mine != null) { BlockPos at = m.immutable(); mine.add(at); taken++; if (s.getBlock() instanceof net.minecraft.world.level.block.FenceBlock || s.getBlock() instanceof StairBlock) joins.add(at); level.setBlock(at, s, 2); return; }
            level.setBlock(m, s.getBlock() instanceof net.minecraft.world.level.block.FenceBlock || s.getBlock() instanceof net.minecraft.world.level.block.StairBlock ? shaped(s) : s, 2);
        }
        private boolean own(BlockState s) { return mine != null ? mine.contains(m) : s.is(net.minecraft.tags.BlockTags.PLANKS) || s.is(net.minecraft.tags.BlockTags.WOODEN_SLABS) || s.is(net.minecraft.tags.BlockTags.WOODEN_FENCES) || s.is(net.minecraft.tags.BlockTags.WOODEN_STAIRS) || s.is(Blocks.LADDER); }
        /** Fences join and stairs turn their corners once the chunk is finished. */
        private BlockState shaped(BlockState s) { level.getChunk(m).markPosForPostprocessing(m); return s; }

        @Override public void down(int x, int y, int z, BlockState s) {
            int g = ground(x, z);
            if (built.contains(FortPlan.key(x, z)) || g < y - 28 || !level.getBlockState(m.set(x, g, z)).getFluidState().isEmpty()) return;       // a hole or water: nothing to stand on
            boolean earth = s.is(Blocks.DIRT);
            if (earth) { if (!undo) for (int q = y; q > g; q--) if (mine == null || free(level.getBlockState(m.set(x, q, z)))) level.setBlock(m.set(x, q, z), s, 2); return; }
            for (int q = Math.max(y, g + (s.is(net.minecraft.tags.BlockTags.LOGS) && y > g - 6 ? 2 : 0)); q > g; q--) put(x, q, z, s);
        }

        @Override public void clear(int x, int y, int z) {
            if (undo || mine != null && taken(x, z)) return;
            BlockState was = level.getBlockState(m.set(x, y, z));
            if (!was.isAir() && was.getFluidState().isEmpty() && (free(was) || own(was) || (mine == null ? earth(was) : soil(was)))) level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
        }

        @Override public boolean road(int x, int z) { return WallRoads.road(level.getBlockState(m.set(x, ground(x, z), z))); }
    }

    /** Puts a round palisade up in a town that stands already; returns the blocks placed. */
    int raise(net.minecraft.server.level.ServerLevel level) {
        FortSpot s = new FortSpot(level, boundingBox, false, true);
        FortBuild.build(fort, wood(), s);
        for (BlockPos p : s.joins) level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), 2);      // fences join, stairs turn their corners
        return s.taken;
    }

    /** Takes a village palisade down where its chunks are loaded; returns the blocks taken. */
    int remove(net.minecraft.server.level.ServerLevel level) {
        if (fort != null) { FortSpot s = new FortSpot(level, boundingBox, true); FortBuild.build(fort, wood(), s); return s.taken; }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int n = 0;
        for (int i = 0; i + 2 < cells.length; i += 3) if (WallApi.removePost(level, m, site.x(cells[i], cells[i + 1]), site.z(cells[i], cells[i + 1]))) n++;
        return n;
    }

    // ---- the wall of a razed village (MM-629) ----
    private double[] shares;
    long ruinSeed() { return site.ox * 341873128712L ^ site.oz * 132897987541L ^ 629; }

    /** What is left of the wall at each place of its line: the rectangle's cells, or the walkable wall's own line. */
    private synchronized double[] shares() {
        if (shares == null) {
            int n = lay != null ? lay.n : cells.length / 3;
            boolean[] gate = new boolean[n];
            int[] way = curtain != null ? Curtain.ways(curtain) : null;
            for (int i = 0; i < n; i++) gate[i] = way != null ? way[i] != Integer.MIN_VALUE : (lay != null ? lay.type[i] : cells[3 * i + 2]) == GATE;
            shares = WallRuin.shares(ruinSeed(), n, closed, gate);
        }
        return shares;
    }

    /** One post in four is charred. */
    private BlockState charred(int x, int z, BlockState post) { return charred(ruinSeed(), x, z, post); }
    static BlockState charred(long seed, int x, int z, BlockState post) {
        return RuinRules.unit(seed, x, 629, z, 11) < 0.25 ? RuinBlocks.apply(RuinRules.Act.BURN, RuinRules.Family.LOG, post) : post;
    }

    /** Takes the stone wall that was just built down to what the raze left of it, column by column from the top (so nothing hangs), then moss, plants and rubble. */
    private void breakDown(WorldGenLevel level, BoundingBox cb, List<int[]> shells) {
        long seed = ruinSeed();
        double[] left = shares();
        int hc = hc(), P = site.waterY + 1;
        java.util.Map<Long, int[]> cols = new java.util.LinkedHashMap<>();        // x, z, lowest block of the wall that may go, its top as built, blocks kept
        java.util.List<int[]> foot = new ArrayList<>();
        for (int i = 0; i < lay.n; i++) {
            if (gap[i] || held[i] || lay.covered[i] || lay.type[i] == TOWER) continue;
            int u = lay.u[i], v = lay.v[i], du = lay.du[i], dv = lay.dv[i], T = wallTop[i];
            boolean gate = lay.type[i] == GATE;
            int low = gate ? gateFloor[i] + 1 : T - hc;
            for (int d = -1; d < lay.deep[i]; d++) {
                int x = site.x(u + du * d, v + dv * d), z = site.z(u + du * d, v + dv * d);
                if (d < 0 && (gate || flightAt(i) == null)) continue;             // inside the wall there is only its stairs
                if (in(cb, x, z)) cols.put(ChunkPos.asLong(x, z), new int[]{x, z, d < 0 ? P + 1 : low, T + 4, WallRuin.kept(seed, x, z, left[i], T + 2 - low)});
            }
            if (!gate && lay.deep[i] == 3 && left[i] < 0.3) for (int d : new int[]{-3, -2, 3, 4}) foot.add(new int[]{site.x(u + du * d, v + dv * d), site.z(u + du * d, v + dv * d)});
        }
        java.util.Set<Integer> towers = new java.util.LinkedHashSet<>(shore);
        for (int i = 0; i < lay.n; i++) if (lay.type[i] == TOWER && !gap[i] && !held[i]) towers.add(i);
        for (int t : towers) {
            int tu = Math.max(2, Math.min(3, towerUp)), top = wallTop[t] + tu, low = Math.max(wallTop[t] - hc, top + 1 - 10), cu = lay.u[t] + lay.du[t], cv = lay.v[t] + lay.dv[t];
            double share = WallRuin.tower(seed, site.x(cu, cv), site.z(cu, cv));
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                int x = site.x(cu + a, cv + b), z = site.z(cu + a, cv + b);
                if (in(cb, x, z)) cols.put(ChunkPos.asLong(x, z), new int[]{x, z, low, top + 2, WallRuin.kept(seed, x, z, share, top + 1 - low)});
            }
        }
        for (int[] c : shells) cols.put(ChunkPos.asLong(c[0], c[1]), c);
        takeDown(level, cb, cols, foot);
    }

    /** The same for a climbing wall (MM-637). */
    private void breakDown(WorldGenLevel level, BoundingBox cb) {
        double[] left = shares();
        java.util.Map<Long, int[]> cols = new java.util.LinkedHashMap<>();
        List<int[]> foot = new ArrayList<>();
        for (int[] c : Curtain.left(curtain, left, ruinSeed())) if (in(cb, c[0], c[1])) cols.put(ChunkPos.asLong(c[0], c[1]), c);
        for (int i = 0; i < left.length; i++) if (!curtain.open[i] && left[i] < 0.3) {
            CurtainPlan.Cell c = curtain.cells.get(i);
            for (int d : new int[]{-2, -1, 3, 4}) foot.add(new int[]{c.x() - c.nx() * d, c.z() - c.nz() * d});
        }
        takeDown(level, cb, cols, foot);
    }

    private void takeDown(WorldGenLevel level, BoundingBox cb, java.util.Map<Long, int[]> cols, List<int[]> foot) {
        if (cols.isEmpty() && foot.isEmpty()) return;
        long seed = ruinSeed();
        int P = site.waterY + 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        RuinRules.Climate climate = RuinGrowth.climate(level, new BlockPos((cb.minX() + cb.maxX()) / 2, P, (cb.minZ() + cb.maxZ()) / 2));
        for (int[] c : cols.values()) {
            for (int y = c[3]; y >= c[2]; y--) {
                BlockState s = level.getBlockState(m.set(c[0], y, c[1]));
                if (s.isAir() || !s.getFluidState().isEmpty()) continue;
                put(level, cb, m, y >= c[2] + c[4] ? Blocks.AIR.defaultBlockState() : aged(seed, climate, c[0], y, c[1], s));
            }
        }
        RuinGrowth.Cells cells = new RuinGrowth.Cells() {
            public BlockState get(int x, int y, int z) { return in(cb, x, z) ? level.getBlockState(m.set(x, y, z)) : Blocks.STONE.defaultBlockState(); }
            public void set(int x, int y, int z, BlockState s) { put(level, cb, m.set(x, y, z), s); }
            public boolean writable(int x, int y, int z) { return cb.isInside(x, y, z); }
            public boolean ground(int x, int y, int z) { return RuinGrowth.bearing(get(x, y, z)); }
        };
        for (int[] c : cols.values()) if (c[4] > 0) RuinGrowth.column(cells, climate, RuinRules.RUINED, seed, c[0], c[1], c[2], c[3], null);
        for (int[] f : foot) {                                                    // fallen stones at the foot of a breach
            int x = f[0], z = f[1];
            if (!in(cb, x, z) || cols.containsKey(ChunkPos.asLong(x, z)) || RuinRules.unit(seed, x, 629, z, 12) >= 0.3) continue;
            int y = surface(level, x, z);
            BlockState at = level.getBlockState(m.set(x, y, z));
            if (!at.getFluidState().isEmpty() || !natural(at) && !at.is(Blocks.GRASS_BLOCK) && !at.is(Blocks.PODZOL) || !level.getBlockState(m.set(x, y + 1, z)).canBeReplaced()
                    || !level.getBlockState(m).getFluidState().isEmpty()) continue;
            put(level, cb, m.set(x, y + 1, z), aged(seed, climate, x, y + 1, z, stone(x, y + 1, z)));
        }
    }

    private static BlockState aged(long seed, RuinRules.Climate climate, int x, int y, int z, BlockState s) {
        RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(s));
        if (!RuinRules.isStone(f)) return s;
        double r = RuinRules.unit(seed, x, y, z, 13);
        boolean brick = f == RuinRules.Family.STONE_BRICKS;
        return brick && r < 0.2 ? RuinBlocks.apply(RuinRules.Act.CRACKED, f, s) : (r - (brick ? 0.2 : 0)) < RuinRules.mossShare(climate) ? RuinBlocks.apply(RuinRules.Act.MOSSY, f, s) : s;
    }

    // ---- palisade (MM-D628) ----
    /**
     * The wooden palisade round a village: one block thick along the ring cells, three log posts and a fence cap (the same blocks and height as
     * Growing Villages' palisade, so both read as one). A gate cell is a plain opening (MM-D625); water, paths and anything that is not
     * natural ground or air are skipped, so the ring never floods or cuts a street.
     */
    private java.util.Set<Long> line;
    private synchronized boolean lineAt(int x, int z) {
        if (line == null) { line = new java.util.HashSet<>(); for (int i = 0; i + 2 < cells.length; i += 3) line.add(ChunkPos.asLong(site.x(cells[i], cells[i + 1]), site.z(cells[i], cells[i + 1]))); }
        return line.contains(ChunkPos.asLong(x, z));
    }

    private void palisade(WorldGenLevel level, BoundingBox cb) {
        Block log, fence;
        if (palette.contains("desert") || palette.contains("savanna") || palette.contains("mesa")) { log = Blocks.ACACIA_LOG; fence = Blocks.ACACIA_FENCE; }
        else if (palette.contains("taiga") || palette.contains("snow")) { log = Blocks.SPRUCE_LOG; fence = Blocks.SPRUCE_FENCE; }
        else { log = Blocks.OAK_LOG; fence = Blocks.OAK_FENCE; }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i + 2 < cells.length; i += 3) {
            int type = cells[i + 2];
            if (type != WALL && type != TOWER) continue;
            int x = site.x(cells[i], cells[i + 1]), z = site.z(cells[i], cells[i + 1]);
            if (!in(cb, x, z)) continue;
            int y = surface(level, x, z);
            BlockState under = level.getBlockState(m.set(x, y, z));
            if (!under.getFluidState().isEmpty() || under.is(Blocks.DIRT_PATH) || !(natural(under) || under.is(Blocks.GRASS_BLOCK) || under.is(Blocks.PODZOL))) continue;
            boolean free = true;
            for (int dy = 1; dy <= 4 && free; dy++) { BlockState b = level.getBlockState(m.set(x, y + dy, z)); if (!b.isAir() && !b.canBeReplaced() && !b.is(net.minecraft.tags.BlockTags.LEAVES)) free = false; }
            if (!free) continue;
            int tall = 4;                                          // beside a bank the posts below it rise, so the fence has no hole at the step
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                if (!in(cb, x + d[0], z + d[1]) || !lineAt(x + d[0], z + d[1])) continue;
                int up = surface(level, x + d[0], z + d[1]) - y;
                if (up > 2 && up <= 6) tall = Math.max(tall, up + 2);
            }
            if (ruined) {
                tall = WallRuin.kept(ruinSeed(), x, z, shares()[i / 3], tall);
                BlockState post = charred(x, z, log.defaultBlockState());
                for (int dy = 1; dy <= tall; dy++) put(level, cb, m.set(x, y + dy, z), post);
                continue;
            }
            for (int dy = 1; dy <= tall; dy++) if (dy <= 4 || level.getBlockState(m.set(x, y + dy, z)).canBeReplaced()) put(level, cb, m.set(x, y + dy, z), (dy == tall ? fence : log).defaultBlockState());
        }
    }

    // ---- walkable wall (0.2.26) ----
    static final int HC_MIN = 5, HC_MAX = 8, UP_MAX = 10, PLINTH = 26;

    private int hc() { return Math.max(HC_MIN, Math.min(HC_MAX, height)); }

    /** Natural ground y (top solid block, never below the water) from the noise, so every chunk of the piece gets the same answer. */
    private int natural(WorldGenLevel level, ChunkGenerator gen, int x, int z) {
        int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getLevel().getChunkSource().randomState()) - 1;
        return Math.max(site.waterY, y);
    }

    static boolean natural(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(net.minecraft.tags.BlockTags.SAND) || s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                || s.is(net.minecraft.tags.BlockTags.TERRACOTTA) || s.is(Blocks.GRAVEL) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CLAY) || s.is(Blocks.MUD) || s.is(Blocks.COARSE_DIRT)
                || s.is(Blocks.PACKED_ICE) || s.is(Blocks.MOSS_BLOCK);
    }

    /** Water at this column by the noise, so every chunk of the piece gets the same answer. */
    private boolean wet(WorldGenLevel level, ChunkGenerator gen, int x, int z) {
        var rs = level.getLevel().getChunkSource().randomState();
        return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, rs) > gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs);
    }

    private static boolean in(BoundingBox cb, int x, int z) { return x >= cb.minX() && x <= cb.maxX() && z >= cb.minZ() && z <= cb.maxZ(); }

    /** Wall-top y per ring cell and gate floors, from the terrain outside each cell; same in every chunk. */
    private synchronized void shape(WorldGenLevel level, ChunkGenerator gen) {
        if (wallTop != null) return;
        int w = site.waterY, P = w + 1, n = lay.n, hc = hc();
        int[] target = new int[n], lowest = new int[n], floor = new int[n];
        byte[] ty0 = new byte[n]; for (int i = 0; i < n; i++) ty0[i] = (byte) lay.type[i];
        gh = WallRing.clearHeights(ty0);
        for (int i = 0; i < n; i++) {
            int x = site.x(lay.u[i], lay.v[i]), z = site.z(lay.u[i], lay.v[i]);
            int ox = site.x(lay.u[i] + lay.du[i], lay.v[i] + lay.dv[i]) - x, oz = site.z(lay.u[i] + lay.du[i], lay.v[i] + lay.dv[i]) - z;
            int g3 = natural(level, gen, x + ox * 3, z + oz * 3);
            target[i] = Math.max(P + 5, Math.min(P + UP_MAX, Math.max(P, g3) + hc));
            int planned = -1;                                   // the gate floor planned at generation (planFloors): kept as the passage height
            if (lay.type[i] == GATE && floors.length == cells.length)
                for (int c = 0; c + 2 < cells.length; c += 3) if (cells[c] == lay.u[i] && cells[c + 1] == lay.v[i] && cells[c + 2] == GATE) { planned = floors[c]; break; }
            floor[i] = planned > 0 ? planned : Math.max(w + 1, Math.min(natural(level, gen, x, z), w + 4));
            lowest[i] = lay.type[i] == GATE ? floor[i] + gh[i] + 1 : P + 5;
        }
        gateFloor = floor;
        gap = new boolean[n];
        if (closed) {
            for (int i = 0; i < n; i++) for (int d = 0; d < lay.deep[i] && !gap[i]; d += 2)
                gap[i] = wet(level, gen, site.x(lay.u[i] + lay.du[i] * d, lay.v[i] + lay.dv[i] * d), site.z(lay.u[i] + lay.du[i] * d, lay.v[i] + lay.dv[i] * d));
            gap = lay.leftOut(gap);
            shore = lay.shoreTowers(gap);
        }
        int[] sm = new int[n];                                  // low-pass the terrain-following target (window 13): a few clean steps, no zigzag
        for (int i = 0; i < n; i++) {
            int sum = 0, c = 0;
            for (int k = i - 6; k <= i + 6; k++) {
                int j = lay.closed ? Math.floorMod(k, n) : k;
                if (j < 0 || j >= n) continue;
                sum += target[j]; c++;
            }
            sm[i] = (int) Math.round(sum / (double) c);
        }
        strong = castles.stream().filter(k -> k.kind() != CastlePlan.GATE || !ruined && dry(k)).toList();   // a razed village's gates are bare openings, and so is one the water reaches
        held = CastlePlan.held(lay, site.ox, site.oz, strong);
        castleTop = new int[strong.size()];
        shore = shore.stream().filter(i -> { for (CastlePlan.Node c : strong) if (c.holds(site.ox + lay.u[i], site.oz + lay.v[i], 4)) return false; return true; }).toList();
        wallTop = CastlePlan.heights(lay, site.ox, site.oz, sm, lowest, strong, castleTop);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int tv : wallTop) { lo = Math.min(lo, tv); hi = Math.max(hi, tv); }
        StringBuilder ty = new StringBuilder(), fl = new StringBuilder();
        for (int i = 0; i < n; i++) ty.append(held[i] ? 'K' : gap[i] ? '~' : lay.covered[i] ? 'c' : "WGQT".charAt(lay.type[i]));
        for (int[] f : lay.flights) fl.append(java.util.Arrays.toString(f));
        TradewindLib.LOGGER.info("[walls] wall ring {} flights {}", ty, fl);
        TradewindLib.LOGGER.info("[walls] walkable wall: {} ring cells, {} towers, {} flights, top y {}..{} (platform {})", n, lay.towers.size(), lay.flights.size(), lo, hi, P);
    }

    private List<int[]> walkable(WorldGenLevel level, ChunkGenerator gen, BoundingBox cb) {
        shape(level, gen);
        int w = site.waterY, P = w + 1, hc = hc();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < lay.n; i++) {
            int u = lay.u[i], v = lay.v[i], du = lay.du[i], dv = lay.dv[i], T = wallTop[i];
            if (gap[i] || held[i]) continue;
            if (lay.type[i] == TOWER) { tower(level, cb, m, i, hc); continue; }
            if (lay.covered[i]) continue;
            boolean gate = lay.type[i] == GATE;
            int fl = gateFloor[i], fb = T - hc;
            for (int d = 0; d < lay.deep[i]; d++) {
                int cu = u + du * d, cv = v + dv * d, x = site.x(cu, cv), z = site.z(cu, cv);
                if (!in(cb, x, z)) continue;
                int surf = surface(level, x, z);
                int low = gate ? fl : fb;
                for (int y = low; y <= T; y++) put(level, cb, m.set(x, y, z), stone(x, y, z));
                if (gate) for (int y = fl + 1; y <= fl + gh[i]; y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
                below(level, cb, m, x, z, low - 1);
                int top = Math.max(T + 3, surf + 1);
                for (int y = T + 1; y <= top; y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
                if (d == 2) { if (Math.floorMod(lay.slant[i] ? du == 0 ? u : v : u + v, 2) == 0) put(level, cb, m.set(x, T + 1, z), stone(x, T + 1, z)); }
            }
            // flights and one-block steps in the walk (depth 0 and 1)
            flightAndSteps(level, cb, m, i, P);
            if (gate) { ramp(level, cb, m, i); if (!closed) innerRamp(level, cb, m, i); }
            else if (lay.deep[i] == 3) plinth(level, cb, m, u + du * 2, v + dv * 2, du, dv, fb);
        }
        for (int t : shore) tower(level, cb, m, t, hc);
        List<int[]> shells = strong.isEmpty() ? List.of() : castles(level, gen, cb);
        // quay kerb: one block, every other cell, never a wall (the quay stays open to piers and landings)
        for (int i = 0; i + 2 < cells.length; i += 3) {
            if (cells[i + 2] != QUAY) continue;
            int x = site.x(cells[i], cells[i + 1]), z = site.z(cells[i], cells[i + 1]);
            if (Math.floorMod(cells[i], 2) == 0) put(level, cb, m.set(x, w + 2, z), stone(x, w + 2, z));
        }
        return shells;
    }

    /** Returns, of a ruined wall, the columns of its castles: see {@link CastleRuin#finish}. */
    private List<int[]> castles(WorldGenLevel level, ChunkGenerator gen, BoundingBox cb) {
        List<int[]> shells = new ArrayList<>();
        stone(site.ox, site.waterY, site.oz);                         // the mason
        CastleBuild.Out o = new CastleBuild.Out() {
            private final java.util.Map<Long, Integer> ground = new java.util.HashMap<>();
            private final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            @Override public boolean in(int x, int z) { return TownWallPiece.in(cb, x, z); }
            @Override public int ground(int x, int z) { return ground.computeIfAbsent(ChunkPos.asLong(x, z), k -> surface(level, x, z)); }
            @Override public void put(int x, int y, int z, BlockState s) {
                level.setBlock(m.set(x, y, z), s, Block.UPDATE_CLIENTS);
                if (s.getBlock() instanceof net.minecraft.world.level.block.FenceBlock || s.getBlock() instanceof StairBlock) level.getChunk(m).markPosForPostprocessing(m);
            }
            @Override public BlockState stone(Block b, int x, int y, int z) { return mas.weather(b.defaultBlockState(), x, y, z, site.waterY + 2, Integer.MAX_VALUE); }
        };
        for (int k = 0; k < strong.size(); k++) {
            CastlePlan.Node n = strong.get(k);
            int h = n.half() + 30;
            if (n.x() + h < cb.minX() || n.x() - h > cb.maxX() || n.z() + h < cb.minZ() || n.z() - h > cb.maxZ()) continue;
            if (n.kind() == CastlePlan.GATE) { gatehouse(level, gen, cb, n, castleTop[k]); continue; }
            CastleRuin r = ruined ? new CastleRuin(n, o, ruinSeed()) : null;
            CastleBuild.build(n, castleTop[k], castleLine(n), mas, wood(), palette.contains("desert"), r == null ? o : r);
            if (r != null) shells.addAll(r.finish()); else if (n.kind() == CastlePlan.CASTLE) CastleLife.settle(level, cb, n, castleTop[k]);
        }
        return shells;
    }

    /** No water anywhere along it. */
    private boolean dry(CastlePlan.Node n) {
        for (int i = 0; i < lay.n; i++) if (gap[i] && n.holds(site.ox + lay.u[i], site.oz + lay.v[i], 1)) return false;
        return true;
    }

    /**
     * The gatehouse of a grown town's wall ({@link TownGate}, MM-522), this chunk's part of it. Every chunk goes through the whole gate, but only writes its own columns; what the
     * others hold is what was put there before in the same go, or the ground by the noise.
     */
    private void gatehouse(WorldGenLevel level, ChunkGenerator gen, BoundingBox cb, CastlePlan.Node n, int walk) {
        int[] at = TownGate.reach(n.x(), n.z(), n.nx(), n.nz(), n.way()[0], n.way()[1]);
        if (at[0] > cb.maxX() || at[2] < cb.minX() || at[1] > cb.maxZ() || at[3] < cb.minZ()) return;
        int shaft = TownGate.shaft(n.way()[0], n.way()[1]);
        Curtain.Mat m = masonry();
        java.util.Map<BlockPos, BlockState> put = new java.util.HashMap<>();
        TownGate.gatehouse(new TownGate.Land() {
            private final BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            /** Only what the road's middle line and the ladder's door go by is asked of the noise; the rest of a neighbour's columns say nothing about ours. */
            private int ground(int x, int z) {
                int k = n.along(x, z);
                if (k != 0 && k != shaft) return n.floor();
                return far.computeIfAbsent(ChunkPos.asLong(x, z), q -> wet(level, gen, x, z) ? Integer.MIN_VALUE : gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getLevel().getChunkSource().randomState()) - 1);
            }
            @Override public BlockState get(int x, int y, int z) {
                BlockState s = put.get(q.set(x, y, z));
                if (s != null) return s;
                if (in(cb, x, z)) return level.getBlockState(q);
                return y <= ground(x, z) ? earth(true) : Blocks.AIR.defaultBlockState();
            }
            @Override public void set(int x, int y, int z, BlockState s) {
                put.put(new BlockPos(x, y, z), s);
                if (!in(cb, x, z)) return;
                Block b = s.getBlock();
                level.setBlock(q.set(x, y, z), b == mas.full || b == mas.stairs || b == mas.slab ? mas.weather(s, x, y, z, site.waterY + 2, Integer.MAX_VALUE) : s, Block.UPDATE_CLIENTS);
            }
            @Override public int surface(int x, int z, int top) {
                int g = in(cb, x, z) ? level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) : ground(x, z);
                if (g == Integer.MIN_VALUE) return g;
                int from = (int) Math.min((long) top, g + 32L);
                for (int y = from; y > level.getMinBuildHeight(); y--) {
                    BlockState s = get(x, y, z);
                    if (!s.getFluidState().isEmpty()) return Integer.MIN_VALUE;
                    if (!Curtain.soft(s)) return y;
                }
                return Integer.MIN_VALUE;
            }
            @Override public void join(int x, int y, int z) { if (in(cb, x, z)) level.getChunk(q.set(x, y, z)).markPosForPostprocessing(q); }
        }, n.x(), n.floor(), n.z(), n.nx(), n.nz(), m, n.way()[0], n.way()[1], walk);
    }

    /** This wall's own stone, and the timber of the village's houses. */
    private Curtain.Mat masonry() {
        stone(site.ox, site.waterY, site.oz);                         // the mason
        Curtain.Mat own = Curtain.Mat.of(village.isEmpty() ? ":" + palette : village);
        return new Curtain.Mat(mas.full, mas.stairs, mas.slab, own.timber() ? own.log() : mas.full, own.timber() ? own.planks() : mas.full, own.timber() ? own.roofStairs() : mas.stairs, own.timber() ? own.roofSlab() : mas.slab, own.fence(), own.timber());
    }

    /** The climbing wall, this chunk's part of it: the builder of grown towns, once per chunk ({@link WallSite}). */
    private void climbing(WorldGenLevel level, ChunkGenerator gen, BoundingBox cb) {
        Curtain.Mat own = masonry(), m = ruined ? new Curtain.Mat(own.stone(), own.stoneStairs(), own.stoneSlab(), own.log(), own.planks(), own.roofStairs(), own.roofSlab(), own.fence(), false) : own;   // no roof is left
        int look = TownGate.look(own);
        Curtain.build(new WallSite() {
            @Override public BlockState getBlockState(BlockPos p) { return has(p.getX(), p.getZ()) ? level.getBlockState(p) : Blocks.STONE.defaultBlockState(); }
            @Override public void set(BlockPos p, BlockState s) {
                if (!cb.isInside(p) || ruined && (s.is(Blocks.LADDER) || s.is(Blocks.LANTERN))) return;
                Block b = s.getBlock();
                level.setBlock(p, b == mas.full || b == mas.stairs || b == mas.slab ? mas.weather(s, p.getX(), p.getY(), p.getZ(), site.waterY + 2, Integer.MAX_VALUE) : s, Block.UPDATE_CLIENTS);
                if (b instanceof StairBlock) level.getChunk(p).markPosForPostprocessing(p);
            }
            @Override public int height(int x, int z) { return level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z); }
            @Override public int minY() { return level.getMinBuildHeight(); }
            /** A chunk may look into its neighbours while it is generated, no further. */
            @Override public boolean has(int x, int z) { return x >= cb.minX() - 16 && x <= cb.maxX() + 16 && z >= cb.minZ() - 16 && z <= cb.maxZ() + 16; }
        }, curtain, m, ruined ? null : (cx, F, cz, nx, nz) -> gatehouse(level, gen, cb, new CastlePlan.Node(CastlePlan.GATE, cx, cz, nx, nz, F, new int[]{look, 0}), F + CurtainPlan.GATE_WALK));
    }

    /** How far out from the middle of the castle the village wall's line runs. */
    private int castleLine(CastlePlan.Node n) {
        for (int i = 0; i < lay.n; i++) if (n.holds(site.ox + lay.u[i], site.oz + lay.v[i], 0)) return n.out(site.ox + lay.u[i], site.oz + lay.v[i]);
        return -99;
    }

    private int[] flightAt(int i) {
        for (int[] f : lay.flights) { int k = (i - f[0]) * f[1]; if (k >= 0 && k < f[2]) return new int[]{f[0], f[1], f[2], f[3], k}; }
        return null;
    }

    private Direction horiz(int i, int dir) {
        int j = Math.max(0, Math.min(lay.n - 1, i + dir));
        int dx = site.x(lay.u[j], lay.v[j]) - site.x(lay.u[i], lay.v[i]), dz = site.z(lay.u[j], lay.v[j]) - site.z(lay.u[i], lay.v[i]);
        return Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /** From cell i of a slanting stretch towards cell k, along the stretch. */
    private Direction along(int i, int k) {
        int a = lay.du[i] == 0 ? Integer.signum(lay.u[k] - lay.u[i]) : 0, b = lay.du[i] == 0 ? 0 : Integer.signum(lay.v[k] - lay.v[i]);
        int dx = site.x(lay.u[i] + a, lay.v[i] + b) - site.x(lay.u[i], lay.v[i]);
        return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : site.z(lay.u[i] + a, lay.v[i] + b) > site.z(lay.u[i], lay.v[i]) ? Direction.SOUTH : Direction.NORTH;
    }

    private BlockState stair(Direction rises, int x, int y, int z) {
        if (mas == null) mas = new Masonry(palette, moss, cracked, mossyShare, band, site.ox * 31 + site.oz + 7);
        return mas.weather(mas.stairs.defaultBlockState().setValue(StairBlock.FACING, rises), x, y, z, site.waterY + 2, Integer.MAX_VALUE);
    }

    private void flightAndSteps(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int i, int P) {
        int u = lay.u[i], v = lay.v[i], du = lay.du[i], dv = lay.dv[i], T = wallTop[i];
        int[] f = flightAt(i);
        for (int d = 0; d < Math.min(2, lay.deep[i]); d++) {
            int x = site.x(u + du * d, v + dv * d), z = site.z(u + du * d, v + dv * d);
            if (f != null && f[3] != WallLayout.TOWER_FLIGHT) {
                boolean cut = false;                              // the water takes part of the stairs: none at all then
                for (int k = 0; k < f[2]; k++) cut |= gap[f[0] + f[1] * k] || held[f[0] + f[1] * k];
                if (cut) continue;
                // ground flight: stairs up the wall's inner face, in the plan cell beside the wall (reserved from houses); the wall-walk itself stays whole
                int nf = wallTop[f[0]] - P, k = f[4];
                if (d == 0 && k < nf) {
                    int y = P + 1 + k, ix = site.x(u - du, v - dv), iz = site.z(u - du, v - dv);
                    if (in(cb, ix, iz)) below(level, cb, m, ix, iz, P);           // where the ground dips the stairs stand on earth, not on air
                    for (int yy = P + 1; yy < y; yy++) put(level, cb, m.set(ix, yy, iz), stone(ix, yy, iz));
                    for (int yy = y + 1; yy <= y + 3; yy++) put(level, cb, m.set(ix, yy, iz), Blocks.AIR.defaultBlockState());
                    put(level, cb, m.set(ix, y, iz), stair(horiz(i, f[1]), ix, y, iz));
                }
            } else if (f != null) {                                   // tower flight: highest step beside the tower
                int tu = f[2], y = T + tu - f[4];
                for (int yy = T + 1; yy < y; yy++) put(level, cb, m.set(x, yy, z), stone(x, yy, z));
                put(level, cb, m.set(x, y, z), stair(horiz(i, -f[1]), x, y, z));
                for (int yy = y + 1; yy <= y + 3; yy++) put(level, cb, m.set(x, yy, z), Blocks.AIR.defaultBlockState());
                continue;
            }
            // a one-block change of wall-top height: a stair on the higher cell, rising away from the lower one
            for (int dir : new int[]{-1, 1}) {
                int j = lay.slant[i] ? lay.next(i, dir) : i + dir;
                if (j < 0 || j >= lay.n || lay.covered[j] || lay.type[j] == TOWER || flightAt(j) != null && flightAt(j)[3] != WallLayout.TOWER_FLIGHT) continue;
                if (wallTop[j] == T - 1) {
                    int k = lay.slant[i] ? lay.next(i, -dir) : i - dir;
                    if (k >= 0 && k < lay.n && wallTop[k] >= T) {
                        put(level, cb, m.set(x, T, z), stair(lay.slant[i] ? along(i, k) : horiz(i, -dir), x, T, z));
                        break;
                    }
                }
            }
        }
    }

    private void tower(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int t, int hc) {
        int w = site.waterY, tu = Math.max(2, Math.min(3, towerUp)), T = wallTop[t], top = T + tu, fb = Math.max(T - hc, top + 1 - 10);   // tower face never more than 10 above its foot
        int cu = lay.u[t] + lay.du[t], cv = lay.v[t] + lay.dv[t];
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            int x = site.x(cu + a, cv + b), z = site.z(cu + a, cv + b);
            if (!in(cb, x, z)) continue;   // gen12 crash 2026-12-19: tower read a chunk outside the region
            int surf = surface(level, x, z);
            for (int y = fb; y <= top; y++) put(level, cb, m.set(x, y, z), stone(x, y, z));
            below(level, cb, m, x, z, fb - 1);
            for (int y = top + 1; y <= Math.max(top + 3, surf + 1); y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
            if ((a != 0 || b != 0) && Math.floorMod(a + b, 2) == 0) put(level, cb, m.set(x, top + 1, z), stone(x, top + 1, z));
            if (a == 0 && b == 0) put(level, cb, m.set(x, top + 1, z), Blocks.LANTERN.defaultBlockState());
        }
        // earth plinth outside each outward face
        if (lay.du[t] != 0) for (int b = -1; b <= 1; b++) plinth(level, cb, m, cu + lay.du[t], cv + b, lay.du[t], 0, fb);
        if (lay.dv[t] != 0) for (int a = -1; a <= 1; a++) plinth(level, cb, m, cu + a, cv + lay.dv[t], 0, lay.dv[t], fb);
        // a tower at either end of the ring (the quay-row corners) also has a free face where the wall line would continue
        int nb = lay.closed ? -1 : t == 0 ? 1 : t == lay.n - 1 ? lay.n - 2 : -1;
        if (nb >= 0) {
            int eu = Integer.signum(lay.u[t] - lay.u[nb]), ev = Integer.signum(lay.v[t] - lay.v[nb]);
            if (eu != 0) for (int b = -1; b <= 1; b++) plinth(level, cb, m, cu + eu, cv + b, eu, 0, fb);
            if (ev != 0) for (int a = -1; a <= 1; a++) plinth(level, cb, m, cu + a, cv + ev, 0, ev, fb);
        }
    }

    /** Fill under a wall column from y down while the column is air, water or loose: earth (stone through water). */
    private void below(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int x, int z, int y0) {
        for (int y = y0, n = 0; n < 30; y--, n++) {
            m.set(x, y, z);
            if (!cb.isInside(m)) return;
            BlockState b = level.getBlockState(m);
            boolean wet = !b.getFluidState().isEmpty();
            if (!b.isAir() && !wet && !b.canBeReplaced() && !b.is(net.minecraft.tags.BlockTags.LEAVES) && !b.is(net.minecraft.tags.BlockTags.LOGS)) return;
            level.setBlock(m, wet || y <= site.waterY + 1 ? stone(x, y, z) : earth(false), Block.UPDATE_CLIENTS);
        }
    }

    private BlockState earth(boolean top) {
        if (palette.equals("desert")) return (top ? Blocks.SAND : Blocks.SANDSTONE).defaultBlockState();
        return (top ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState();
    }

    /**
     * The battered earth plinth outside the wall: starting at plan cell (cu, cv) (the wall's outer column), heading (du, dv), the ground is
     * raised to {@code fb - 2 (s-1) / 3} at s blocks out (one block down per 1.5 out) wherever the natural ground is lower, so the masonry
     * never stands taller than the curtain above the slope. Never over water, roads, buildings or anything not natural ground.
     */
    private void plinth(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int cu, int cv, int du, int dv, int fb) {
        int w = site.waterY;
        for (int s = 1; s <= PLINTH; s++) {
            int f = fb - (s - 1) * 2 / 3;
            if (f <= w + 1) break;
            int x = site.x(cu + du * s, cv + dv * s), z = site.z(cu + du * s, cv + dv * s);
            if (castleAt(x, z)) return;
            if (!in(cb, x, z)) continue;
            int cur = surface(level, x, z);
            if (cur >= f) continue;
            BlockState at = level.getBlockState(m.set(x, cur, z));
            if (!natural(at) && !at.is(Blocks.GRASS_BLOCK) && !at.is(Blocks.PODZOL)) continue;
            if (!level.getBlockState(m.set(x, cur + 1, z)).getFluidState().isEmpty() || !at.getFluidState().isEmpty()) continue;
            for (int y = cur + 1; y <= f; y++) put(level, cb, m.set(x, y, z), earth(y == f));
            put(level, cb, m.set(x, cur, z), earth(false));
        }
    }

    boolean castleAt(int x, int z) { for (CastlePlan.Node n : strong) if (n.holds(x, z, 1)) return true; return false; }

    /** No road gate here: a castle or great tower stands in the wall, or its stairs would be cut. */
    boolean nearCastle(int x, int z) {
        if (curtain != null) for (int i = 0; i < curtain.cells.size(); i++) {
            CurtainPlan.Cell c = curtain.cells.get(i);
            if (c.x() != x || c.z() != z) continue;
            if (curtain.open[i]) return true;
            for (int t : curtain.towers) if (curtain.apart(t, i) <= 8) return true;
            for (CurtainPlan.Gate g : curtain.gates) if (curtain.apart(g.at(), i) <= (g.house() ? 12 : 5)) return true;
        }
        for (CastlePlan.Node n : castles) if (n.kind() == CastlePlan.GATE ? !ruined && Math.abs(n.along(x, z)) <= n.half() + 2 && Math.abs(n.out(x, z)) < 9 : n.holds(x, z, 4)) return true;
        return false;
    }

    /** A gate's outer ramp: from the floor, one block down per two out; small cuttings where the ground outside is above the floor. */
    private void ramp(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int i) {
        int w = site.waterY, fl = gateFloor[i], du = lay.du[i], dv = lay.dv[i];
        for (int s = 1; s <= PLINTH; s++) {
            int f = Math.max(Math.min(fl, w + 1), fl - (s - 1) / 2);   // down to the ground the wall stands on and no further: on flat land the ramp dug a pit
            int x = site.x(lay.u[i] + du * (2 + s), lay.v[i] + dv * (2 + s)), z = site.z(lay.u[i] + du * (2 + s), lay.v[i] + dv * (2 + s));
            if (!in(cb, x, z)) continue;
            int cur = surface(level, x, z);
            BlockState at = level.getBlockState(m.set(x, cur, z));
            if (!natural(at) && !at.is(Blocks.GRASS_BLOCK) && !at.is(Blocks.PODZOL) && !at.is(Blocks.DIRT_PATH)) continue;
            if (cur < f && cur >= w && f > w + 1) {
                for (int y = cur + 1; y <= f; y++) put(level, cb, m.set(x, y, z), y == f ? Blocks.DIRT_PATH.defaultBlockState() : earth(false));
            } else if (cur > f && cur - f <= 4 && s <= 10) {
                for (int y = f + 1; y <= cur + 3; y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
                put(level, cb, m.set(x, f, z), Blocks.DIRT_PATH.defaultBlockState());
            }
        }
    }

    /** A town gate's way down inside: the passage follows the land outside and can lie up to 3 blocks above the town's level platform (MM-270). */
    private void innerRamp(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int i) {
        int street = site.waterY + 1;
        int[] top = WallRing.innerSteps(gateFloor[i], street);
        for (int s = 1; s <= top.length; s++) {
            int x = site.x(lay.u[i] - lay.du[i] * s, lay.v[i] - lay.dv[i] * s), z = site.z(lay.u[i] - lay.du[i] * s, lay.v[i] - lay.dv[i] * s);
            if (!in(cb, x, z) || !level.getBlockState(m.set(x, street, z)).getFluidState().isEmpty()) continue;
            int full = Math.floorDiv(top[s - 1], 2);
            for (int y = street + 1; y <= full; y++) put(level, cb, m.set(x, y, z), stone(x, y, z));
            for (int y = full + 1; y <= gateFloor[i] + gh[i]; y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
            if ((top[s - 1] & 1) == 1) { stone(x, full, z); put(level, cb, m.set(x, full + 1, z), mas.slab.defaultBlockState()); }
        }
    }

    /** Masonry from {@code top} down to the ground (through water to the bed), at most 24 blocks. */
    private void column(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int x, int z, int top) {
        for (int y = top, n = 0; n < 30; y--, n++) {
            m.set(x, y, z);
            if (!cb.isInside(m)) return;
            BlockState b = level.getBlockState(m);
            if (y < top - 3 && !b.isAir() && b.getFluidState().isEmpty() && !b.canBeReplaced() && !b.is(net.minecraft.tags.BlockTags.LEAVES)
                    && !b.is(net.minecraft.tags.BlockTags.LOGS)) return;
            level.setBlock(m, stone(x, y, z), Block.UPDATE_CLIENTS);
        }
    }

    /** Top solid ground block y (heightmap, leaves and logs ignored via OCEAN_FLOOR_WG + a short scan). */
    private int surface(WorldGenLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) + 1;      // the heightmap can be stale after cuts: scan down to the real top
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        for (int n = 0; n < 40; n++, y--) {
            BlockState b = level.getBlockState(m.set(x, y, z));
            if (b.isAir() || b.canBeReplaced() && b.getFluidState().isEmpty() || b.is(net.minecraft.tags.BlockTags.LEAVES) || b.is(net.minecraft.tags.BlockTags.LOGS)) continue;
            return y;
        }
        return y;
    }

    private Masonry mas;
    private BlockState stone(int x, int y, int z) {
        if (mas == null) mas = new Masonry(palette, moss, cracked, mossyShare, band, site.ox * 31 + site.oz + 7);
        return mas.weather(mas.full.defaultBlockState(), x, y, z, site.waterY + 2, Integer.MAX_VALUE);
    }

    private static void put(WorldGenLevel level, BoundingBox cb, BlockPos p, BlockState s) {
        if (cb.isInside(p)) level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }
}
