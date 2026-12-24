package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.BridgeGen;

import io.github.connerkward.tradewindlib.RuinBlocks;

import io.github.connerkward.tradewindlib.RuinRules;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * One part of an ancient-bridge start (retrofit or illager variant): the bridge itself or a camp element (tent, watchtower, barricade,
 * fire, cage + loot cart, razed house). The blocks come from {@link BridgeGen} in a local frame (x = site u, z = site v, y up); the
 * anchor is (ou, ov) in the site frame, {@code y0} the world y of local y 0, {@code rot} quarter turns of the local frame. Everything
 * is recomputed from the saved numbers in {@link #postProcess}, so a half-generated start stays whole.
 */
public final class BridgePiece extends StructurePiece {
    /** The piece type registered by canal-towns as tradewind_canal_villages:bridge_part (the id in saves). */
    public static volatile java.util.function.Supplier<net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType> BRIDGE_PART = () -> { throw new IllegalStateException("bridge_part piece type not registered"); };

    public static final String BRIDGE = "bridge", TENT = "tent", TOWER = "tower", BARRICADE = "barricade", FIRE = "fire", CAGE = "cage", RAZED = "razed", WELL = "well";

    public final Site site;
    public final String part, variant, wood;
    public final int ou, ov, y0, rot, a, b, D;
    public final long seed;
    /** no longer read (one local wood since 0.7.43); kept so older canal-towns jars and saves still load */
    public final boolean mixed;
    public final double ruin;
    public final int[] top;
    private transient BridgeGen.Grid cache;

    public BridgePiece(Site site, String part, String variant, int ou, int ov, int y0, int rot, long seed, int a, int b, int D, int[] top,
                String wood, boolean mixed, double ruin) {
        super(BRIDGE_PART.get(), 0, new BoundingBox(0, 0, 0, 0, 0, 0));
        this.site = site; this.part = part; this.variant = variant; this.ou = ou; this.ov = ov; this.y0 = y0; this.rot = rot; this.seed = seed;
        this.a = a; this.b = b; this.D = D; this.top = top; this.wood = wood; this.mixed = mixed; this.ruin = ruin;
        this.boundingBox = computeBox();
    }

    public BridgePiece(StructurePieceSerializationContext ctx, CompoundTag t) {
        super(BRIDGE_PART.get(), t);
        this.site = new Site(t.getBoolean("alongX"), t.getInt("vSign"), t.getInt("ox"), t.getInt("oz"), t.getInt("waterY"), t.getInt("riverWidth"), t.getBoolean("coastal"));
        this.part = t.getString("part"); this.variant = t.getString("variant"); this.wood = t.getString("wood");
        this.ou = t.getInt("ou"); this.ov = t.getInt("ov"); this.y0 = t.getInt("y0"); this.rot = t.getInt("rot");
        this.a = t.getInt("a"); this.b = t.getInt("b"); this.D = t.getInt("D"); this.seed = t.getLong("seed");
        this.mixed = t.getBoolean("mixed"); this.ruin = t.getDouble("ruin"); this.top = t.getIntArray("top");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putBoolean("alongX", site.alongX); t.putInt("vSign", site.vSign); t.putInt("ox", site.ox); t.putInt("oz", site.oz);
        t.putInt("waterY", site.waterY); t.putInt("riverWidth", site.riverWidth); t.putBoolean("coastal", site.coastal);
        t.putString("part", part); t.putString("variant", variant); t.putString("wood", wood);
        t.putInt("ou", ou); t.putInt("ov", ov); t.putInt("y0", y0); t.putInt("rot", rot);
        t.putInt("a", a); t.putInt("b", b); t.putInt("D", D); t.putLong("seed", seed);
        t.putBoolean("mixed", mixed); t.putDouble("ruin", ruin); t.putIntArray("top", top);
    }

    // ---- the grid of this part (cached: a piece spanning several chunks asks once per chunk)
    public synchronized BridgeGen.Grid grid() {
        if (cache == null) cache = make();
        return cache;
    }

    private BridgeGen.Grid make() {
        BridgeGen.Wood w = BridgeGen.Wood.of(wood);
        return switch (part) {
            case BRIDGE -> GorgeGen.isGorge(variant)
                    ? GorgeGen.bridge(new GorgeGen.Bridge(top, D, seed, variant, w, ruin))
                    : BridgeGen.bridge(new BridgeGen.Bridge(top, D, seed, variant, w, ruin));
            case TENT -> BridgeGen.shifted(BridgeGen.tent(seed, a, b, w), -1);
            case TOWER -> BridgeGen.tower(seed, a, w);
            case BARRICADE -> BridgeGen.barricade(seed, w);
            case FIRE -> BridgeGen.fire(seed, w);
            case CAGE -> BridgeGen.cage(seed, w);
            case RAZED -> BridgeGen.razedHouse(seed, a, b);
            case WELL -> BridgeGen.razedWell(seed, w);
            default -> new BridgeGen.Grid();
        };
    }

    /** Local (x, z) turned {@code rot} quarter turns: (x, z) -> (-z, x). */
    public static int[] turn(int x, int z, int rot) {
        for (int i = 0; i < ((rot % 4) + 4) % 4; i++) { int nx = -z; z = x; x = nx; }
        return new int[]{x, z};
    }

    public BlockPos world(int x, int z, int y) {
        int[] r = turn(x, z, rot);
        return site.pos(ou + r[0], y0 + y, ov + r[1]);
    }

    private BoundingBox computeBox() {
        BridgeGen.Grid g = make();
        int[] mn = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, mx = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        g.each((x, z, y, c) -> {
            BlockPos p = world(x, z, y);
            mn[0] = Math.min(mn[0], p.getX()); mn[1] = Math.min(mn[1], p.getY() - (c.fill() ? 12 : 0)); mn[2] = Math.min(mn[2], p.getZ());
            mx[0] = Math.max(mx[0], p.getX()); mx[1] = Math.max(mx[1], p.getY()); mx[2] = Math.max(mx[2], p.getZ());
        });
        if (mn[0] == Integer.MAX_VALUE) return new BoundingBox(site.ox, y0, site.oz, site.ox, y0, site.oz);
        return new BoundingBox(mn[0], mn[1], mn[2], mx[0], mx[1], mx[2]);
    }

    // ---- local direction token -> world
    private String tokenTurned(String t) {
        String[] cyc = {"u+", "s+", "u-", "s-"};
        for (int i = 0; i < 4; i++) if (cyc[i].equals(t)) return cyc[(i + ((rot % 4) + 4) % 4) % 4];
        return t;
    }

    private Direction dir(String token) {
        return switch (tokenTurned(token)) {
            case "u+" -> site.dirU();
            case "u-" -> site.dirU().getOpposite();
            case "s+" -> site.dirV();
            case "s-" -> site.dirV().getOpposite();
            default -> null;
        };
    }

    private String axisName(String v) {
        if (v.equals("y")) return "y";
        boolean odd = rot % 2 != 0;
        String loc = v.equals("u") ? (odd ? "s" : "u") : (odd ? "u" : "s");
        return (loc.equals("u") ? site.dirU() : site.dirV()).getAxis().getName();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public BlockState state(BridgeGen.Cell c) {
        String id = c.id();
        BlockState st;
        if (id.equals("$burnt_log")) st = RuinBlocks.first(RuinRules.burntCandidates(RuinRules.Family.LOG), null);
        else if (id.equals("$burnt_planks")) st = RuinBlocks.first(RuinRules.burntCandidates(RuinRules.Family.PLANKS), null);
        else if (id.equals("$ash")) st = RuinBlocks.ash();
        else {
            Optional<Block> bl = RuinBlocks.block(id);
            st = bl.isEmpty() || (bl.get() == Blocks.AIR && !id.equals("minecraft:air")) ? null : bl.get().defaultBlockState();
        }
        if (st == null) return Blocks.COBBLESTONE.defaultBlockState();
        if (!c.props().isEmpty()) for (String kv : c.props().split(";")) {
            int i = kv.indexOf('=');
            if (i < 0) continue;
            String k = kv.substring(0, i), v = kv.substring(i + 1);
            Property<?> p = st.getBlock().getStateDefinition().getProperty(k);
            if (p == null) continue;
            String val = v;
            if (k.equals("facing")) { Direction d = dir(v); if (d == null) continue; val = d.getName(); }
            else if (k.equals("axis")) val = axisName(v);
            else if (k.equals("rotation")) val = Integer.toString(((Integer.parseInt(v) + rot * 4) % 16 + 16) % 16);
            Optional o = p.getValue(val);
            if (o.isPresent()) st = st.setValue((Property) p, (Comparable) o.get());
        }
        return st;
    }

    @Override
    public synchronized void postProcess(WorldGenLevel lv, StructureManager sm, ChunkGenerator gen, RandomSource random,
                                         BoundingBox cb, ChunkPos cp, BlockPos pivot) {
        BridgeGen.Grid g = grid();
        List<BlockPos> shaped = new ArrayList<>();
        List<Object[]> spawns = new ArrayList<>();
        g.each((x, z, y, c) -> {
            BlockPos p = world(x, z, y);
            if (!cb.isInside(p)) return;
            String id = c.id();
            if (id.startsWith("$spawn:")) { spawns.add(new Object[]{id.substring(7), p}); return; }
            BlockState cur = lv.getBlockState(p);
            if (c.air()) {
                if (!cur.isAir() && cur.getFluidState().isEmpty() && !cur.is(Blocks.BEDROCK)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                return;
            }
            if (id.equals("$windflag")) {   // Create Atmospherics' wind flag, with the raiders' banner design; nothing at all when the mod is absent (MM-D593)
                var patterns = lv.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
                var lead = Raid.getLeaderBannerInstance(patterns).get(net.minecraft.core.component.DataComponents.BANNER_PATTERNS);
                if (WindFlags.place(lv, p, net.minecraft.world.item.DyeColor.WHITE, WindFlags.upright(lead, patterns)))   // the raiders' face upright, not on its side
                    TradewindLib.LOGGER.info("bridge outpost: wind flag placed at {}", p);
                return;
            }
            BlockState st = state(c);
            lv.setBlock(p, st, Block.UPDATE_CLIENTS);
            String loot = c.prop("loot");
            if (loot != null) {
                BlockEntity be = lv.getBlockEntity(p);
                if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity rc)
                    rc.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(loot)), seed ^ p.asLong());
            }
            if (needsShapeUpdate(st)) shaped.add(p);
            if (c.fill()) {
                for (int yy = p.getY() - 1; yy >= p.getY() - 12; yy--) {
                    BlockPos q = new BlockPos(p.getX(), yy, p.getZ());
                    BlockState bs = lv.getBlockState(q);
                    if (bs.isAir() || !bs.getFluidState().isEmpty() || bs.canBeReplaced() || bs.is(net.minecraft.tags.BlockTags.LEAVES) || bs.is(net.minecraft.tags.BlockTags.LOGS))
                        lv.setBlock(q, st.getBlock() instanceof StairBlock ? Blocks.COBBLESTONE.defaultBlockState() : st, Block.UPDATE_CLIENTS);
                    else break;
                }
            }
        });
        updateNeighbourShapes(lv, shaped);
        for (Object[] sp : spawns) spawn(lv, (String) sp[0], (BlockPos) sp[1]);
    }

    public static boolean needsShapeUpdate(BlockState st) {
        return st.getBlock() instanceof FenceBlock || st.getBlock() instanceof IronBarsBlock || st.getBlock() instanceof StairBlock;
    }

    public static void updateNeighbourShapes(net.minecraft.world.level.LevelAccessor lv, List<BlockPos> shaped) {
        for (BlockPos p : shaped) {
            if (!lv.hasChunk(p.getX() >> 4, p.getZ() >> 4)) continue;
            boolean ok = true;
            for (Direction d : Direction.Plane.HORIZONTAL) { BlockPos n = p.relative(d); if (!lv.hasChunk(n.getX() >> 4, n.getZ() >> 4)) ok = false; }
            if (!ok) continue;
            BlockState cur = lv.getBlockState(p), nu = Block.updateFromNeighbourShapes(cur, lv, p);
            if (nu != cur) lv.setBlock(p, nu, Block.UPDATE_CLIENTS);
        }
    }

    private void spawn(WorldGenLevel lv, String kind, BlockPos p) {
        if (!kind.equals("villager") && civLayerBridgeOutpostsActive()) return;
        EntityType<? extends Mob> et = switch (kind) {
            case "vindicator" -> EntityType.VINDICATOR;
            case "villager" -> null;
            default -> EntityType.PILLAGER;
        };
        Mob m;
        if (kind.equals("villager")) m = EntityType.VILLAGER.create(lv.getLevel());
        else m = et.create(lv.getLevel());
        if (m == null) return;
        m.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, (float) (seed % 360), 0f);
        m.finalizeSpawn(lv, lv.getCurrentDifficultyAt(p), MobSpawnType.STRUCTURE, null);
        m.setPersistenceRequired();
        if (kind.equals("captain") && m instanceof Pillager pl) {
            pl.setPatrolLeader(true);
            pl.setItemSlot(EquipmentSlot.HEAD, Raid.getLeaderBannerInstance(lv.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN)));
            pl.setDropChance(EquipmentSlot.HEAD, 2.0f);
        }
        lv.addFreshEntityWithPassengers(m);
    }

    /** Soft check: when civ-layer handles bridge outposts (captain + garrison), avoid spawning a duplicate worldgen set. */
    private static boolean civLayerBridgeOutpostsActive() {
        if (!net.neoforged.fml.ModList.get().isLoaded("civlayer")) return false;
        try {
            Object v = Class.forName("io.github.connerkward.civlayer.camp.CampConfig").getMethod("bridgeOutpostsEnabled").invoke(null);
            return Boolean.TRUE.equals(v);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
