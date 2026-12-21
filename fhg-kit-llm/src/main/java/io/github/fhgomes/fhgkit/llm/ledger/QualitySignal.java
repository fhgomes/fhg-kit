package io.github.fhgomes.fhgkit.llm.ledger;

import io.github.fhgomes.fhgkit.llm.ModelRef;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * One quality observation about an AI output (a person accepted it, a judge scored it, a guardrail flagged it),
 * the unit of the ledger's {@code quality-signals} contract. Content-free like {@link
 * io.github.fhgomes.fhgkit.llm.AiUsageEvent}: ids, a metric name, a number, short attribute values; never a prompt
 * or a completion.
 *
 * @param id            unique per application; the ledger de-duplicates by it
 * @param occurredAt    when it happened
 * @param metric        {@code ^[a-z][a-z0-9_]*(\.[a-z0-9_]+)*$}, at most 64 characters; see {@link QualityMetrics}
 * @param value         a finite number
 * @param source        who produced it
 * @param label         optional, {@code ^[A-Z0-9_]{1,40}$}
 * @param confidence    optional, in [0, 1]
 * @param purpose       optional, at most 64 characters (same meaning as on usage events)
 * @param model         optional model the signal is about
 * @param promptVersion optional, at most 80 characters
 * @param tenantId      optional, at most 128 characters
 * @param userId        optional, at most 128 characters
 * @param subjectType   optional, at most 40 characters
 * @param subjectId     optional, at most 128 characters
 * @param usageEventId  optional id of the usage event this signal judges
 * @param correlationId optional, at most 128 characters
 * @param attributes    at most 32 entries, key at most 64 characters; copied, unmodifiable
 */
public record QualitySignal(
        UUID id,
        Instant occurredAt,
        String metric,
        double value,
        QualitySource source,
        @Nullable String label,
        @Nullable Double confidence,
        @Nullable String purpose,
        @Nullable ModelRef model,
        @Nullable String promptVersion,
        @Nullable String tenantId,
        @Nullable String userId,
        @Nullable String subjectType,
        @Nullable String subjectId,
        @Nullable UUID usageEventId,
        @Nullable String correlationId,
        Map<String, String> attributes) {

    private static final Pattern METRIC = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)*$");
    private static final Pattern LABEL = Pattern.compile("^[A-Z0-9_]{1,40}$");
    private static final int MAX_ATTRIBUTES = 32;
    private static final int MAX_ATTRIBUTE_KEY = 64;

    /**
     * Validates the contract's rules and copies {@code attributes} (null means empty).
     *
     * @throws NullPointerException     when a required part is null
     * @throws IllegalArgumentException when a rule of the contract is violated
     */
    public QualitySignal {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(metric, "metric");
        Objects.requireNonNull(source, "source");
        if (metric.length() > 64 || !METRIC.matcher(metric).matches()) {
            throw new IllegalArgumentException("metric must match " + METRIC.pattern() + " and be at most 64 characters");
        }
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("value must be finite");
        }
        if (label != null && !LABEL.matcher(label).matches()) {
            throw new IllegalArgumentException("label must match " + LABEL.pattern());
        }
        if (confidence != null && !(confidence >= 0.0 && confidence <= 1.0)) {
            throw new IllegalArgumentException("confidence must be within [0, 1]");
        }
        limit("purpose", purpose, 64);
        limit("promptVersion", promptVersion, 80);
        limit("tenantId", tenantId, 128);
        limit("userId", userId, 128);
        limit("subjectType", subjectType, 40);
        limit("subjectId", subjectId, 128);
        limit("correlationId", correlationId, 128);
        if (attributes == null) {
            attributes = Map.of();
        }
        if (attributes.size() > MAX_ATTRIBUTES) {
            throw new IllegalArgumentException("at most " + MAX_ATTRIBUTES + " attributes");
        }
        Map<String, String> copy = new LinkedHashMap<>();
        attributes.forEach((k, v) -> {
            Objects.requireNonNull(k, "attribute key");
            Objects.requireNonNull(v, "attribute value");
            if (k.isBlank() || k.length() > MAX_ATTRIBUTE_KEY) {
                throw new IllegalArgumentException("attribute key must be 1 to " + MAX_ATTRIBUTE_KEY + " characters");
            }
            copy.put(k, v);
        });
        attributes = Collections.unmodifiableMap(copy);
    }

    private static void limit(String name, @Nullable String text, int max) {
        if (text != null && (text.isBlank() || text.length() > max)) {
            throw new IllegalArgumentException(name + " must be non-blank and at most " + max + " characters");
        }
    }

    /** Starts a builder with the required parts; everything else is optional. */
    public static Builder builder(UUID id, Instant occurredAt, String metric, double value, QualitySource source) {
        return new Builder(id, occurredAt, metric, value, source);
    }

    /** Fluent builder; {@link #build()} runs the record's validation. */
    public static final class Builder {

        private final UUID id;
        private final Instant occurredAt;
        private final String metric;
        private final double value;
        private final QualitySource source;
        private @Nullable String label;
        private @Nullable Double confidence;
        private @Nullable String purpose;
        private @Nullable ModelRef model;
        private @Nullable String promptVersion;
        private @Nullable String tenantId;
        private @Nullable String userId;
        private @Nullable String subjectType;
        private @Nullable String subjectId;
        private @Nullable UUID usageEventId;
        private @Nullable String correlationId;
        private final Map<String, String> attributes = new LinkedHashMap<>();

        private Builder(UUID id, Instant occurredAt, String metric, double value, QualitySource source) {
            this.id = id;
            this.occurredAt = occurredAt;
            this.metric = metric;
            this.value = value;
            this.source = source;
        }

        /** Sets the label. */
        public Builder label(@Nullable String label) {
            this.label = label;
            return this;
        }

        /** Sets the confidence, in [0, 1]. */
        public Builder confidence(@Nullable Double confidence) {
            this.confidence = confidence;
            return this;
        }

        /** Sets the purpose. */
        public Builder purpose(@Nullable String purpose) {
            this.purpose = purpose;
            return this;
        }

        /** Sets the model. */
        public Builder model(@Nullable ModelRef model) {
            this.model = model;
            return this;
        }

        /** Sets the prompt version. */
        public Builder promptVersion(@Nullable String promptVersion) {
            this.promptVersion = promptVersion;
            return this;
        }

        /** Sets the tenant id. */
        public Builder tenantId(@Nullable String tenantId) {
            this.tenantId = tenantId;
            return this;
        }

        /** Sets the user id. */
        public Builder userId(@Nullable String userId) {
            this.userId = userId;
            return this;
        }

        /** Sets the subject type. */
        public Builder subjectType(@Nullable String subjectType) {
            this.subjectType = subjectType;
            return this;
        }

        /** Sets the subject id. */
        public Builder subjectId(@Nullable String subjectId) {
            this.subjectId = subjectId;
            return this;
        }

        /** Sets the id of the usage event this signal judges. */
        public Builder usageEventId(@Nullable UUID usageEventId) {
            this.usageEventId = usageEventId;
            return this;
        }

        /** Sets the correlation id. */
        public Builder correlationId(@Nullable String correlationId) {
            this.correlationId = correlationId;
            return this;
        }

        /** Adds one attribute. */
        public Builder attribute(String key, String value) {
            attributes.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
            return this;
        }

        /** Adds all the given attributes. */
        public Builder attributes(Map<String, String> more) {
            more.forEach(this::attribute);
            return this;
        }

        /** Builds and validates the signal. */
        public QualitySignal build() {
            return new QualitySignal(id, occurredAt, metric, value, source, label, confidence, purpose, model,
                    promptVersion, tenantId, userId, subjectType, subjectId, usageEventId, correlationId, attributes);
        }
    }
}
