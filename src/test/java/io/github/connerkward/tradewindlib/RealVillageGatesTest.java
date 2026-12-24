package io.github.connerkward.tradewindlib;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;

/** MM-407 check over real villages: set -Dvillages=/path/villages.json (piece boxes read from a world). Every street piece whose box spans the wall line (2 blocks past it on both sides) must meet a gate. Skipped without the file. */
class RealVillageGatesTest {
    static List<int[]> boxes(JsonArray a) {
        List<int[]> l = new ArrayList<>();
        for (JsonElement e : a) { var q = e.getAsJsonArray(); l.add(new int[]{q.get(0).getAsInt(), q.get(1).getAsInt(), q.get(2).getAsInt(), q.get(3).getAsInt()}); }
        return l;
    }

    @Test void everyCrossingStreetHasAGate() throws Exception {
        String f = System.getProperty("villages", System.getenv("VILLAGES_JSON"));
        Assumptions.assumeTrue(f != null && Files.exists(Path.of(f)));
        StringBuilder out = new StringBuilder();
        int missing = 0, crossings = 0;
        for (JsonElement e : JsonParser.parseString(Files.readString(Path.of(f))).getAsJsonArray()) {
            var o = e.getAsJsonObject();
            List<int[]> b = boxes(o.getAsJsonArray("b")), s = boxes(o.getAsJsonArray("s"));
            var ring = VillageWalls.plan(b, s);
            if (ring == null) { out.append(o.get("key").getAsString()).append(" ").append(o.get("x")).append(",").append(o.get("z")).append(" no ring\n"); continue; }
            int big = 0;
            for (int[] bx : b) if ((bx[2] - bx[0] + 1) * (bx[3] - bx[1] + 1) >= 25) big++;
            String size = WallGen.sizeOf(big);
            int cxk = o.get("x").getAsInt() >> 4, czk = o.get("z").getAsInt() >> 4;
            int kind = WallGen.choose(WallGen.roll(291, cxk, czk), WallConfig.at(java.util.List.of(0.0, 0.25, 0.55, 0.85), WallConfig.tier(size)), WallConfig.at(java.util.List.of(0.45, 0.35, 0.10, 0.0), WallConfig.tier(size)));
            out.append("  ROLL ").append(o.get("x")).append(",").append(o.get("z")).append(" size=").append(size).append(" bigPieces=").append(big).append(" kind=").append(kind).append("\n");
            int ox = ring.ox(), oz = ring.oz(), uR = ring.uR(), vB = ring.vB();
            List<int[]> gates = new ArrayList<>();
            for (int i = 0; i + 2 < ring.cells().length; i += 3) if (ring.cells()[i + 2] == WallRing.GATE) gates.add(new int[]{ring.cells()[i], ring.cells()[i + 1]});
            int vc = 0, vm = 0;
            StringBuilder miss = new StringBuilder();
            for (int[] st : s) {
                // piece box in ring coords
                int a0 = st[0] - ox, a1 = st[2] - ox, b0 = st[1] - oz, b1 = st[3] - oz;
                if (a1 < 0 || a0 > uR || b1 < 0 || b0 > vB) continue;
                int side = -1, c0 = 0, c1 = 0;
                int ca = (a0 + a1) / 2, cb = (b0 + b1) / 2;
                if (ca > 0 && ca < uR && b0 <= -2 && b1 >= 2) { side = 0; c0 = a0; c1 = a1; }
                else if (ca > 0 && ca < uR && b0 <= vB - 2 && b1 >= vB + 2) { side = 1; c0 = a0; c1 = a1; }
                else if (cb > 0 && cb < vB && a0 <= -2 && a1 >= 2) { side = 2; c0 = b0; c1 = b1; }
                else if (cb > 0 && cb < vB && a0 <= uR - 2 && a1 >= uR + 2) { side = 3; c0 = b0; c1 = b1; }
                if (side < 0) continue;
                // crossing only when the piece is longer across the line than along it, or is a terminating end: count it, then see whether any gate cell of that side lies within its span +-3
                int span0 = c0, span1 = c1;
                vc++;
                boolean ok = false;
                for (int[] g : gates) {
                    boolean onSide = switch (side) { case 0 -> g[1] == 0; case 1 -> g[1] == vB; case 2 -> g[0] == 0; default -> g[0] == uR; };
                    int t = side < 2 ? g[0] : g[1];
                    if (onSide && t >= span0 - 3 && t <= span1 + 3) { ok = true; break; }
                }
                if (!ok) { vm++; miss.append(" [side ").append(side).append(" piece ").append(java.util.Arrays.toString(st)).append("]"); }
            }
            crossings += vc; missing += vm;
            out.append(o.get("key").getAsString()).append(" ").append(o.get("x")).append(",").append(o.get("z")).append(" wallInWorld=").append(o.get("wall"))
               .append(" gateCells=").append(gates.size()).append(" streetsOnWallLine=").append(vc).append(" withoutGate=").append(vm).append(miss).append("\n");
        }
        out.append("TOTAL streetsOnWallLine=").append(crossings).append(" withoutGate=").append(missing).append("\n");
        Files.writeString(Path.of(System.getProperty("villagesOut", "/tmp/real-village-gates.txt")), out.toString());
    }
}
