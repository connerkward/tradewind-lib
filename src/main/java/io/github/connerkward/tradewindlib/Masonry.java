package io.github.connerkward.tradewindlib;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/**
 * Bridge and town-wall stone from the village palette's roles, weathered by the context rules (docs/design/2026-12-09-context-style-rules.md):
 * base = the palette's {@code stone} (a dark stone is replaced, {@link StyleRules#masonryStone}), shapes from its {@code stone_stairs},
 * {@code stone_slab}, {@code wall} roles; moss falls off with height above the water (or the ground) as
 * {@code p = moss * exp(-(y - y0 - 0.5) / band) + mossyShare}, in 2x2x2 patches; the rest may crack. Java twin of the "palette" masonry in
 * tools/bridge-lookdev/gen.js {@code resolve()} with the same hash ({@link #h32}, {@link #clump}).
 */
public final class Masonry {
    public final Block full, stairs, slab, wall;
    private final Map<Block, Block> aged = new HashMap<>(), cracked = new HashMap<>();
    public final double moss, crackedShare, mossyShare, band;
    public final int seed;

    public Masonry(String palette, double moss, double crackedShare, double mossyShare, double band, int seed) {
        this.moss = moss; this.crackedShare = crackedShare; this.mossyShare = mossyShare; this.band = band; this.seed = seed;
        StyleRules rules = StyleRules.get();
        Map<String, String> roles = Palettes.roles(palette);
        String stone = roles.getOrDefault("stone", "cobblestone"), base = rules.masonryStone(stone);
        boolean replaced = !base.equals(stone);
        full = block(base, Blocks.COBBLESTONE);
        stairs = replaced ? block(shape(base, "stairs"), Blocks.STONE_BRICK_STAIRS) : role(roles, "stone_stairs", shape(base, "stairs"), Blocks.COBBLESTONE_STAIRS);
        slab = replaced ? block(shape(base, "slab"), Blocks.STONE_BRICK_SLAB) : role(roles, "stone_slab", shape(base, "slab"), Blocks.COBBLESTONE_SLAB);
        wall = replaced ? block(shape(base, "wall"), Blocks.STONE_BRICK_WALL) : role(roles, "wall", shape(base, "wall"), Blocks.COBBLESTONE_WALL);
        // aged: the palette's stone_aged unless it is dark or the same stone; then the base's own mossy kin
        String ag = roles.get("stone_aged");
        if (ag == null || ag.equals(stone) || !rules.masonryStone(ag).equals(ag) || replaced) ag = "mossy_" + base;
        Block agedFull = block(ag, null);
        if (agedFull != null) {
            aged.put(full, agedFull);
            for (String sh : new String[]{"stairs", "slab", "wall"}) {
                Block mine = sh.equals("stairs") ? stairs : sh.equals("slab") ? slab : wall, kin = block(shape(ag, sh), null);
                if (kin != null) aged.put(mine, kin);
            }
        }
        Block cr = block("cracked_" + base, null);
        if (cr != null) cracked.put(full, cr);
    }

    /**
     * A second stone for the same bridge (the arch ring): {@code base} as the full block, its stairs / slab / wall where they exist (else the
     * main masonry's), its own mossy kin, cracked kin if it has one, weathered with the main masonry's shares. Never the main masonry's
     * own block ({@link #ringBase} picks a different one).
     */
    public Masonry(Masonry main, String base) {
        this.moss = main.moss; this.crackedShare = main.crackedShare; this.mossyShare = main.mossyShare; this.band = main.band; this.seed = main.seed + 7;
        full = block(base, main.full);
        stairs = block(shape(base, "stairs"), main.stairs);
        slab = block(shape(base, "slab"), main.slab);
        wall = block(shape(base, "wall"), main.wall);
        Block agedFull = block("mossy_" + base, null);
        if (agedFull != null) {
            aged.put(full, agedFull);
            Block s = block(shape("mossy_" + base, "stairs"), null), sl = block(shape("mossy_" + base, "slab"), null);
            if (s != null) aged.put(stairs, s);
            if (sl != null) aged.put(slab, sl);
        }
        Block cr = block("cracked_" + base, null);
        if (cr != null) cracked.put(full, cr);
    }

    /** The ring's stone: bricks when the spandrel stone is cobble, cobble when it is bricks; sandstone cuts the other way. */
    public static String ringBase(Block main) {
        String id = BuiltInRegistries.BLOCK.getKey(main).getPath();
        if (id.equals("cobblestone") || id.equals("mossy_cobblestone")) return "stone_bricks";
        if (id.endsWith("sandstone")) return id.startsWith("cut_") ? "sandstone" : "cut_sandstone";
        if (id.equals("stone_bricks") || id.equals("mossy_stone_bricks")) return "cobblestone";
        return "stone_bricks";
    }

    /** "stone_bricks" + "stairs" -> "stone_brick_stairs"; "cobblestone" -> "cobblestone_stairs". */
    public static String shape(String full, String shape) {
        String id = full.contains(":") ? full.substring(full.indexOf(':') + 1) : full;
        if (id.endsWith("_bricks") || id.endsWith("_tiles")) id = id.substring(0, id.length() - 1);
        return id + "_" + shape;
    }

    private static Block role(Map<String, String> roles, String role, String derived, Block fallback) {
        String v = roles.get(role);
        Block b = v == null ? null : block(v, null);
        return b != null ? b : block(derived, fallback);
    }

    public static Block block(String id, Block fallback) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id.contains(":") ? id : "minecraft:" + id));
        return b == Blocks.AIR ? fallback : b;
    }

    /** Wetness 0..1 at y: 1 at and under y0 (water / ground), falling off above it, 0 from yTop up (decks, parapets, wall walks stay clean). */
    public double wet(int y, int y0, int yTop) {
        if (y >= yTop) return 0;
        if (y <= y0) return 1;
        return Math.exp(-(y - y0 - 0.5) / Math.max(0.01, band));
    }

    /** {@code st} with moss or cracks by position; blocks that are not this masonry pass through. Keeps every shared property. */
    public BlockState weather(BlockState st, int x, int y, int z, int y0, int yTop) {
        Block b = st.getBlock();
        if (b != full && b != stairs && b != slab && b != wall) return st;
        double pm = moss * wet(y, y0, yTop) + mossyShare;
        Block to = null;
        if (clump(x, y, z, seed + 303) < pm) to = aged.get(b);
        else if (b == full && h32(x, y, z, seed + 505) < crackedShare) to = cracked.get(b);
        return to == null ? st : Palettes.like(st, to);
    }

    // ---- the studio's hash (gen.js h32 / clump), so Java and the studio weather the same cells ----
    public static double h32(int x, int y, int z, int s) {
        int h = (x * 73428767) ^ (y * 912931) ^ (z * 4382893) ^ (s * 1664525);
        h ^= h >>> 13; h *= 0x5bd1e995; h ^= h >>> 15; h *= 0x27d4eb2d; h ^= h >>> 16;
        return (h & 0xffffffffL) / 4294967296.0;
    }

    /** 70% of cells take their 2x2x2 cluster's value, 30% their own: shares are true on average and read as patches. */
    public static double clump(int x, int y, int z, int s) {
        if (h32(x, y, z, s + 991) < 0.3) return h32(x, y, z, s);
        return h32(Math.floorDiv(x + 7, 2), Math.floorDiv(y + 3, 2), Math.floorDiv(z + 5, 2), s + 17);
    }
}
