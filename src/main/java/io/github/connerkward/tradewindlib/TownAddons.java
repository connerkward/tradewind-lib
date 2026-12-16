package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.Site;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.function.BooleanSupplier;

/**
 * The hooks the add-on mods fill in (the one place canal-towns' river-town bridge asks them):
 * <ul>
 *   <li>Create: WaterWheel Villages ({@code tradewind_waterwheel_villages}) registers a {@link MillProvider}: the watermill that
 *       stands on the river bank and powers a drawbridge.</li>
 *   <li>Create: Drawbridge Villages ({@code tradewind_drawbridge_villages}) registers a switch ({@link #registerDrawbridges}): while it
 *       reads true, the river town's bridge may be a Create drawbridge (plain or fortified) instead of the stone arch.</li>
 * </ul>
 * With neither add-on installed no drawbridge and no watermill is generated: the bridge is the stone arch, which is also what
 * a town gets today when the drawbridge needs a mill site and finds none.
 */
public final class TownAddons {
    private TownAddons() {}

    /** The bank watermill for a drawbridge. {@code width} x {@code depth} is its footprint in town cells (u, v). */
    public interface MillProvider {
        int width();
        int depth();
        /** The piece: template x 0 at town column u0, template z 2 at row b (the first land row). */
        StructurePiece create(StructureTemplateManager templates, Site site, String palette, int u0, int b);
    }

    private static volatile MillProvider mill;
    private static volatile BooleanSupplier drawbridges;

    public static void registerMill(MillProvider p) { mill = p; }
    public static void registerDrawbridges(BooleanSupplier on) { drawbridges = on; }

    /** The registered watermill, or null. */
    public static MillProvider mill() { return mill; }

    /** True when the drawbridge add-on is installed and switched on. */
    public static boolean drawbridgesOn() {
        BooleanSupplier s = drawbridges;
        if (s == null) return false;
        try { return s.getAsBoolean(); } catch (IllegalStateException e) { return true; }
    }
}
