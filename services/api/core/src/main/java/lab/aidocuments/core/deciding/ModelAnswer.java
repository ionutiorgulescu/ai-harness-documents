package lab.aidocuments.core.deciding;

import org.jspecify.annotations.Nullable;

/** The gateway's answer to one model rule's question (ADR 0040). */
public sealed interface ModelAnswer {

    /** Yes or no, with the text it rests on and its page. */
    record Given(boolean yes, String evidence, int page) implements ModelAnswer {}

    /** The model couldn't tell, gave no evidence, left it out, or its answer couldn't be used. */
    record Unsure(String reason, @Nullable String detail) implements ModelAnswer {}
}
