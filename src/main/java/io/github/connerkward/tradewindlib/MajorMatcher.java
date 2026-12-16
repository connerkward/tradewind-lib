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

    /** Same result as {@link MajorSpacing#priority} on the compiled patterns, cached per id. */
    public int priority(String id) {
        return cache.computeIfAbsent(id, k -> MajorSpacing.priority(patterns, k));
    }

    public List<Pattern> patterns() { return patterns; }
}
