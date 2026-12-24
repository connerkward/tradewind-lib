// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.mixin.StructureTemplatePoolAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

import java.util.ArrayList;
import java.util.Set;

/**
 * Village buildings that never generate (MM-D759): taken out of every jigsaw pool at server start, after the other mods have added theirs, so world
 * generation and village growth (which reads the same pools) both stop using them. The other buildings of the pool keep their weights.
 */
public final class BannedPieces {
    private BannedPieces() {}

    /** CTOV's brick village: the white quartz greenhouse with the glass roof, and the same building with Farmer's Delight crops. */
    static final Set<String> IDS = Set.of("ctov:village/plains_fortified/jobsite/farm", "ctov:village/plains_fortified/jobsite/fd_farm");

    /** Is this pool element (its {@code toString}, "Single[Left[ns:path]]") one of {@link #IDS}? The whole id must match: ".../farm" is not ".../farmhouse". */
    static boolean banned(String element) {
        for (String id : IDS) if (element.contains("[" + id + "]")) return true;
        return false;
    }

    static void remove(MinecraftServer server) {
        int gone = 0;
        for (StructureTemplatePool pool : server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL)) {
            StructureTemplatePoolAccessor a = (StructureTemplatePoolAccessor) pool;
            int before = a.tradewind$flat().size();
            if (!a.tradewind$flat().removeIf(e -> banned(e.toString()))) continue;
            gone += before - a.tradewind$flat().size();
            var raw = new ArrayList<>(a.tradewind$raw());
            raw.removeIf(e -> banned(e.getFirst().toString()));
            a.tradewind$setRaw(raw);
        }
        TradewindLib.LOGGER.info("banned village buildings: {} pool entries removed", gone);
    }
}
