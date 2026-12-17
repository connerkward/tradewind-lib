// Conner Ward via Sonnet 5.5 2026
package io.github.connerkward.tradewindlib;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/** Calibration helper, skipped unless KB_IN is set: reads "x z" lines, writes "x z noise gain" with the world's tectonic:blend_alpha noise (KB_SEED, default 291). */
class KeepBlendDumpTest {
    @Test void dump() throws Exception {
        String in = System.getenv("KB_IN");
        Assumptions.assumeTrue(in != null);
        var noise = KeepBlend.noise(Long.parseLong(System.getenv().getOrDefault("KB_SEED", "291")));
        List<String> out = new ArrayList<>();
        for (String l : Files.readAllLines(Path.of(in))) {
            String[] p = l.trim().split("\\s+"); if (p.length < 2) continue;
            int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
            String v = "" + noise.getValue((x >> 2 << 2) * 0.4, 0, (z >> 2 << 2) * 0.4);
            if (System.getenv("KB_SCAN") != null)   // variants: +2 cell centre, -2, exact block, scale 0.5
                v += " " + noise.getValue(((x >> 2 << 2) + 2) * 0.4, 0, ((z >> 2 << 2) + 2) * 0.4) + " " + noise.getValue(((x >> 2 << 2) - 2) * 0.4, 0, ((z >> 2 << 2) - 2) * 0.4)
                        + " " + noise.getValue(x * 0.4, 0, z * 0.4) + " " + noise.getValue((x >> 2 << 2) * 0.5, 0, (z >> 2 << 2) * 0.5) + " " + noise.getValue((x >> 2 << 2) * 0.3, 0, (z >> 2 << 2) * 0.3);
            out.add(x + " " + z + " " + v);
        }
        Files.write(Path.of(System.getenv("KB_OUT")), out);
    }
}
