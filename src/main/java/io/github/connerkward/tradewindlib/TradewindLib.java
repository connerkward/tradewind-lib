package io.github.connerkward.tradewindlib;

import com.mojang.logging.LogUtils;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/** Tradewind Lib: shared town-generation logic for the Tradewind village mods. Registers nothing in the game registries. */
@Mod(TradewindLib.MODID)
public final class TradewindLib {
    public static final String MODID = "tradewindlib";
    /** Namespaces of the structures in the canal-towns jar (ids in saves keep them). */
    public static final String CANAL_NAMESPACE = "tradewind_canal_villages", HIGHLAND_NAMESPACE = "tradewind_cliff_villages";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static volatile VetoSettings settings;

    /** The veto's settings, or null when no mod registered any (the veto then does nothing). */
    public static VetoSettings settings() { return settings; }
    public static void setSettings(VetoSettings s) { settings = s; }

    public TradewindLib() {
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> {
            KeepGround g = KeepGround.load(e.getServer().getWorldPath(LevelResource.ROOT));
            KeepGround.setCurrent(g);
            LOGGER.info("keep-ground table (MM-D507): {}", g == null ? "none in this world, keepAreaBuffer off" : g.size() + " kept chunks");
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> KeepGround.setCurrent(null));
    }
}
