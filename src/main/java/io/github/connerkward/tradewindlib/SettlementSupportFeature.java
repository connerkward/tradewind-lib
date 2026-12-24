package io.github.connerkward.tradewindlib;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Settlement support (INCIDENTS 2026-12-07 "Village sank into a cave"; Conner "AB"): in a chunk that holds part of a
 * surface village/town, every gravity block (sand, gravel, concrete powder...; FallingBlock or BrushableBlock) inside a
 * piece box (+ {@link #MARGIN}) whose block below lets it fall ({@link FallingBlock#isFree}: air, fluid, replaceable
 * plants) gets the column below filled with stone (deepslate under y 0), down to the first solid block or
 * {@code settlementSupportMaxDepth} blocks. Stone does not fall, so a fill that stops short still holds; the surface is
 * not touched. Runs at {@code top_layer_modification} (data/tradewind_canal_villages/neoforge/biome_modifier/settlement_support.json),
 * after the chunk's structure pieces are placed, on worldgen threads only. Existing chunks never run it
 * (tools/settlement-support/gravity_fix.py is the offline pass for those).
 *
 * <p>It checks this chunk and its 8 neighbours (inside the FEATURES write radius of 1): a chunk's features can write
 * gravel or carve air across the border into a neighbour that already ran this pass (an ore blob, a lake), and every
 * such write is followed by the writing chunk's own run of this pass.
 */
public final class SettlementSupportFeature extends Feature<NoneFeatureConfiguration> {
    /** The config of the mod that owns the keys (canal-towns: settlementSupport, settlementSupportMaxDepth, settlementSupportIds); these defaults apply until it registers. */
    public static final java.util.List<String> IDS_DEFAULT = java.util.List.of("^(?!.*(grave|outpost)).*(village|tradewind_canal_villages:|tradewind_cliff_villages:|tidal|seafarer)");
    public static volatile java.util.function.Supplier<java.util.List<? extends String>> IDS = () -> IDS_DEFAULT;
    public static volatile java.util.function.BooleanSupplier ENABLED = () -> true;
    public static volatile java.util.function.IntSupplier MAX_DEPTH = () -> 64;

    public SettlementSupportFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    public static final int MARGIN = 4;    // columns around each piece box
    public static final int DEEP = 16;     // below the lowest piece
    private static final AtomicBoolean WARNED_THREAD = new AtomicBoolean();
    private static volatile String patternSrc;
    private static volatile Pattern[] patterns;

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!enabled()) return false;
        WorldGenLevel level = ctx.level();
        if (!(level instanceof WorldGenRegion region)) return false;
        ChunkPos here = new ChunkPos(ctx.origin());
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Map<String, StructureStart> starts = new HashMap<>();
        TreeSet<String> ids = new TreeSet<>();
        int gravity = 0, filled = 0, capped = 0;
        java.util.Set<StructureStart> bankStarts = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int pass = 0; pass < 2; pass++)
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkPos cp = new ChunkPos(here.x + dx, here.z + dz);
                ChunkAccess chunk;
                try {
                    chunk = level.getChunk(cp.x, cp.z, ChunkStatus.CARVERS);
                } catch (RuntimeException e) {
                    continue;
                }
                if (pass == 1) {   // the river bank (MM-D557), once every start of the 3x3 is known: a bank reaches into chunks no piece touches
                    if (!bankStarts.isEmpty()) bank(level, cp, bankStarts, ids);
                    continue;
                }
                Map<Structure, LongSet> all = chunk.getAllReferences();
                if (all.isEmpty()) continue;   // almost every chunk stops here
                List<BoundingBox> boxes = new ArrayList<>();
                int yLo = Integer.MAX_VALUE, yHi = Integer.MIN_VALUE;
                for (Map.Entry<Structure, LongSet> e : all.entrySet()) {
                    Structure s = e.getKey();
                    if (e.getValue().isEmpty() || s.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) continue;
                    ResourceLocation id = reg.getKey(s);
                    if (id == null || !isSettlement(id.toString())) continue;
                    if (region.getLevel().getServer().isSameThread()) {
                        if (WARNED_THREAD.compareAndSet(false, true))
                            TradewindLib.LOGGER.warn("[canaltowns] settlement support skipped: chunk {} {} generated on the server thread", here.x, here.z);
                        return false;
                    }
                    for (long l : e.getValue()) {
                        StructureStart start = starts.computeIfAbsent(id + "@" + l, k -> {
                            ChunkPos sp = new ChunkPos(l);
                            if (!level.hasChunk(sp.x, sp.z)) return null;   // out of the region's reach: asking anyway writes a whole crash report first, half a second each (MM-383)
                            try {
                                return level.getChunk(sp.x, sp.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(s);
                            } catch (RuntimeException ex) {
                                return null;
                            }
                        });
                        if (start == null || !start.isValid()) continue;
                        if (VillageBank.bankable(id.toString())) bankStarts.add(start);
                        for (StructurePiece p : start.getPieces()) {
                            BoundingBox b = p.getBoundingBox();
                            if (b.maxX() + MARGIN < cp.getMinBlockX() || b.minX() - MARGIN > cp.getMaxBlockX()
                                    || b.maxZ() + MARGIN < cp.getMinBlockZ() || b.minZ() - MARGIN > cp.getMaxBlockZ()) continue;
                            boxes.add(b);
                        }
                        BoundingBox whole = start.getBoundingBox();
                        yLo = Math.min(yLo, whole.minY() - DEEP);
                        yHi = Math.max(yHi, whole.maxY() + MARGIN);
                        ids.add(id.toString());
                    }
                }
                if (boxes.isEmpty()) continue;
                int[] r = support(level, cp, boxes, Math.max(yLo, level.getMinBuildHeight() + 1), Math.min(yHi, level.getMaxBuildHeight() - 1));
                gravity += r[0];
                filled += r[1];
                capped += r[2];
            }
        }
        if (gravity > 0)
            TradewindLib.LOGGER.info("[canaltowns] settlement support: chunk {} {} and neighbours ({}): {} unsupported gravity blocks, {} blocks filled with stone{}",
                    here.x, here.z, String.join(", ", ids), gravity, filled, capped > 0 ? ", " + capped + " fills stopped at " + maxDepth() : "");
        return gravity > 0;
    }

    private static void bank(WorldGenLevel level, ChunkPos cp, java.util.Set<StructureStart> starts, java.util.Set<String> ids) {
        List<VillageBank.Box> near = new ArrayList<>();
        int r = VillageBank.POCKET_REACH;
        var reg = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        for (StructureStart st : starts) for (StructurePiece p : st.getPieces()) {
            if (p instanceof RuinPiece || p instanceof TownWallPiece) continue;   // the razed overlay's and the wall's box is the whole village: no ground of its own
            ResourceLocation sid = reg.getKey(st.getStructure());
            boolean stilts = sid != null && VillageBank.STILTS.matcher(sid.toString()).find();
            BoundingBox b = p.getBoundingBox();
            if (b.maxX() + r < cp.getMinBlockX() || b.minX() - r > cp.getMaxBlockX() || b.maxZ() + r < cp.getMinBlockZ() || b.minZ() - r > cp.getMaxBlockZ()) continue;
            near.add(new VillageBank.Box(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                    p instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pe
                            && pe.getElement().getProjection() == net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection.TERRAIN_MATCHING, stilts,
                    p instanceof BridgePiece || p instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece q && waterside(String.valueOf(q.getElement()))));
        }
        if (near.isEmpty()) return;
        List<int[]> boxes = new ArrayList<>();
        for (StructureStart st : starts) {
            BoundingBox b = st.getBoundingBox();
            boxes.add(new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ(), b.minY() - 16, Math.min(b.maxY(), 100)});
        }
        VillageBank.NoiseDry dry = null;
        if (level instanceof WorldGenRegion region) {
            var src = region.getLevel().getChunkSource();
            var gen = src.getGenerator();
            var rs = src.randomState();
            dry = (x, z, waterY) -> {
                int floor = gen.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, level, rs);
                int surf = gen.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, level, rs);
                return surf == floor && floor - 1 >= waterY;
            };
        }
        int[] k = VillageBank.apply(level, cp, near, boxes, dry, io.github.connerkward.tradewindlib.streams.StreamsPlans.current());
        if (k[0] + k[1] + k[2] > 0)
            TradewindLib.LOGGER.info("[canaltowns] village bank: chunk {} {} ({}): {} columns filled under pieces, {} bank, {} quay",
                    cp.x, cp.z, String.join(", ", ids), k[0], k[1], k[2]);
    }

    /** Fills under every unsupported gravity block in one chunk's box columns: {gravity blocks, blocks filled, capped}. */
    private static int[] support(WorldGenLevel level, ChunkPos cp, List<BoundingBox> boxes, int yLo, int yHi) {
        int maxDepth = maxDepth();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int gravity = 0, filled = 0, capped = 0;
        for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) {
            for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++) {
                if (!inside(boxes, x, z)) continue;
                BlockState below = level.getBlockState(m.set(x, yLo - 1, z));
                for (int y = yLo; y <= yHi; y++) {
                    BlockState s = level.getBlockState(m.set(x, y, z));
                    if (falls(s) && FallingBlock.isFree(below)) {
                        gravity++;
                        int k = 1;
                        for (; k <= maxDepth; k++) {
                            int yy = y - k;
                            if (yy < level.getMinBuildHeight() || !FallingBlock.isFree(level.getBlockState(m.set(x, yy, z)))) break;
                            level.setBlock(m, (yy < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), 2);
                            filled++;
                        }
                        if (k > maxDepth) capped++;
                        s = level.getBlockState(m.set(x, y, z));
                    }
                    below = s;
                }
            }
        }
        return new int[]{gravity, filled, capped};
    }

    public static boolean falls(BlockState s) {
        return s.getBlock() instanceof FallingBlock || s.getBlock() instanceof BrushableBlock;
    }

    private static boolean inside(List<BoundingBox> boxes, int x, int z) {
        for (BoundingBox b : boxes)
            if (x >= b.minX() - MARGIN && x <= b.maxX() + MARGIN && z >= b.minZ() - MARGIN && z <= b.maxZ() + MARGIN) return true;
        return false;
    }

    /** Settlement = a SURFACE_STRUCTURES structure whose id matches a settlementSupportIds pattern (regex, find). */
    public static boolean isSettlement(String id) {
        String src;
        try {
            src = String.join("\n", IDS.get());
        } catch (IllegalStateException e) {
            src = String.join("\n", IDS_DEFAULT);
        }
        if (src.isBlank()) return false;
        Pattern[] ps = patterns;
        if (ps == null || !src.equals(patternSrc)) {
            String[] parts = src.split("\n");
            ps = new Pattern[parts.length];
            for (int i = 0; i < parts.length; i++) ps[i] = Pattern.compile(parts[i]);
            patterns = ps;
            patternSrc = src;
        }
        for (Pattern p : ps) if (p.matcher(id).find()) return true;
        return false;
    }

    /** A pool element that belongs at or over water (the same names {@link io.github.connerkward.tradewindlib.siting.DryHouses} keeps there). */
    static boolean waterside(String element) {
        return io.github.connerkward.tradewindlib.siting.DryHouses.WATERSIDE.matcher(element.toLowerCase(java.util.Locale.ROOT)).find();
    }

    public static boolean enabled() {
        try { return ENABLED.getAsBoolean(); } catch (IllegalStateException e) { return true; }
    }

    private static int maxDepth() {
        try { return MAX_DEPTH.getAsInt(); } catch (IllegalStateException e) { return 64; }
    }
}
