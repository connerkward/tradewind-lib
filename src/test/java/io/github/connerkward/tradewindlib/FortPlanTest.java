package io.github.connerkward.tradewindlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FortPlanTest {
    @BeforeAll
    static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    static final int[] BOUNDS = {-120, -120, 120, 120};

    /** Rolling hills with a lake. */
    record Hills(double steep, double a, double b, int lx, int lz, int lr) implements FortPlan.Land {
        public int ground(int x, int z) {
            double y = 70 + steep * (Math.sin(x / 23.0 + a) * 4 + Math.cos(z / 19.0 + b) * 4 + Math.sin((x + z) / 41.0) * 5), lake = Math.hypot(x - lx, z - lz) - lr;
            return (int) Math.floor(lake < 0 ? 60 : lake < 8 ? Math.min(y, 62 + lake * (y - 62) / 8) : y);
        }
        public boolean wet(int x, int z) { return ground(x, z) < 62; }
    }

    static List<int[]> village(Random r, int n, int spread, FortPlan.Land l) {
        List<int[]> out = new ArrayList<>();
        for (int k = 0; k < 400 && out.size() < n; k++) {
            int x = (int) (r.nextGaussian() * spread), z = (int) (r.nextGaussian() * spread), w = 6 + r.nextInt(6), d = 6 + r.nextInt(6);
            if (Math.abs(x) > 70 || Math.abs(z) > 70 || l.wet(x, z) || l.wet(x + w, z + d) || !FortPlan.free(out, x + w / 2, z + d / 2, 8) || Math.abs(x + w / 2) < 6 || Math.abs(z + d / 2) < 6) continue;
            out.add(new int[]{x, z, x + w, z + d});
        }
        return out;
    }

    static List<int[]> streets(int reach) {
        List<int[]> s = new ArrayList<>();
        for (int k = -reach; k < reach; k += 16) { s.add(new int[]{k, -2, k + 15, 2}); s.add(new int[]{-2, k, 2, k + 15}); }
        return s;
    }

    /** A house set aside as too far out ({@link VillageWalls#core}) may still lie where the round line runs: then it is walled in, or the line leaves a gap for it. */
    @Test
    void theLineRunsThroughNoHouse() {
        int made = 0, apart = 0, hit = 0;
        for (int t = 0; t < 1500; t++) {
            Random r = new Random(t);
            Hills l = new Hills(r.nextDouble(), r.nextDouble() * 6, r.nextDouble() * 6, 200, 200, 0);
            List<int[]> all = village(r, 8 + r.nextInt(24), 16 + r.nextInt(20), l);
            if (all.size() < 3) continue;
            List<int[]> core = VillageWalls.core(all, VillageWalls.MARGIN, VillageWalls.MAX_SIDE_GROWN), others = new ArrayList<>(all);
            others.removeAll(core);
            if (others.isEmpty()) continue;
            apart++;
            FortPlan p = FortPlan.of(core, streets(32), others, l, 1 + t % 4, false, BOUNDS, t);
            if (p == null) continue;
            made++;
            boolean through = false;
            for (FortPlan.Loop o : p.loops) for (int i = 0; i < o.length(); i++) if (!o.gap[i]) for (int[] h : all) through |= o.x[i] >= h[0] && o.x[i] <= h[2] && o.z[i] >= h[1] && o.z[i] <= h[3];
            if (through) hit++;
        }
        System.out.println("palisades with houses set aside: " + made + " of " + apart + ", through a house " + hit);
        assertTrue(made > 20, "only " + made);
        assertEquals(0, hit);
    }

    /** What Growing Villages keeps its houses off: every post, and little beside them. */
    @Test
    void theGroundItTakesHoldsEveryPostAndLittleElse() {
        int made = 0;
        for (int t = 0; t < 120; t++) {
            Random r = new Random(t);
            Hills l = new Hills(r.nextDouble(), r.nextDouble() * 6, r.nextDouble() * 6, 200, 200, 0);
            List<int[]> houses = village(r, 6 + r.nextInt(16), 20, l);
            FortPlan p = houses.size() < 3 ? null : FortPlan.of(houses, streets(32), List.of(), l, 1 + t % 4, false, BOUNDS, t);
            if (p == null) continue;
            made++;
            List<int[]> g = p.ground();
            for (FortPlan.Loop o : p.loops) for (int i = 0; i < o.length(); i++) if (!o.gap[i]) {
                int at = i;
                assertTrue(g.stream().anyMatch(b -> o.x[at] >= b[0] && o.x[at] <= b[2] && o.z[at] >= b[1] && o.z[at] <= b[3]), "a post outside its ground, case " + t);
                if (IntStream.range(0, o.length()).anyMatch(k -> o.gap[k])) continue;      // a stretch in the water has no box
                int[] b = g.get(i / FortPlan.RUN);
                assertTrue(o.x[i] >= b[0] && o.x[i] <= b[2] && o.z[i] >= b[1] && o.z[i] <= b[3], "not in the order of the line, case " + t);
            }
            assertTrue(g.stream().allMatch(b -> b[2] - b[0] < 24 && b[3] - b[1] < 24), "a box that takes more than the wall, case " + t);
        }
        assertTrue(made > 80, "made " + made);
    }

    @Test
    void everyWallIsOneClosedLineRoundTheHouses() {
        int made = 0, forts = 0, towers = 0, walks = 0, up = 0;
        for (int t = 0; t < 600; t++) {
            Random r = new Random(t);
            Hills l = new Hills(r.nextDouble() * 1.6, r.nextDouble() * 6, r.nextDouble() * 6, r.nextInt(160) - 80, r.nextInt(160) - 80, r.nextInt(40));
            List<int[]> houses = village(r, 4 + r.nextInt(24), 14 + r.nextInt(18), l);
            if (houses.size() < 3) continue;
            int stage = 1 + t % 4;
            FortPlan p = FortPlan.of(houses, streets(16 + 16 * r.nextInt(4)), List.of(), l, stage, r.nextBoolean(), BOUNDS, t);
            if (p == null) continue;
            made++;
            if (p.fort != null) forts++;
            for (FortPlan.Loop o : p.loops) for (int i = 0, n = o.length(); i < n; i++) {
                int j = (i + 1) % n;
                assertEquals(1, Math.abs(o.x[i] - o.x[j]) + Math.abs(o.z[i] - o.z[j]), "a hole in the line, case " + t);
                for (int[] h : houses) assertFalse(o.x[i] >= h[0] && o.x[i] <= h[2] && o.z[i] >= h[1] && o.z[i] <= h[3], "the line runs through a house, case " + t);
                if (o.deck[i]) {
                    walks++;
                    assertTrue(o.h2[i] / 2.0 - o.g[i] - 1 >= 2.5, "headroom under the walkway, case " + t);
                    if (o.deck[j]) assertTrue(Math.abs(o.h2[i] - o.h2[j]) <= 2, "a step in the walkway of " + (o.h2[i] - o.h2[j]) + " half blocks, case " + t);
                }
            }
            for (int[] h : houses) assertTrue(p.inside(0, h[0], h[1]) && p.inside(0, h[2], h[3]), "a house outside, case " + t);
            for (FortPlan.Node n : p.nodes) {
                if (n.kind() == FortPlan.TOWER || n.kind() == FortPlan.BLOCKHOUSE) towers++;
                if (n.kind() != FortPlan.GATE) assertTrue(FortPlan.free(houses, n.x(), n.z(), n.half()), "a tower in a house, case " + t);
            }
            up += p.ramps.size();
            int[] b = p.box();
            assertTrue(b[0] >= BOUNDS[0] && b[1] >= BOUNDS[1] && b[2] <= BOUNDS[2] && b[3] <= BOUNDS[3], "beyond the bounds, case " + t);
            assertArrayEquals(p.save(), FortPlan.load(p.save()).save());
        }
        System.out.println("walls " + made + ", forts " + forts + ", towers " + towers + ", walkway " + walks + ", ways up " + up);
        assertTrue(made > 450 && forts > 60 && towers > 600 && walks > 40000 && up > 400);
    }

    @Test
    void anEvenVillageGetsARoundLine() {
        FortPlan p = FortPlan.of(List.of(new int[]{-20, -20, -10, -10}, new int[]{10, 10, 20, 20}, new int[]{-20, 10, -10, 20}, new int[]{10, -20, 20, -10}), List.of(), List.of(), new Hills(0, 0, 0, 300, 300, 1), 1, false, BOUNDS, 1);
        double lo = 1e9, hi = 0;
        FortPlan.Loop o = p.loops.get(0);
        for (int i = 0; i < o.length(); i++) { double q = Math.hypot(o.x[i], o.z[i]); lo = Math.min(lo, q); hi = Math.max(hi, q); }
        assertTrue(hi / lo < 1.25, "between " + lo + " and " + hi + " from the middle");
    }

    @Test
    void everyVillageStyleGivesWood() {
        for (String v : new String[]{"plains", "desert", "savanna", "taiga", "snowy", "jungle", "swamp", "badlands", "mountain"}) {
            Patch w = new Patch(new Hills(0.4, 1, 2, 300, 300, 1), List.of());
            FortPlan p = FortPlan.of(village(new Random(3), 12, 20, w.land), List.of(), List.of(), w.land, 4, true, BOUNDS, 3);
            assertDoesNotThrow(() -> FortBuild.build(p, FortBuild.Wood.of("minecraft:village_" + v), w), v);
            assertTrue(w.blocks.values().stream().noneMatch(s -> s.is(Blocks.COBBLESTONE)), v);
        }
    }

    /** Twice the height one stands at in column x, z near half (up a block, down three), or MIN when there is no room; ladders do not count. */
    static int stand(Patch w, int x, int z, int half) {
        for (int h = half + 2; h >= half - 6; h--) {
            int y = Math.floorDiv(h - 1, 2);
            if (top(w, x, y, z) != h) continue;
            boolean free = true;
            for (int q = y + 1; q <= Math.floorDiv(h + 3, 2) && free; q++) free = top(w, x, q, z) == Integer.MIN_VALUE;
            if (free) return h;
        }
        return Integer.MIN_VALUE;
    }

    /** Twice the height of the top of this block, MIN when one walks through it. */
    static int top(Patch w, int x, int y, int z) {
        BlockState s = w.blocks.get(Patch.k(x, y, z));
        if (s == null) return y <= w.ground(x, z) ? 2 * y + 2 : Integer.MIN_VALUE;
        if (s.is(Blocks.LADDER) || s.is(Blocks.LANTERN)) return Integer.MIN_VALUE;
        if (s.getBlock() instanceof net.minecraft.world.level.block.FenceBlock) return 2 * y + 3;
        if (s.getBlock() instanceof net.minecraft.world.level.block.SlabBlock && s.getValue(net.minecraft.world.level.block.SlabBlock.TYPE) == net.minecraft.world.level.block.state.properties.SlabType.BOTTOM) return 2 * y + 1;
        return 2 * y + 2;
    }

    /** From the village up on every walkway without a ladder, so guards get there too. */
    @Test
    void theWalkwaysAreReachedOnFoot() {
        int cells = 0, lost = 0, ringCells = 0, ringLost = 0, told = 0, gates = 0, shut = 0;
        for (int t = 0; t < 240; t++) {
            Random r = new Random(1000 + t);
            Hills l = new Hills(r.nextDouble() * 1.3, r.nextDouble() * 6, r.nextDouble() * 6, r.nextInt(160) - 80, r.nextInt(160) - 80, r.nextInt(40));
            List<int[]> houses = village(r, 6 + r.nextInt(20), 14 + r.nextInt(16), l);
            if (houses.size() < 3) continue;
            List<int[]> streets = streets(16 + 16 * r.nextInt(4));
            FortPlan p = FortPlan.of(houses, streets, List.of(), l, 2 + t % 3, true, BOUNDS, t);
            if (p == null) continue;
            Patch w = new Patch(l, streets);
            FortBuild.build(p, FortBuild.Wood.of(Blocks.OAK_LOG), w);
            Map<Long, Integer> seen = new HashMap<>();
            java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
            q.add(new int[]{0, 0, 2 * l.ground(0, 0) + 2});
            for (FortPlan.Node n : p.nodes) if (n.kind() == FortPlan.GATE && n.loop() == 0) q.add(new int[]{n.x() - 5 * n.nx(), n.z() - 5 * n.nz(), 2 * w.ground(n.x() - 5 * n.nx(), n.z() - 5 * n.nz()) + 2});   // the hills of this test have cliffs in the middle of a village
            int[] b = p.box();
            while (!q.isEmpty()) {
                int[] c = q.poll();
                if (seen.putIfAbsent(Patch.k(c[0], c[2], c[1]), 1) != null) continue;
                for (int[] e : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = c[0] + e[0], z = c[1] + e[1];
                    if (x < b[0] || z < b[1] || x > b[2] || z > b[3]) continue;
                    int h = stand(w, x, z, c[2]);
                    if (h != Integer.MIN_VALUE) q.add(new int[]{x, z, h});
                }
            }
            for (int k = 0; k < p.loops.size(); k++) {
                FortPlan.Loop o = p.loops.get(k);
                StringBuilder where = new StringBuilder();
                int miss = 0, all = 0;
                for (int i = 0; i < o.length(); i++) {
                    if (!o.deck[i]) continue;
                    boolean hit = false;
                    for (int dx = -2; dx <= 2 && !hit; dx++) for (int dz = -2; dz <= 2 && !hit; dz++) for (int h = o.h2[i] - 2; h <= o.h2[i] + 2 && !hit; h++) hit = seen.containsKey(Patch.k(o.x[i] + dx, h, o.z[i] + dz));
                    all++;
                    if (!hit) { miss++; if (where.length() < 60) where.append(o.x[i]).append(',').append(o.z[i]).append(' '); }
                }
                if (k == 0) { cells += all; lost += miss; } else { ringCells += all; ringLost += miss; }
                if (miss > 12 && told++ < 40) System.out.println("case " + t + " loop " + k + " stage " + p.stage + ": " + miss + " of " + all + " not reached: " + where + " ways up " + p.ramps.stream().map(q2 -> q2[0] + ":" + q2[1]).toList() + " nodes " + p.nodes.stream().filter(q2 -> q2.loop() >= 0).map(q2 -> q2.kind() + ":" + q2.loop() + ":" + q2.at() + "@" + q2.x() + "," + q2.z()).toList());
            }
            for (FortPlan.Node n : p.nodes) if (n.kind() == FortPlan.GATE) { gates++; boolean hit = false; for (int h = 2 * n.floor() - 3; h <= 2 * n.floor() + 3; h++) hit |= seen.containsKey(Patch.k(n.x(), h, n.z())); if (!hit) { shut++; System.out.println("case " + t + " gate " + n + " not reached; walker saw " + seen.size() + ", steep " + l.steep()); } }
        }
        System.out.println("on foot: walkway " + cells + " lost " + lost + ", forts " + ringCells + " lost " + ringLost + ", gates " + gates + " shut " + shut);
        assertTrue(lost < cells * 0.01 && ringLost < ringCells * 0.01 && shut == 0, "walkway lost " + lost + " of " + cells + ", in forts " + ringLost + " of " + ringCells + ", gates " + shut + " of " + gates);
    }

    /** A world of its own: a height per column and what was put on it. */
    static final class Patch implements FortBuild.Out {
        final Map<Long, BlockState> blocks = new HashMap<>();
        final FortPlan.Land land; final List<int[]> streets;
        Patch(FortPlan.Land l, List<int[]> s) { land = l; streets = s; }
        static long k(int x, int y, int z) { return net.minecraft.core.BlockPos.asLong(x, y, z); }
        public boolean in(int x, int z) { return true; }
        public int ground(int x, int z) { return land.ground(x, z); }
        public void put(int x, int y, int z, BlockState s) { if (y > ground(x, z) || s.is(Blocks.DIRT_PATH)) blocks.put(k(x, y, z), s); }
        public void down(int x, int y, int z, BlockState s) { for (int q = y; q > ground(x, z); q--) blocks.put(k(x, q, z), s); }
        public void clear(int x, int y, int z) { blocks.remove(k(x, y, z)); }
        public boolean road(int x, int z) { return !FortPlan.free(streets, x, z, 0); }
    }

    /** With -Dfort.out=<folder>: one structure file per stage, to look at in tools/town-view. */
    @Test
    void lookAtIt() throws Exception {
        String dir = System.getenv("FORT_OUT");
        if (dir == null) return;
        Hills l = new Hills(0.55, 1, 2, -62, 30, 26);
        Random r = new Random(7);
        List<int[]> houses = village(r, 16, 20, l), streets = streets(48);
        for (int stage = 1; stage <= 4; stage++) {
            FortPlan p = FortPlan.of(houses, streets, List.of(), l, stage, stage >= 2, BOUNDS, 5);
            Patch w = new Patch(l, streets);
            FortBuild.build(p, stage == 2 ? FortBuild.Wood.of(Blocks.SPRUCE_LOG) : FortBuild.Wood.of(Blocks.OAK_LOG), w);
            for (int[] h : houses) for (int x = h[0]; x <= h[2]; x++) for (int z = h[1]; z <= h[3]; z++) for (int y = 1; y <= 5; y++) w.blocks.put(Patch.k(x, l.ground(h[0], h[1]) + y, z), (y == 5 ? Blocks.SPRUCE_PLANKS : Blocks.WHITE_TERRACOTTA).defaultBlockState());
            int[] b = p.box();
            for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
                int g = l.ground(x, z);
                for (int y = g; y > g - 4; y--) if (!w.blocks.containsKey(Patch.k(x, y, z))) w.blocks.put(Patch.k(x, y, z), (y < g || l.wet(x, z) ? Blocks.DIRT : w.road(x, z) ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK).defaultBlockState());
                for (int y = g + 1; y < 62; y++) w.blocks.put(Patch.k(x, y, z), Blocks.WATER.defaultBlockState());
            }
            write(w.blocks, java.nio.file.Path.of(dir, "stage" + stage + ".nbt"));
        }
    }

    static void write(Map<Long, BlockState> blocks, java.nio.file.Path to) throws Exception {
        int[] lo = {9999, 9999, 9999}, hi = {-9999, -9999, -9999};
        for (long k : blocks.keySet()) { var q = net.minecraft.core.BlockPos.of(k); int[] v = {q.getX(), q.getY(), q.getZ()}; for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], v[i]); hi[i] = Math.max(hi[i], v[i]); } }
        ListTag pal = new ListTag(), list = new ListTag(), size = new ListTag();
        Map<BlockState, Integer> idx = new HashMap<>();
        for (var e : blocks.entrySet()) {
            Integer s = idx.get(e.getValue());
            if (s == null) { idx.put(e.getValue(), s = idx.size()); pal.add(NbtUtils.writeBlockState(e.getValue())); }
            var q = net.minecraft.core.BlockPos.of(e.getKey());
            CompoundTag c = new CompoundTag(); ListTag pos = new ListTag();
            pos.add(IntTag.valueOf(q.getX() - lo[0])); pos.add(IntTag.valueOf(q.getY() - lo[1])); pos.add(IntTag.valueOf(q.getZ() - lo[2]));
            c.put("pos", pos); c.putInt("state", s); list.add(c);
        }
        for (int i = 0; i < 3; i++) size.add(IntTag.valueOf(hi[i] - lo[i] + 1));
        CompoundTag t = new CompoundTag();
        t.put("palette", pal); t.put("blocks", list); t.put("size", size); t.put("entities", new ListTag()); t.putInt("DataVersion", 3955);
        NbtIo.writeCompressed(t, to);
    }
}
