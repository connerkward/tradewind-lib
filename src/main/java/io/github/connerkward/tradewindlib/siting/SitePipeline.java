package io.github.connerkward.tradewindlib.siting;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Runs named rules in order (cheap first) and stops at the first failure. One log line per decision, naming the rule, so the test harness can count
 * rejections and a rejection is never silent:
 * <pre>
 *   site &lt;generator&gt; &lt;at&gt;: reject &lt;rule&gt; &lt;why&gt;
 *   site &lt;generator&gt; &lt;at&gt;: ok &lt;n rules passed&gt;[, skipped &lt;unknown rules&gt;]
 * </pre>
 * There is no fallback: a Fail means the caller must not place the structure (R-NOFALLBACK). An {@link Verdict.Unknown} is skipped, or rejects when the rule is
 * {@code strictOnUnknown} (a waterfall village that cannot see a plan must not start).
 */
public final class SitePipeline {
    private SitePipeline() {}

    public record Rule(String id, boolean strictOnUnknown, Supplier<Verdict> test) {
        public static Rule of(String id, Supplier<Verdict> test) { return new Rule(id, false, test); }
        public static Rule strict(String id, Supplier<Verdict> test) { return new Rule(id, true, test); }
    }

    public static Verdict run(String generator, String at, List<Rule> rules, Consumer<String> log) {
        int passed = 0;
        StringBuilder skipped = new StringBuilder();
        for (Rule r : rules) {
            Verdict v = r.test().get();
            if (v instanceof Verdict.Fail f) {
                log.accept("site " + generator + " " + at + ": reject " + f.rule() + " " + f.why());
                return v;
            }
            if (v instanceof Verdict.Unknown u) {
                if (r.strictOnUnknown()) {
                    Verdict.Fail f = new Verdict.Fail(u.rule(), "cannot be checked (" + u.why() + ") and this rule does not skip");
                    log.accept("site " + generator + " " + at + ": reject " + f.rule() + " " + f.why());
                    return f;
                }
                skipped.append(skipped.length() == 0 ? "" : " ").append(u.rule());
                continue;
            }
            passed++;
        }
        log.accept("site " + generator + " " + at + ": ok " + passed + " rules" + (skipped.length() > 0 ? ", skipped " + skipped : ""));
        return Verdict.PASS;
    }
}
