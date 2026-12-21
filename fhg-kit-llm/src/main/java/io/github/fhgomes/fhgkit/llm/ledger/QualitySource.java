package io.github.fhgomes.fhgkit.llm.ledger;

/** Who produced a {@link QualitySignal}; serialized by name. */
public enum QualitySource {
    /** A person (accept, edit, rating). */
    HUMAN,
    /** An LLM-as-judge or evaluation framework. */
    JUDGE,
    /** The model itself (self-reported confidence). */
    MODEL,
    /** A deterministic rule (validation, guardrail). */
    RULE
}
