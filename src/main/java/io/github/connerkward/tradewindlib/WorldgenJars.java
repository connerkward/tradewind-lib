// Conner Ward via Opus 5.6 2026
package io.github.connerkward.tradewindlib;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Which mods can change where land, structures and cities are, and what is in them (MM-D777 step 6). Saved answers used to be thrown away when any jar in the
 * mods folder changed; of the 186 in the full pack 65 have nothing to do with world generation. A jar counts when it carries world generation data or a class
 * that names the game's world generation, and then all of it counts (its helper classes matter too), by content: the same content built again is the same.
 * Scanning 186 jars takes a few seconds, so results are kept in a file by name, size and time.
 *
 * <p>The same class is in caravan-roads, lostcities-fixes and tradewind-lib (the first two do not need the library); change all three.
 */
public final class WorldgenJars {
    private WorldgenJars() {}

    private static final Pattern DATA = Pattern.compile("(^|/)(worldgen|structures?|dimension|dimension_type|noise_settings)/");
    private static final byte[][] NAMES = {"world/level/levelgen/".getBytes(StandardCharsets.US_ASCII), "world.level.levelgen.".getBytes(StandardCharsets.US_ASCII),
            "worldgen".getBytes(StandardCharsets.US_ASCII), "structure_set".getBytes(StandardCharsets.US_ASCII)};

    /** One line per jar that can matter, without file names or dates; {@code own}: jar name prefix -> fixed text, for a mod that states its own rules version. */
    public static String of(Path mods, Path cache, Map<String, String> own) throws IOException {
        Map<String, String> known = new HashMap<>(), now = new TreeMap<>();
        if (Files.isRegularFile(cache)) for (String l : Files.readAllLines(cache)) { int t = l.lastIndexOf('\t'); if (t > 0) known.put(l.substring(0, t), l.substring(t + 1)); }
        TreeSet<String> out = new TreeSet<>();
        List<Path> jars;
        try (Stream<Path> s = Files.list(mods)) { jars = s.filter(p -> p.toString().endsWith(".jar")).sorted().toList(); }
        for (Path p : jars) {
            String name = p.getFileName().toString(), fixed = null;
            for (var e : own.entrySet()) if (name.startsWith(e.getKey())) fixed = e.getKey() + e.getValue();
            String key = name + " " + Files.size(p) + " " + Files.getLastModifiedTime(p).toMillis(), v = known.get(key);
            if (fixed != null) { out.add(fixed); if (v != null) now.put(key, v); continue; }   // kept for a caller that does not fix it, or both scan it at every start
            if (v == null) try (InputStream in = Files.newInputStream(p)) { v = scan(in); }
            now.put(key, v);
            if (!v.equals("-")) out.add(v);
        }
        if (!now.equals(known)) {
            StringBuilder sb = new StringBuilder();
            now.forEach((k, v) -> sb.append(k).append('\t').append(v).append('\n'));
            Files.createDirectories(cache.getParent());
            Files.writeString(cache, sb);
        }
        return String.join("\n", out);
    }

    /** "-" when nothing in the jar has to do with world generation, else a sum over its contents. */
    static String scan(InputStream jar) throws IOException {
        boolean[] hit = new boolean[1];
        TreeSet<String> entries = new TreeSet<>();
        walk(new ZipInputStream(jar), "", entries, hit);
        if (!hit[0]) return "-";
        CRC32 a = new CRC32();
        java.util.zip.Adler32 b = new java.util.zip.Adler32();
        for (String e : entries) { byte[] x = (e + "\n").getBytes(StandardCharsets.UTF_8); a.update(x); b.update(x); }
        return entries.size() + ":" + Long.toHexString(a.getValue()) + Long.toHexString(b.getValue());
    }

    private static void walk(ZipInputStream z, String in, TreeSet<String> entries, boolean[] hit) throws IOException {
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            String n = e.getName();
            if (e.isDirectory() || n.startsWith("assets/") || n.startsWith("META-INF/") && !n.endsWith(".jar") && !n.endsWith(".zip") || n.endsWith(".png") || n.endsWith(".md")) continue;
            byte[] c = z.readAllBytes();
            if (n.endsWith(".jar") || n.endsWith(".zip")) { walk(new ZipInputStream(new ByteArrayInputStream(c)), in + n + "!", entries, hit); continue; }
            CRC32 crc = new CRC32();
            crc.update(c);
            entries.add(in + n + " " + Long.toHexString(crc.getValue()));
            if (!hit[0]) hit[0] = n.endsWith(".class") ? names(c) : DATA.matcher(n).find();
        }
    }

    private static boolean names(byte[] c) {
        for (byte[] w : NAMES) {
            outer:
            for (int i = 0, end = c.length - w.length; i <= end; i++) {
                if (c[i] != w[0]) continue;
                for (int j = 1; j < w.length; j++) if (c[i + j] != w[j]) continue outer;
                return true;
            }
        }
        return false;
    }
}
