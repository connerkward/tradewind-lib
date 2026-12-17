package io.github.connerkward.tradewindlib;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Compiled majorStructureSpacing regexes plus a per-structure-id priority cache. Immutable apart from the cache; thread-safe. */
public final class MajorMatcher {
    private final List<Pattern> patterns;
    private final Map<String, Integer> cache = new ConcurrentHashMap<>();
    private final List<String> source;

    private static volatile MajorMatcher current;

    private MajorMatcher(List<String> source) {
        this.source = source;
        this.patterns = MajorSpacing.compile(source);
    }

    /** The matcher for this config list; recompiled only when the list's contents change. */
    public static MajorMatcher of(List<? extends String> regexes) {
        MajorMatcher m = current;
        if (m != null && m.source.equals(regexes)) return m;
        m = new MajorMatcher(List.copyOf(regexes));
        current = m;
        return m;
    }

    /** Same result as {@link MajorSpacing#priority} on the compiled patterns, cached per id; -1 (not major) for an exempt id. */
    public int priority(String id) {
        return cache.computeIfAbsent(id, k -> exempt(k) ? -1 : MajorSpacing.priority(patterns, k));
    }

    private static final Map<String, java.util.function.BooleanSupplier> EXEMPT = new ConcurrentHashMap<>();

    /**
     * Structure ids starting with {@code idPrefix} take no part in major-structure spacing while {@code on} reads true: never vetoed, never a rival.
     * A village mod registers this for structures that must not be thinned by their neighbours (cliff-villages mining towns, MM-D555, while testing).
     */
    public static void exempt(String idPrefix, java.util.function.BooleanSupplier on) {
        EXEMPT.put(idPrefix, on);
        MajorMatcher m = current;
        if (m != null) m.cache.clear();
    }

    static boolean exempt(String id) {
        for (var e : EXEMPT.entrySet()) {
            if (!id.startsWith(e.getKey())) continue;
            try { if (e.getValue().getAsBoolean()) return true; } catch (IllegalStateException ex) { return true; }
        }
        return false;
    }

    public List<Pattern> patterns() { return patterns; }
}
