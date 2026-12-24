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
    public int height;               // wall top above the ground (set from the median house height once the town's houses stand)
    final int hMin, hMax, towerUp;
    final double moss, cracked, mossyShare, band;

    TownWallPiece(StructurePieceType type, Site site, String palette, int[] cells, StyleRules.Look l, java.util.function.BiPredicate<Integer, Integer> innerOk, boolean closed, boolean palisade) {
        super(type, 0, palisade ? box(site, cells, false) : box(site, cells, true));
        this.site = site; this.palette = palette; this.cells = cells; this.legacy = false; this.walkable = true; this.closed = closed; this.palisade = palisade;
        this.lay = new WallLayout(cells, closed); this.lay.plan(Math.max(2, Math.min(3, l.towerUp())), innerOk);
        this.hMin = l.wallHMin(); this.hMax = l.wallHMax(); this.height = l.wallHeight() > 0 ? l.wallHeight() : l.wallHMin(); this.towerUp = Math.max(2, l.towerUp());
        this.moss = l.moss(); this.cracked = l.cracked(); this.mossyShare = l.mossyShare(); this.band = l.mossBand();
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
        t.putIntArray("cells", cells);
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
        return out;
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                            BoundingBox cb, ChunkPos chunkPos, BlockPos pivot) {
        if (palisade) { palisade(level, cb); return; }
        if (walkable) { walkable(level, gen, cb); return; }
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


    // ---- palisade (MM-D628) ----
    /**
     * The wooden palisade round a village: one block thick along the ring cells, three log posts and a fence cap (the same blocks and height as
     * Growing Villages' palisade, so both read as one). A gate cell is a plain opening (MM-D625); water, paths and anything that is not
     * natural ground or air are skipped, so the ring never floods or cuts a street.
     */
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
            for (int dy = 1; dy <= 4; dy++) put(level, cb, m.set(x, y + dy, z), (dy == 4 ? fence : log).defaultBlockState());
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
        wallTop = lay.heights(sm, lowest);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int tv : wallTop) { lo = Math.min(lo, tv); hi = Math.max(hi, tv); }
        StringBuilder ty = new StringBuilder(), fl = new StringBuilder();
        for (int i = 0; i < n; i++) ty.append(lay.covered[i] ? 'c' : "WGQT".charAt(lay.type[i]));
        for (int[] f : lay.flights) fl.append(java.util.Arrays.toString(f));
        TradewindLib.LOGGER.info("[walls] wall ring {} flights {}", ty, fl);
        TradewindLib.LOGGER.info("[walls] walkable wall: {} ring cells, {} towers, {} flights, top y {}..{} (platform {})", n, lay.towers.size(), lay.flights.size(), lo, hi, P);
    }

    private void walkable(WorldGenLevel level, ChunkGenerator gen, BoundingBox cb) {
        shape(level, gen);
        int w = site.waterY, P = w + 1, hc = hc();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < lay.n; i++) {
            int u = lay.u[i], v = lay.v[i], du = lay.du[i], dv = lay.dv[i], T = wallTop[i];
            if (lay.type[i] == TOWER) { tower(level, cb, m, i, hc); continue; }
            if (lay.covered[i]) continue;
            boolean gate = lay.type[i] == GATE;
            int fl = gateFloor[i], fb = T - hc;
            for (int d = 0; d < 3; d++) {
                int cu = u + du * d, cv = v + dv * d, x = site.x(cu, cv), z = site.z(cu, cv);
                if (!in(cb, x, z)) continue;
                int surf = surface(level, x, z);
                int low = gate ? fl : fb;
                for (int y = low; y <= T; y++) put(level, cb, m.set(x, y, z), stone(x, y, z));
                if (gate) for (int y = fl + 1; y <= fl + gh[i]; y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
                below(level, cb, m, x, z, low - 1);
                int top = Math.max(T + 3, surf + 1);
                for (int y = T + 1; y <= top; y++) put(level, cb, m.set(x, y, z), Blocks.AIR.defaultBlockState());
                if (d == 2) { if (Math.floorMod(u + v, 2) == 0) put(level, cb, m.set(x, T + 1, z), stone(x, T + 1, z)); }
            }
            // flights and one-block steps in the walk (depth 0 and 1)
            flightAndSteps(level, cb, m, i, P);
            if (gate) ramp(level, cb, m, i);
            else plinth(level, cb, m, u + du * 2, v + dv * 2, du, dv, fb);
        }
        // quay kerb: one block, every other cell, never a wall (the quay stays open to piers and landings)
        for (int i = 0; i + 2 < cells.length; i += 3) {
            if (cells[i + 2] != QUAY) continue;
            int x = site.x(cells[i], cells[i + 1]), z = site.z(cells[i], cells[i + 1]);
            if (Math.floorMod(cells[i], 2) == 0) put(level, cb, m.set(x, w + 2, z), stone(x, w + 2, z));
        }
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

    private BlockState stair(Direction rises, int x, int y, int z) {
        if (mas == null) mas = new Masonry(palette, moss, cracked, mossyShare, band, site.ox * 31 + site.oz + 7);
        return mas.weather(mas.stairs.defaultBlockState().setValue(StairBlock.FACING, rises), x, y, z, site.waterY + 2, Integer.MAX_VALUE);
    }

    private void flightAndSteps(WorldGenLevel level, BoundingBox cb, BlockPos.MutableBlockPos m, int i, int P) {
        int u = lay.u[i], v = lay.v[i], du = lay.du[i], dv = lay.dv[i], T = wallTop[i];
        int[] f = flightAt(i);
        for (int d = 0; d < 2; d++) {
            int x = site.x(u + du * d, v + dv * d), z = site.z(u + du * d, v + dv * d);
            if (f != null && f[3] != WallLayout.TOWER_FLIGHT) {
                // ground flight: stairs up the wall's inner face, in the plan cell beside the wall (reserved from houses); the wall-walk itself stays whole
                int nf = wallTop[f[0]] - P, k = f[4];
                if (d == 0 && k < nf) {
                    int y = P + 1 + k, ix = site.x(u - du, v - dv), iz = site.z(u - du, v - dv);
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
                int j = i + dir;
                if (j < 0 || j >= lay.n || lay.covered[j] || lay.type[j] == TOWER || flightAt(j) != null && flightAt(j)[3] != WallLayout.TOWER_FLIGHT) continue;
                if (wallTop[j] == T - 1) {
                    int k = i - dir;
                    if (k >= 0 && k < lay.n && wallTop[k] >= T) {
                        put(level, cb, m.set(x, T, z), stair(horiz(i, -dir), x, T, z));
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
