// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;

/**
 * What has been worked out about a world from its seed, kept with the world (MM-D784): the ground height of a column (the slow part of every site search:
 * mines, harbours, quays), and answers such as "no mine fits here". One record that every mod reads, because heights are noted where the game computes them
 * ({@code BaseHeightMixin}). Heights are dropped when the seed, the terrain mods or their settings change; answers also when one of our building mods changes.
 *
 * <p>Only final answers belong here: never one given while the streams were not planned yet, or on Country Roads' predicted ground.
 */
public final class WorldFacts {
    public static final String FLOOR = "floor", SURFACE = "surface";
    private static final int MAGIC = 0x54574631, END = 0x454e4421, HEIGHTS_MAX = 2_000_000, ANSWERS_MAX = 300_000;
    public static final AtomicLong HITS = new AtomicLong(), MISSES = new AtomicLong();
    private static final Map<RandomState, WorldFacts> ALL = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<ServerLevel, WorldFacts> OPEN = new ConcurrentHashMap<>();
    private static ExecutorService writer;

    /** Our own mods whose jars do not change the bare terrain: their updates leave heights alone. */
    private static final List<String> BUILDERS = List.of("canal-towns-", "cliff-villages-", "ports-", "tradewind-lib-", "caravanroads-", "civ-layer-", "lostcities-fixes-",
            "growingvillages-", "bountylaw-", "contracts-and-crates-", "island-locate-", "create-windmill-villages-", "create-waterwheel-villages-", "create-drawbridge-villages-", "bunker-entrances-");
    private static final List<String> CONFIGS = List.of("lostcit", "tradewind", "canal", "cliff", "ports", "harbor", "ctov", "towns", "lithostitched", "tectonic", "vanilla_structures",
            "village", "structure", "civlayer-canals", "openloader", "paxi", "globalpacks", "cristellib", "wwoo", "streamsreflowing");
    private static final List<String> LAND_CONFIGS = List.of("tectonic", "lithostitched", "wwoo", "openloader", "paxi", "globalpacks");

    private final Map<String, LongInts> tables = new ConcurrentHashMap<>();
    /** Direct, not looked up by name: they are asked millions of times. */
    public final LongInts floor = table(FLOOR), surface = table(SURFACE);
    private Path file;
    private String land = "", sites = "";

    WorldFacts() {}

    /** The record of the world this noise belongs to. Always there; it is saved once its level is loaded. */
    public static WorldFacts of(RandomState rs) {
        WorldFacts f = ALL.get(rs);
        return f != null ? f : ALL.computeIfAbsent(rs, k -> new WorldFacts());
    }

    public LongInts table(String name) {
        return tables.computeIfAbsent(name, k -> new LongInts(k.equals(FLOOR) || k.equals(SURFACE) ? HEIGHTS_MAX : ANSWERS_MAX));
    }

    static void open(ServerLevel level) {
        if (!RazedConfig.REMEMBER_WORLD.get()) return;
        long t0 = System.nanoTime();
        try {
            WorldFacts f = of(level.getChunkSource().randomState());
            Path world = level.getServer().getWorldPath(LevelResource.ROOT);
            f.file = world.resolve("data").resolve("tradewind_lib").resolve("facts-" + level.dimension().location().toString().replaceAll("[^a-zA-Z0-9_.-]", "_") + ".bin");
            Path cache = FMLPaths.GAMEDIR.get().resolve(".cache").resolve("tradewind-lib-worldgen-jars.txt");
            Map<String, String> own = new LinkedHashMap<>();
            for (String b : BUILDERS) own.put(b, "");
            String seed = level.getSeed() + " " + level.dimension().location() + "\n", packs = packs(level, world);
            f.land = hash(seed + WorldgenJars.of(FMLPaths.MODSDIR.get(), cache, own) + configs(world, LAND_CONFIGS) + packs);
            f.sites = hash(seed + WorldgenJars.of(FMLPaths.MODSDIR.get(), cache, Map.of()) + configs(world, CONFIGS) + packs + stamp(world.resolve("data").resolve("keepmask_ground.bin")));
            try {
                f.load(f.file, f.land, f.sites);
            } catch (IOException e) {
                TradewindLib.LOGGER.warn("world facts: {} cannot be read ({}); it is worked out again", f.file.getFileName(), e.toString());
            }
            OPEN.put(level, f);
            TradewindLib.LOGGER.info("world facts of {}: {} ground heights and {} answers known from before, {} ms", level.dimension().location(), f.floor.size() + f.surface.size(), f.answers(), (System.nanoTime() - t0) / 1_000_000L);
        } catch (IOException | RuntimeException e) {
            TradewindLib.LOGGER.warn("world facts are not saved this time: {}", e.toString());
        }
    }

    static synchronized void saveLater(ServerLevel level) {
        WorldFacts f = OPEN.get(level);
        if (f == null) return;
        if (writer == null) writer = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "tradewind-lib-world-facts");
            t.setDaemon(true);
            return t;
        });
        writer.execute(f::saveLogged);
    }

    static synchronized void close() {
        if (writer != null) {
            writer.shutdown();
            try { writer.awaitTermination(30, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            writer = null;
        }
        OPEN.values().forEach(WorldFacts::saveLogged);
        OPEN.clear();
    }

    private void saveLogged() {
        try {
            long t0 = System.nanoTime();
            int n = save(file, land, sites);
            if (n >= 0) TradewindLib.LOGGER.info("world facts saved: {} ground heights, {} answers, {} KB in {} ms; heights asked for {} times, {} of them known", floor.size() + surface.size(), answers(),
                    Files.size(file) / 1024, (System.nanoTime() - t0) / 1_000_000L, HITS.get() + MISSES.get(), HITS.get());
        } catch (IOException | RuntimeException e) {
            TradewindLib.LOGGER.warn("world facts could not be saved: {}", e.toString());
        }
    }

    private int answers() { int n = 0; for (var t : tables.entrySet()) if (!height(t.getKey())) n += t.getValue().size(); return n; }

    private static boolean height(String table) { return table.equals(FLOOR) || table.equals(SURFACE); }

    /** @return entries written, or -1 when nothing changed since the last time */
    synchronized int save(Path to, String land, String sites) throws IOException {
        boolean changed = false;
        for (LongInts t : tables.values()) changed |= t.takeChanged();
        if (!changed) return -1;
        Files.createDirectories(to.getParent());
        Path tmp = to.resolveSibling(to.getFileName() + ".tmp");
        int n = 0;
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp), 1 << 16), 1 << 16))) {
                out.writeInt(MAGIC);
                out.writeUTF(land);
                out.writeUTF(sites);
                for (var t : tables.entrySet()) {
                    out.writeBoolean(true);
                    out.writeUTF(t.getKey());
                    n += t.getValue().write(out);
                }
                out.writeBoolean(false);
                out.writeInt(END);
            }
            Files.move(tmp, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            floor.markChanged();
            throw e;
        }
        return n;
    }

    /** Adds what an earlier run saved, as far as it still holds. A file that cannot be read throws and adds nothing. */
    void load(Path from, String land, String sites) throws IOException {
        if (!Files.isRegularFile(from)) return;
        Map<String, LongInts> read = new LinkedHashMap<>();
        boolean sameLand, sameSites;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(from), 1 << 16), 1 << 16))) {
            if (in.readInt() != MAGIC) throw new IOException("not a world facts file");
            sameLand = in.readUTF().equals(land);
            sameSites = in.readUTF().equals(sites);
            while (in.readBoolean()) {
                String name = in.readUTF();
                LongInts t = new LongInts(height(name) ? HEIGHTS_MAX : ANSWERS_MAX);
                t.read(in);
                read.put(name, t);
            }
            if (in.readInt() != END) throw new IOException("cut short");
        }
        for (var t : read.entrySet()) if (height(t.getKey()) ? sameLand : sameLand && sameSites) table(t.getKey()).addAll(t.getValue());
    }

    private static String configs(Path world, List<String> names) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (Path dir : new Path[]{FMLPaths.CONFIGDIR.get(), world.resolve("serverconfig")}) {
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> s = Files.walk(dir)) {
                for (Path p : s.filter(Files::isRegularFile).sorted().toList()) {
                    String rel = dir.relativize(p).toString().replace('\\', '/').toLowerCase(Locale.ROOT);
                    if (!rel.contains(".bak") && names.stream().anyMatch(rel::startsWith)) sb.append(rel).append(' ').append(hash(Files.readString(p, StandardCharsets.ISO_8859_1))).append('\n');
                }
            }
        }
        return sb.toString();
    }

    private static String packs(ServerLevel level, Path world) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String id : level.getServer().getPackRepository().getSelectedIds()) sb.append(id).append('\n');
        Path packs = world.resolve("datapacks");
        if (Files.isDirectory(packs)) try (Stream<Path> s = Files.walk(packs)) {
            for (Path p : s.filter(Files::isRegularFile).sorted().toList()) sb.append(packs.relativize(p)).append(stamp(p)).append('\n');
        }
        return sb.toString();
    }

    private static String stamp(Path p) throws IOException { return Files.isRegularFile(p) ? " " + Files.size(p) + " " + Files.getLastModifiedTime(p).toMillis() : " -"; }

    private static String hash(String s) {
        try {
            StringBuilder out = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) out.append(String.format("%02x", b));
            return out.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
