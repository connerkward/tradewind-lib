package io.github.connerkward.tradewindlib;

import com.mojang.logging.LogUtils;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/** Tradewind Lib: shared town-generation logic for the Tradewind village mods. Registers one structure piece type, {@code tradewind_lib:ruin} (the razed-village raze pass). */
@Mod(TradewindLib.MODID)
public final class TradewindLib {
    public static final String MODID = "tradewind_lib";
    /** Namespaces of the structures in the canal-towns jar (ids in saves keep them). */
    public static final String CANAL_NAMESPACE = "tradewind_canal_villages", HIGHLAND_NAMESPACE = "tradewind_cliff_villages";
    public static final Logger LOGGER = LogUtils.getLogger();

    static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, MODID);
    /** The razed-village raze pass. canal-towns also registers {@code tradewind_canal_villages:ruin} (same class) so older saves load. */
    public static final DeferredHolder<StructurePieceType, StructurePieceType> RUIN_PIECE =
            PIECES.register("ruin", () -> (StructurePieceType) (ctx, t) -> new RuinPiece(TradewindLib.RUIN_PIECE.get(), t));
    public static final DeferredHolder<StructurePieceType, StructurePieceType> GARRISON_PIECE =
            PIECES.register("garrison", () -> (StructurePieceType) (ctx, t) -> new GarrisonPiece(t));
    /** The landmark of a razed village (Growing Villages' bell tower), as a ruin (MM-640). */
    public static final DeferredHolder<StructurePieceType, StructurePieceType> RUINED_LANDMARK =
            PIECES.register("ruined_landmark", () -> (StructurePieceType) (ctx, t) -> new RuinedLandmark(ctx, t));

    /** The shared village wall (MM-D628). canal-towns also registers {@code tradewind_canal_villages:town_wall} (same class) so its existing saves load. */
    public static final DeferredHolder<StructurePieceType, StructurePieceType> TOWN_WALL =
            PIECES.register("town_wall", () -> (StructurePieceType) (ctx, t) -> new TownWallPiece(TradewindLib.TOWN_WALL.get(), ctx, t));

    private static volatile VetoSettings settings;

    /** The veto's settings, or null when no mod registered any (the veto then does nothing). */
    private static final ThreadLocal<Boolean> FORCED_PLACEMENT = ThreadLocal.withInitial(() -> false);
    /** True while the calling thread is placing a structure by hand (canal-towns' /canaltowns place): rarity, spacing and site vetoes step aside. */
    public static boolean forcedPlacement() { return FORCED_PLACEMENT.get(); }
    /** Marks the calling thread as hand-placing until the returned scope is closed: {@code try (var f = TradewindLib.forcePlacement()) { ... }}. */
    public static Scope forcePlacement() {
        boolean was = FORCED_PLACEMENT.get();
        FORCED_PLACEMENT.set(true);
        return () -> FORCED_PLACEMENT.set(was);
    }
    /** A scope that restores the previous setting on close, without a checked exception. */
    public interface Scope extends AutoCloseable { @Override void close(); }

    private static volatile java.util.regex.Pattern keepFacing;
    private static volatile java.util.function.BooleanSupplier keepFacingOn = () -> false;
    /** A mod other than the settings owner lets structures matching {@code ids} face kept water while {@code on} is true (ports-mod portTownKeptWater):
     *  the keep veto then refuses only a start centred in a kept chunk instead of one within the keep buffer. The mod keeps its pieces out of kept chunks. */
    public static void setKeepFacing(java.util.regex.Pattern ids, java.util.function.BooleanSupplier on) { keepFacing = ids; keepFacingOn = on; }
    /** True when {@link #setKeepFacing} covers structure {@code id} and its switch is on (false while the config is not loaded). */
    public static boolean keepFacing(String id) {
        java.util.regex.Pattern p = keepFacing;
        if (p == null || id == null || !p.matcher(id).find()) return false;
        try { return keepFacingOn.getAsBoolean(); } catch (IllegalStateException e) { return false; }
    }

    public static VetoSettings settings() { return settings; }
    public static void setSettings(VetoSettings s) { settings = s; }

    public TradewindLib(IEventBus modBus, ModContainer container) {
        PIECES.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, RazedConfig.SPEC);
        container.registerConfig(ModConfig.Type.COMMON, VillageBiomeConfig.SPEC, "tradewind_lib-village-biome.toml");
        container.registerConfig(ModConfig.Type.COMMON, WallConfig.SPEC, "tradewind_lib-walls.toml");
        NeoForge.EVENT_BUS.addListener(WallRoads::onTick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (ServerAboutToStartEvent e) -> BannedPieces.remove(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> {
            VillageBiome.clear();
            KeepGround g = KeepGround.load(e.getServer().getWorldPath(LevelResource.ROOT));
            KeepGround.setCurrent(g);
            boolean sr = net.neoforged.fml.ModList.get().isLoaded("streamsreflowing");
            io.github.connerkward.tradewindlib.streams.StreamsPlans.init(e.getServer().getWorldPath(LevelResource.ROOT), sr, () -> e.getServer().overworld());
            LOGGER.info("streams plan: {}", io.github.connerkward.tradewindlib.streams.StreamsPlans.current().name());
            LOGGER.info("keep-ground table (MM-D507): {}", g == null ? "none in this world, keepAreaBuffer off" : g.size() + " kept chunks");
            if (g != null && sr) LOGGER.info("streams keep band: Streams Reflowing features skipped within {} chunks of the keep (streamKeepBand; 0 = off)", RazedConfig.STREAM_KEEP_BAND.get());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Load e) -> { if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel l) WorldFacts.open(l); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Save e) -> { if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel l) WorldFacts.saveLater(l); });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            WorldFacts.close();
            long n = io.github.connerkward.tradewindlib.streams.StreamsKeepBand.SKIPPED.getAndSet(0);
            if (n > 0) LOGGER.info("streams keep band: {} Streams feature placements skipped this run", n);
            long w = io.github.connerkward.tradewindlib.streams.StreamsSupport.DROPPED.getAndSet(0);
            if (w > 0) LOGGER.info("streams support: {} Streams water writes over air dropped this run", w);
            KeepGround.setCurrent(null); io.github.connerkward.tradewindlib.streams.StreamsPlans.clear(); });
    }
}
