package io.github.connerkward.tradewindlib;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Pure decision logic of the major-structure spacing rule (deterministic: depends only on placements, never on what already generated). */
public final class MajorSpacing {
    private MajorSpacing() {}

    /** A major structure set's potential start: priority (lower wins), salt (lower wins on a tie), id (final tie-break). */
    public record Entry(int priority, int salt, String id, boolean underground) {
        /** True when this entry wins a contest against o. */
        public boolean beats(Entry o) {
            if (priority != o.priority) return priority < o.priority;
            if (salt != o.salt) return salt < o.salt;
            return id.compareTo(o.id) < 0;
        }
    }

    public record Rival(Entry entry, int chunkDistance) {}

    /** Index of the first pattern that matches id (find), or -1. */
    public static int priority(List<Pattern> majors, String id) {
        for (int i = 0; i < majors.size(); i++) if (majors.get(i).matcher(id).find()) return i;
        return -1;
    }

    public static int minDistance(Entry a, Entry b, int surfaceChunks, int undergroundChunks) {
        return (a.underground() || b.underground()) ? undergroundChunks : surfaceChunks;
    }

    /** Veto the own start when any rival that wins sits closer (Chebyshev chunks) than the minimum distance. */
    public static boolean veto(Entry own, List<Rival> rivals, int surfaceChunks, int undergroundChunks) {
        return blocker(own, rivals, surfaceChunks, undergroundChunks) != null;
    }

    /** The first rival that vetoes the own start (so the log can name the pair), or null. */
    public static Rival blocker(Entry own, List<Rival> rivals, int surfaceChunks, int undergroundChunks) {
        for (Rival r : rivals) {
            if (r.chunkDistance() < minDistance(own, r.entry(), surfaceChunks, undergroundChunks) && r.entry().beats(own)) return r;
        }
        return null;
    }

    public static List<Pattern> compile(List<? extends String> regexes) {
        List<Pattern> out = new ArrayList<>();
        for (String s : regexes) {
            try { out.add(Pattern.compile(s)); } catch (RuntimeException e) { out.add(Pattern.compile("(?!)")); }
        }
        return out;
    }
}
