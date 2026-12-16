package io.github.connerkward.tradewindlib;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The tunables of the structure-start veto. The library has no config file of its own yet: the mod that owns the config keys
 * (today Tradewind: River and Canal Villages, file tradewind_canal_villages-common.toml) implements this and registers it with
 * {@link TradewindLib#setSettings}. With nothing registered the veto does nothing.
 */
public interface VetoSettings {
    int keepAreaBuffer();
    /** Nullable: ids exempt from the keep-area buffer. */
    Pattern keepExceptPattern();
    boolean majorSpacingEnabled();
    List<? extends String> majorStructureSpacing();
    int majorSpacingChunks();
    int majorSpacingUndergroundChunks();
    Set<String> oceanAdjacentIds();
    boolean noFloatOnWater();
    Pattern floatAllowPattern();
    Pattern siteCheckPattern();
    Pattern siteFlatPattern();
    int siteMaxRelief();
    int siteFlatMaxRelief();
    double siteMaxWetShare();
    boolean lostCityVeto();
}
