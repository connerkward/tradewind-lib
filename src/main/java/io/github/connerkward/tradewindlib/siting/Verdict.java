package io.github.connerkward.tradewindlib.siting;

/** Result of one site rule. Unknown = the data the rule needs is absent (no Tectonic, no Streams plan): the pipeline applies the rule's own skip-or-reject policy. */
public sealed interface Verdict {
    record Pass() implements Verdict {}
    record Fail(String rule, String why) implements Verdict {}
    record Unknown(String rule, String why) implements Verdict {}

    Pass PASS = new Pass();
    static Verdict fail(String rule, String why) { return new Fail(rule, why); }
    static Verdict unknown(String rule, String why) { return new Unknown(rule, why); }
}
