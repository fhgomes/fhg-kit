package io.github.fhgomes.fhgkit.llm.ledger;

/**
 * Conventional {@link QualitySignal#metric()} names and {@link QualitySignal#label()} values of the ledger's
 * quality-signals contract. Use them when you mean exactly this; any other metric name matching the contract's
 * pattern is allowed.
 */
public final class QualityMetrics {

    /** HUMAN, 1 or 0: a person accepted (1) or rejected/reversed (0) the AI output; the label says how. */
    public static final String HUMAN_ACCEPTED = "human.accepted";
    /** HUMAN, 1 or 0: a person kept the AI output but edited it. */
    public static final String HUMAN_EDITED = "human.edited";
    /** HUMAN, 0..1: normalised user rating (thumbs up = 1, down = 0). */
    public static final String HUMAN_RATING = "human.rating";
    /** MODEL, 0..1: the model's self-reported confidence for one decision (also set the confidence field). */
    public static final String MODEL_CONFIDENCE = "model.confidence";
    /** JUDGE, 0..1: RAG faithfulness score; judge model in attribute {@code judgeModel}. */
    public static final String EVAL_FAITHFULNESS = "eval.faithfulness";
    /** JUDGE, 0..1: RAG relevance score. */
    public static final String EVAL_RELEVANCE = "eval.relevance";
    /** JUDGE, 0..1: RAG context precision. */
    public static final String EVAL_CONTEXT_PRECISION = "eval.context_precision";
    /** JUDGE, 0..1: RAG context recall. */
    public static final String EVAL_CONTEXT_RECALL = "eval.context_recall";
    /** JUDGE, 0..1: RAG groundedness. */
    public static final String EVAL_GROUNDEDNESS = "eval.groundedness";
    /** RULE or MODEL, 1: a guardrail blocked a turn; category in the label. */
    public static final String GUARDRAIL_BLOCKED = "guardrail.blocked";
    /** RULE or MODEL, 1: a guardrail flagged a turn; category in the label. */
    public static final String GUARDRAIL_FLAGGED = "guardrail.flagged";
    /** RULE, 1 or 0: structured output failed validation. */
    public static final String OUTPUT_INVALID = "output.invalid";

    /** Label for {@link #HUMAN_ACCEPTED}: the output was accepted. */
    public static final String ACCEPTED = "ACCEPTED";
    /** Label for {@link #HUMAN_ACCEPTED}: the output was rejected. */
    public static final String REJECTED = "REJECTED";
    /** Label for {@link #HUMAN_ACCEPTED}: the output was kept as it was. */
    public static final String KEPT = "KEPT";
    /** Label for {@link #HUMAN_ACCEPTED}: the output was reversed after being applied. */
    public static final String REVERSED = "REVERSED";

    private QualityMetrics() {
    }
}
