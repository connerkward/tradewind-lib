package io.github.connerkward.tradewindlib;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * The cheap site test (runs inside findGenerationPoint, after the chance roll) and the frame a town is laid out in.
 *
 * <p>Frame: the river runs along the {@code u} axis; {@code v} points from the river into the town's land. (u, v) =
 * (0, 0) is the bank at the probe line. All terrain reads are noise-only ({@link #probe}), never chunk loads, so the
 * test is safe on any worldgen or road-planner thread.</p>
 */
public final class Site {
    /** The relaxed/strict site knobs of the mod that owns the config (canal-towns); strict until one registers. */
    public static volatile java.util.function.Supplier<SiteRules.Knobs> KNOBS = () -> SiteRules.Knobs.STRICT;
    static SiteRules.Knobs knobs() { return KNOBS.get(); }

    /** River axis: true = the river runs along world X (u = x), false = along Z (u = z). */
    public final boolean alongX;
    /** +1 / -1: world direction of +v along the perpendicular axis. */
    public final int vSign;
    public final int ox, oz;
    /** Water surface y (top water block). */
    public final int waterY;
    /** River width at the probe line (water cells), and whether the sea is near (river mouth / coast). */
    public final int riverWidth;
    public final boolean coastal;

    public Site(boolean alongX, int vSign, int ox, int oz, int waterY, int riverWidth, boolean coastal) {
        this.alongX = alongX; this.vSign = vSign; this.ox = ox; this.oz = oz; this.waterY = waterY;
        this.riverWidth = riverWidth; this.coastal = coastal;
    }

    public int x(int u, int v) { return alongX ? ox + u : ox + vSign * v; }
    public int z(int u, int v) { return alongX ? oz + vSign * v : oz + u; }
    public BlockPos pos(int u, int y, int v) { return new BlockPos(x(u, v), y, z(u, v)); }
    /** Inverse of x/z: u of a world column. */
    public int u(int x, int z) { return alongX ? x - ox : z - oz; }
    public int v(int x, int z) { return alongX ? (z - oz) * vSign : (x - ox) * vSign; }
    /** World direction of +u / +v. */
    public Direction dirU() { return alongX ? Direction.EAST : Direction.SOUTH; }
    public Direction dirV() {
        if (alongX) return vSign > 0 ? Direction.SOUTH : Direction.NORTH;
        return vSign > 0 ? Direction.EAST : Direction.WEST;
    }

    /** One noise column: surface kind and heights, no chunk access. */
    public record Probe(boolean water, int top, int floor) {}

    /** Noise columns read through {@link #probe} on this thread (instrumentation: start logs print the delta, so samples per start are measured in the world). */
    public static final ThreadLocal<int[]> PROBES = ThreadLocal.withInitial(() -> new int[1]);
    public static int probes() { return PROBES.get()[0]; }

    public static Probe probe(Structure.GenerationContext ctx, int x, int z) {
        PROBES.get()[0]++;
        LevelHeightAccessor h = ctx.heightAccessor();
        NoiseColumn col = ctx.chunkGenerator().getBaseColumn(x, z, h, ctx.randomState());
        int hi = Math.min(h.getMaxBuildHeight() - 1, 160), lo = Math.max(h.getMinBuildHeight(), 20);
        int y = hi;
        while (y > lo && col.getBlock(y).isAir()) y--;
        BlockState top = col.getBlock(y);
        if (top.getFluidState().isEmpty()) return new Probe(false, y, y);
        int f = y;
        while (f > lo && !col.getBlock(f).getFluidState().isEmpty()) f--;
        return new Probe(true, y, f);
    }

    public static Holder<Biome> biome(Structure.GenerationContext ctx, int x, int y, int z) {
        return ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z),
                ctx.randomState().sampler());
    }

    /**
     * The biome a town takes its HOUSE STYLE from at (x, y, z): the darker biome of its footprint when it spans two (MM-D587, {@link VillageBiome#effective}),
     * else the biome there. Use this, not {@link #biome}, wherever a town picks a village style ({@link Style#pick}) or palette from a biome.
     */
    public static Holder<Biome> styleBiome(Structure.GenerationContext ctx, int x, int y, int z) {
        return VillageBiome.effective(ctx, x, z, biome(ctx, x, y, z));
    }

    /** Biome classes the coarse test reads. */
    public static final int LAND = 0, RIVER = 1, SEA = 2;
    /** Biome class of a column: no height sample. */
    public interface Biomes { int at(int x, int z); }
    /** One noise column ({@link #probe}); every call is one height sample. */
    public interface Columns { Probe at(int x, int z); }

    /**
     * The BIOME-ONLY half of the site test (zero height samples): river / sea biome counts on an 11 x 11 grid (step 12), the river's axis, the
     * land side, and the river run across the nearest river sample read from biomes (step 4 = one biome cell). Identical in Country Roads'
     * oracle and in real generation, cold or warm. {@code runStart} / {@code bank} are Integer.MIN_VALUE when the biome run was not closed.
     */
    public record Coarse(boolean alongX, int vSign, int u0, int perp0, int rivers, int ocean, int runStart, int bank) {
        boolean closed() { return runStart != Integer.MIN_VALUE && bank != Integer.MIN_VALUE; }
        int width() { return bank - runStart; }
        int ox() { return alongX ? u0 : perp0 + vSign * bank; }
        int oz() { return alongX ? perp0 + vSign * bank : u0; }
        /** The site the biomes alone describe: sea-level water (the fine pass finds the real level), the bank at the biome run's end. */
        public Site site(int sea) { return new Site(alongX, vSign, ox(), oz(), sea - 1, width(), SiteRules.coastal(ocean, false)); }
    }

    /** Biome reads: 121 grid + 22 perpendicular = 143 lookups, 0 height samples. Null: not a river cell (or, for a flat-platform town, no closed river run). */
    public static Coarse coarse(Biomes biomes, int cx, int cz, SiteRules.Knobs k, boolean flat) {
        int[][] kind = new int[11][11];
        int n = 0, rivers = 0, ocean = 0;
        double sx = 0, sz = 0, sxx = 0, szz = 0;
        int bestD = Integer.MAX_VALUE, rx = 0, rz = 0;
        for (int i = -5; i <= 5; i++) for (int j = -5; j <= 5; j++) {
            int x = cx + i * 12, z = cz + j * 12;
            int b = kind[i + 5][j + 5] = biomes.at(x, z);
            n++;
            if (b == RIVER) {
                rivers++; sx += x; sz += z; sxx += (double) x * x; szz += (double) z * z;
                int d = i * i + j * j;
                if (d < bestD) { bestD = d; rx = x; rz = z; }
            } else if (b == SEA) ocean++;
        }
        if (!SiteRules.riverSamplesOk(rivers, ocean, bestD, k)) return null;        // nearest river sample within ~56 blocks (an estuary: fewer, with the sea beside)
        double vx = sxx / rivers - (sx / rivers) * (sx / rivers);
        double vz = szz / rivers - (sz / rivers) * (sz / rivers);
        boolean alongX = vx >= vz;
        // which bank has more land: count land samples on each side of the river line
        int plus = 0, minus = 0;
        for (int i = -5; i <= 5; i++) for (int j = -5; j <= 5; j++) {
            int x = cx + i * 12, z = cz + j * 12;
            int side = alongX ? Integer.signum(z - rz) : Integer.signum(x - rx);
            if (side == 0 || kind[i + 5][j + 5] != LAND) continue;
            if (side > 0) plus++; else minus++;
        }
        int vSign = plus >= minus ? 1 : -1;
        int u0 = alongX ? rx : rz, perp0 = alongX ? rz : rx;
        int runStart = Integer.MIN_VALUE, bank = Integer.MIN_VALUE;
        for (int d = -36; d <= 48; d += 4) {
            int p = perp0 + vSign * d;
            boolean water = biomes.at(alongX ? u0 : p, alongX ? p : u0) == RIVER;
            if (water) { if (runStart == Integer.MIN_VALUE) runStart = d; bank = Integer.MIN_VALUE; }
            else if (runStart != Integer.MIN_VALUE && bank == Integer.MIN_VALUE) bank = d;
        }
        Coarse c = new Coarse(alongX, vSign, u0, perp0, rivers, ocean, runStart, bank);
        if (flat && (!c.closed() || !SiteRules.widthOk(c.width(), k))) return null;
        return c;
    }

    /**
     * The FINE half: the noise probe across the river and (flat) the platform flatness test. At most {@value #FINE_MAX} columns
     * (43 across the river + 1 bank refinement + 20 platform probes). Null when the terrain refuses the site.
     */
    public static final int FINE_MAX = 64;

    /** one line per refusal of the fine test, naming the rule and its numbers (the canal-towns site scan logs them, so "0 sites" always has a cause) */
    public static volatile java.util.function.Consumer<String> REJECTS = m -> {};
    private static Site no(Coarse c, String rule, String why) {
        REJECTS.accept("site fine at u " + c.u0() + " perp " + c.perp0() + ": reject " + rule + " " + why);
        return null;
    }

    public static Site fine(Coarse c, Columns cols, int sea, SiteRules.Knobs k, boolean flat) {
        int waterY = Integer.MIN_VALUE, runStart = Integer.MIN_VALUE, bank = Integer.MIN_VALUE;
        for (int d = -36; d <= 48; d += 2) {
            int p = c.perp0() + c.vSign() * d;
            Probe pr = cols.at(c.alongX() ? c.u0() : p, c.alongX() ? p : c.u0());
            if (pr.water()) {
                if (runStart == Integer.MIN_VALUE) runStart = d;
                waterY = pr.top();
                bank = Integer.MIN_VALUE;
            } else if (runStart != Integer.MIN_VALUE && bank == Integer.MIN_VALUE) {
                bank = d;
            }
        }
        if (runStart == Integer.MIN_VALUE || bank == Integer.MIN_VALUE) return no(c, "F1 river-in-noise", "no water run with a bank in the noise heights across the biome river (run " + runStart + ", bank " + bank + ")");
        if (!SiteRules.waterYOk(waterY, sea, k)) return no(c, "F2 water-level", "water surface y " + waterY + " (sea " + sea + ", perched max " + k.perchedMaxY() + ")");                // sea-level rivers only (relaxed: perched rivers up to perchedRiverMaxY)
        // refine the bank to the block
        int bankBlock = bank;
        for (int d = bank - 1; d > bank - 2; d--) {
            int p = c.perp0() + c.vSign() * d;
            Probe pr = cols.at(c.alongX() ? c.u0() : p, c.alongX() ? p : c.u0());
            if (!pr.water()) bankBlock = d; else break;
        }
        int width = bankBlock - runStart;
        if (!SiteRules.widthOk(width, k)) return no(c, "F3 width", "river " + width + " wide (min " + k.minWidth() + ")");
        int ox = c.alongX() ? c.u0() : c.perp0() + c.vSign() * bankBlock;
        int oz = c.alongX() ? c.perp0() + c.vSign() * bankBlock : c.u0();
        Site s = new Site(c.alongX(), c.vSign(), ox, oz, waterY, width, SiteRules.coastal(c.ocean(), SiteRules.estuary(c.rivers(), c.ocean(), k)));
        if (!flat) return s;
        // flatness of the platform (u -48..48, v 4..64), 5 x 4 probes: land, water+0..+10
        int bad = 0, wet = 0, total = 0;
        boolean[][] grid = new boolean[SiteRules.PU][SiteRules.PV];
        for (int iu = 0; iu < SiteRules.PU; iu++) for (int iv = 0; iv < SiteRules.PV; iv++) {
            int u = -48 + 24 * iu, v = 6 + 18 * iv;
            Probe pr = cols.at(s.x(u, v), s.z(u, v));
            total++;
            if (pr.water()) { wet++; grid[iu][iv] = true; }
            if (SiteRules.probeBad(pr.water(), pr.top(), waterY, k)) bad++;
        }
        if (!SiteRules.bankOk(bad, k)) return no(c, "F4 platform-flat", bad + " of " + total + " platform probes are not land at water+0.." + k.riseMax() + " (max " + k.badMax() + ")");
        if (!SiteRules.platformWaterOk(grid, s.coastal)) {
            StringBuilder g = new StringBuilder();
            for (int iv = 0; iv < SiteRules.PV; iv++) { for (int iu = 0; iu < SiteRules.PU; iu++) g.append(grid[iu][iv] ? 'W' : '.'); g.append(iv + 1 < SiteRules.PV ? "/" : ""); }
            return no(c, "F5 platform-water", wet + " of " + total + " platform probes are water, rows away from the bank " + g + " (coastal " + s.coastal + "): water spans the pad");
        }   // the paved platform would dam the river / bay mouth
        return s;
    }

    private static Biomes biomes(Structure.GenerationContext ctx) {
        int sea = ctx.chunkGenerator().getSeaLevel();
        return (x, z) -> {
            Holder<Biome> b = biome(ctx, x, sea, z);
            return b.is(BiomeTags.IS_RIVER) ? RIVER : (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_BEACH)) ? SEA : LAND;
        };
    }

    private static Columns columns(Structure.GenerationContext ctx) { return (x, z) -> probe(ctx, x, z); }

    private static int cx(Structure.GenerationContext ctx) { return ctx.chunkPos().getMiddleBlockX(); }
    private static int cz(Structure.GenerationContext ctx) { return ctx.chunkPos().getMiddleBlockZ(); }

    /**
     * The site test for bridges ({@code flat} false: a bridge only needs a river with land on both banks) and for tests: biome pass, then the
     * fine noise pass (at most {@value #FINE_MAX} columns). Returns null when the cell is not a site.
     */
    public static Site find(Structure.GenerationContext ctx, boolean flat) {
        SiteRules.Knobs k = flat ? knobs() : SiteRules.Knobs.STRICT;   // bridges keep the strict test
        Coarse c = coarse(biomes(ctx), cx(ctx), cz(ctx), k, false);
        if (c == null) return null;
        return fine(c, columns(ctx), ctx.chunkGenerator().getSeaLevel(), k, flat);
    }

    /** The bridge's biome-only existence test (strict knobs, 0 height samples). */
    public static Coarse coarseBridge(Structure.GenerationContext ctx) {
        return coarse(biomes(ctx), cx(ctx), cz(ctx), SiteRules.Knobs.STRICT, false);
    }

    /** The canal town's biome-only existence test (0 height samples): null = no town in this cell, whoever asks. */
    public static Coarse coarseTown(Structure.GenerationContext ctx) {
        return coarse(biomes(ctx), cx(ctx), cz(ctx), knobs(), true);
    }

    /**
     * Real generation's fine siting of a town the biomes accepted: the noise-tuned site (at most {@value #FINE_MAX} columns). Null when the terrain
     * refuses it: no town (it used to fall back to the biome-only site, which is where platforms spanning a whole river came from; the river
     * is carved after the noise, so the biome site cannot see where the water really is).
     */
    public static Site townSite(Structure.GenerationContext ctx, Coarse c) {
        return fine(c, columns(ctx), ctx.chunkGenerator().getSeaLevel(), knobs(), true);
    }
}
