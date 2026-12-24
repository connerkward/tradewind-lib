package io.github.connerkward.tradewindlib;

import io.github.connerkward.tradewindlib.BridgeKit.*;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/** Look-development helper, skipped unless BK_OUT is set: writes a landmark and an ordinary bridge over the same stream as JSON for tools/bridge-kit/scene.py. */
class BridgeKitDumpTest {
    record Scene(String name, int water, int bank, Use use, double grand, String palette) {}

    @Test void dump() throws Exception {
        String out = System.getenv("BK_OUT");
        Assumptions.assumeTrue(out != null);
        Files.createDirectories(Path.of(out));
        Scene[] scenes = {new Scene("w3", 3, 0, Use.FOOT, .3, "plains"), new Scene("w6", 6, 0, Use.FOOT, .4, "plains"), new Scene("w8taiga", 8, 1, Use.FOOT, .3, "ctov_taiga"),
                new Scene("w14", 14, 1, Use.FOOT, .5, "plains"), new Scene("w22", 22, 1, Use.FOOT, .6, "plains"), new Scene("horse10", 10, 1, Use.HORSE, .7, "plains"),
                new Scene("desert12", 12, 1, Use.FOOT, .5, "desert"), new Scene("w14b", 14, 0, Use.FOOT, .2, "ctov_savanna")};
        for (Scene sc : scenes) {
            int[] top = BridgeKitTest.crossing(sc.water(), sc.bank(), 14);
            Palette p = BridgeKitTest.pal(sc.palette());
            BridgeKit.Result lm = BridgeKit.build(new Request(top, p, sc.grand(), sc.use(), Role.LANDMARK, null, 3, 0, 0, 0));
            BridgeKit.Result od = BridgeKit.build(new Request(top, p, sc.grand(), sc.use(), Role.ORDINARY, lm.style(), 3, 0, 0, 0));
            write(Path.of(out, sc.name() + "_lm.json"), top, lm);
            write(Path.of(out, sc.name() + "_od.json"), top, od);
            System.out.println(sc.name() + " landmark " + lm.form() + " clear " + lm.clear() + " | ordinary " + od.form() + " clear " + od.clear() + " " + (od.ok() ? "" : od.refusal()));
        }
    }

    static void write(Path f, int[] top, BridgeKit.Result r) throws Exception {
        StringBuilder sb = new StringBuilder("{\"form\":\"" + r.form() + "\",\"clear\":" + r.clear() + ",\"top\":[");
        for (int i = 0; i < top.length; i++) sb.append(i > 0 ? "," : "").append(top[i]);
        sb.append("],\"cells\":[");
        boolean[] first = {true};
        r.grid().each((u, s, y, c) -> {
            if (!first[0]) sb.append(',');
            first[0] = false;
            sb.append("[").append(u).append(',').append(s).append(',').append(y).append(",\"").append(c.id()).append("\",\"").append(c.props()).append("\"]");
        });
        Files.writeString(f, sb.append("]}").toString());
    }
}
