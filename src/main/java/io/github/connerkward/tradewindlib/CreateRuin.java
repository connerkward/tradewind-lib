package io.github.connerkward.tradewindlib;

import java.util.regex.Pattern;

/**
 * What a ruined add-on does with Create machinery (MM-D538): a ruined windmill, water wheel or drawbridge is no working contraption.
 * Bearings, sails, wheels, pistons, pulleys and the like are removed; shafts, cogwheels, gearboxes, casings and millstones mostly go too, and
 * what stays has its block entity data dropped, so nothing assembles and nothing turns. Pure and deterministic (hash of the world position).
 */
public final class CreateRuin {
    private CreateRuin() {}

    public enum Fate { KEEP, REMOVE, INERT }

    static final Pattern MOVING = Pattern.compile("(?i)(bearing|sail|water_wheel|waterwheel|windmill|drawbridge|piston|pulley|gantry|contraption|glue|mounted|elevator|clutch|gearshift|sequenced)");
    /** Share of the remaining Create blocks (shafts, cogwheels, gearboxes, casings, millstones) that survive as inert rubble. */
    public static final double STUB_SHARE = 0.4;

    public static Fate fate(String blockId, long salt, int x, int y, int z) {
        if (blockId == null || !blockId.startsWith("create:")) return Fate.KEEP;
        if (MOVING.matcher(blockId).find()) return Fate.REMOVE;
        return RuinRules.unit(salt, x, y, z, 91) < STUB_SHARE ? Fate.INERT : Fate.REMOVE;
    }
}
