package io.github.connerkward.tradewindlib.streams;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.BufferedInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Streams plan read from SR's own plate files {@code <world>/streamsreflowing/minecraft_overworld/r.<px>.<pz>.srn}: big-endian int magic 0x53524E31 ("SRN1"),
 * int version (29-33), long seed, int segment count, then per segment 10 doubles (x0 z0 y0 hw0 x1 z1 y1 hw1 flow0 flow1). A plate is 768 blocks. Independent of SR's
 * obfuscated class names, and valid only for plates SR has built (at structure_starts it has: it defers that status until the plates are ready).
 */
public final class SrFile implements StreamsPlan {
    public static final int PLATE = 768;
    private final Path dir;
    private final Map<Long, Plate> plates = new ConcurrentHashMap<>();

    public SrFile(Path srDir) { this.dir = srDir; }

    /** a plate: its segments and a 16-block hash of the segment indices */
    static final class Plate {
        final double[][] s;                  // [n][8]
        final Map<Long, int[]> grid = new HashMap<>();
        Plate(double[][] s) {
            this.s = s;
            Map<Long, List<Integer>> g = new HashMap<>();
            for (int i = 0; i < s.length; i++) {
                int x0 = (int) Math.floor(Math.min(s[i][0], s[i][4]) - 3) >> 4, x1 = (int) Math.floor(Math.max(s[i][0], s[i][4]) + 3) >> 4;
                int z0 = (int) Math.floor(Math.min(s[i][1], s[i][5]) - 3) >> 4, z1 = (int) Math.floor(Math.max(s[i][1], s[i][5]) + 3) >> 4;
                for (int cx = x0; cx <= x1; cx++) for (int cz = z0; cz <= z1; cz++) g.computeIfAbsent(((long) cx << 32) ^ (cz & 0xFFFFFFFFL), k -> new ArrayList<>()).add(i);
            }
            for (var e : g.entrySet()) grid.put(e.getKey(), e.getValue().stream().mapToInt(Integer::intValue).toArray());
        }
    }

    static double[][] read(Path f) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(f), 1 << 16))) {
            if (in.readInt() != 0x53524E31) throw new IOException("not an SRN1 file: " + f);
            in.readInt(); in.readLong();
            int n = in.readInt();
            double[][] s = new double[n][8];
            for (int i = 0; i < n; i++) {
                double[] r = new double[10];
                for (int k = 0; k < 10; k++) r[k] = in.readDouble();
                System.arraycopy(r, 0, s[i], 0, 8);
            }
            return s;
        }
    }

    private Plate plate(int px, int pz) {
        long k = ((long) px << 32) ^ (pz & 0xFFFFFFFFL);
        Plate p = plates.get(k);
        if (p != null) return p;
        Path f = dir.resolve("r." + px + "." + pz + ".srn");
        if (!Files.isRegularFile(f)) return null;
        try { p = new Plate(read(f)); } catch (IOException | RuntimeException e) { return null; }
        plates.put(k, p);
        return p;
    }

    private List<Plate> touching(int minX, int minZ, int maxX, int maxZ) {
        List<Plate> out = new ArrayList<>();
        for (int px = Math.floorDiv(minX, PLATE); px <= Math.floorDiv(maxX, PLATE); px++)
            for (int pz = Math.floorDiv(minZ, PLATE); pz <= Math.floorDiv(maxZ, PLATE); pz++) { Plate p = plate(px, pz); if (p != null) out.add(p); }
        return out;
    }

    @Override public boolean ready(int minX, int minZ, int maxX, int maxZ) {
        int need = (Math.floorDiv(maxX, PLATE) - Math.floorDiv(minX, PLATE) + 1) * (Math.floorDiv(maxZ, PLATE) - Math.floorDiv(minZ, PLATE) + 1);
        return touching(minX, minZ, maxX, maxZ).size() == need;
    }

    @Override public boolean waterWithin(int minX, int minZ, int maxX, int maxZ, int pad, int minY) {
        for (Plate p : touching(minX - pad - 4, minZ - pad - 4, maxX + pad + 4, maxZ + pad + 4)) for (double[] s : p.s) {
            if (Math.max(s[2], s[6]) < minY - 3) continue;
            double hw = Math.max(s[3], s[7]);
            for (int t = 0; t <= 1; t++) {
                double x = t == 0 ? s[0] : s[4], z = t == 0 ? s[1] : s[5];
                if (x >= minX - pad - hw && x <= maxX + pad + hw && z >= minZ - pad - hw && z <= maxZ + pad + hw) return true;
            }
        }
        return false;
    }

    @Override public List<Falls.Fall> falls(int minX, int minZ, int maxX, int maxZ) {
        List<Falls.Seg> segs = new ArrayList<>();
        for (Plate p : touching(minX - 64, minZ - 64, maxX + 64, maxZ + 64)) for (double[] s : p.s)
            segs.add(new Falls.Seg(s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7]));
        List<Falls.Fall> out = new ArrayList<>();
        for (Falls.Fall f : Falls.find(segs)) if (f.x() >= minX && f.x() <= maxX && f.z() >= minZ && f.z() <= maxZ) out.add(f);
        return out;
    }

    @Override public Cell cell(int x, int z) {
        Plate p = plate(Math.floorDiv(x, PLATE), Math.floorDiv(z, PLATE));
        if (p == null) return null;
        int[] ids = p.grid.get(((long) (x >> 4) << 32) ^ ((z >> 4) & 0xFFFFFFFFL));
        if (ids == null) return null;
        Cell best = null; double bd = Double.MAX_VALUE;
        for (int i : ids) {
            double[] s = p.s[i];
            double dx = s[4] - s[0], dz = s[5] - s[1], l2 = dx * dx + dz * dz;
            double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x + 0.5 - s[0]) * dx + (z + 0.5 - s[1]) * dz) / l2));
            double qx = s[0] + dx * t, qz = s[1] + dz * t, d = Math.hypot(x + 0.5 - qx, z + 0.5 - qz);
            double hw = s[3] + (s[7] - s[3]) * t;
            if (d <= hw + 0.5 && d < bd) { bd = d; double l = Math.sqrt(l2); best = new Cell(s[2] + (s[6] - s[2]) * t, hw, l == 0 ? 0 : dx / l, l == 0 ? 0 : dz / l); }
        }
        return best;
    }

    @Override public String name() { return "SrFile(" + dir + ")"; }
}
