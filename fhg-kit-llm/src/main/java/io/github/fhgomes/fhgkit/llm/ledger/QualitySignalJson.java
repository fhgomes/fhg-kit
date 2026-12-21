package io.github.fhgomes.fhgkit.llm.ledger;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * Hand-written JSON writer for the {@code quality-signals} contract, in the style of {@link UsageEventJson} (whose
 * string escaping and response parser it reuses). Field order follows the contract, absent values are {@code null},
 * {@code value} and {@code confidence} are JSON numbers in plain decimal (never an exponent), attributes are sorted
 * by key so the output is deterministic.
 */
final class QualitySignalJson {

    private QualitySignalJson() {
    }

    /** Serializes {@code {"signals":[...]}}. */
    static String write(List<QualitySignal> signals) {
        StringBuilder out = new StringBuilder(256 * Math.max(1, signals.size()));
        out.append("{\"signals\":[");
        for (int i = 0; i < signals.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            writeSignal(out, signals.get(i));
        }
        return out.append("]}").toString();
    }

    private static void writeSignal(StringBuilder out, QualitySignal s) {
        out.append("{\"id\":");
        UsageEventJson.string(out, s.id().toString());
        out.append(",\"occurredAt\":");
        UsageEventJson.string(out, s.occurredAt().toString());
        out.append(",\"metric\":");
        UsageEventJson.string(out, s.metric());
        out.append(",\"value\":").append(number(s.value()));
        out.append(",\"source\":");
        UsageEventJson.string(out, s.source().name());
        out.append(",\"label\":");
        nullable(out, s.label());
        out.append(",\"confidence\":");
        Double confidence = s.confidence();
        out.append(confidence == null ? "null" : number(confidence));
        out.append(",\"purpose\":");
        nullable(out, s.purpose());
        out.append(",\"model\":");
        if (s.model() == null) {
            out.append("null");
        } else {
            out.append("{\"provider\":");
            UsageEventJson.string(out, s.model().provider());
            out.append(",\"modelId\":");
            UsageEventJson.string(out, s.model().modelId());
            out.append('}');
        }
        out.append(",\"promptVersion\":");
        nullable(out, s.promptVersion());
        out.append(",\"tenantId\":");
        nullable(out, s.tenantId());
        out.append(",\"userId\":");
        nullable(out, s.userId());
        out.append(",\"subjectType\":");
        nullable(out, s.subjectType());
        out.append(",\"subjectId\":");
        nullable(out, s.subjectId());
        out.append(",\"usageEventId\":");
        nullable(out, s.usageEventId() == null ? null : s.usageEventId().toString());
        out.append(",\"correlationId\":");
        nullable(out, s.correlationId());
        out.append(",\"attributes\":{");
        boolean first = true;
        for (Map.Entry<String, String> a : new TreeMap<>(s.attributes()).entrySet()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            UsageEventJson.string(out, a.getKey());
            out.append(':');
            UsageEventJson.string(out, a.getValue());
        }
        out.append("}}");
    }

    private static void nullable(StringBuilder out, @Nullable String value) {
        if (value == null) {
            out.append("null");
        } else {
            UsageEventJson.string(out, value);
        }
    }

    /** A finite double as a plain decimal JSON number: {@code 1}, {@code 0.82}, {@code 0.00001}. */
    private static String number(double v) {
        BigDecimal d = BigDecimal.valueOf(v).stripTrailingZeros();
        return (d.signum() == 0 ? BigDecimal.ZERO : d).toPlainString();
    }
}
