package io.github.fhgomes.fhgkit.llm.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.fhgomes.fhgkit.llm.ModelRef;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class QualitySignalJsonTest {

    private static final UUID ID = UUID.fromString("0b6f3c2e-7c1a-4d8e-9f00-2a5b1c3d4e5f");
    private static final Instant AT = Instant.parse("2026-12-21T15:12:03Z");

    @Test
    @DisplayName("should write a full signal field by field in contract order, numbers as JSON numbers")
    void shouldWriteFullSignal() {
        var s = QualitySignal.builder(ID, AT, QualityMetrics.HUMAN_ACCEPTED, 1, QualitySource.HUMAN)
                .label(QualityMetrics.ACCEPTED).confidence(0.82).purpose("ENRICH")
                .model(new ModelRef("openai-compatible", "model-a")).promptVersion("enrich.v2")
                .tenantId("t1").userId("u1").subjectType("event").subjectId("9a1e")
                .usageEventId(UUID.fromString("8f0c1d7e-2b51-4a8e-9a43-1c2f0e9d1a11")).correlationId("c1")
                .attribute("z", "last").attribute("field", "cfpCloses").build();

        assertThat(QualitySignalJson.write(List.of(s))).isEqualTo("{\"signals\":[{"
                + "\"id\":\"0b6f3c2e-7c1a-4d8e-9f00-2a5b1c3d4e5f\","
                + "\"occurredAt\":\"2026-12-21T15:12:03Z\","
                + "\"metric\":\"human.accepted\",\"value\":1,\"source\":\"HUMAN\",\"label\":\"ACCEPTED\","
                + "\"confidence\":0.82,\"purpose\":\"ENRICH\","
                + "\"model\":{\"provider\":\"openai-compatible\",\"modelId\":\"model-a\"},"
                + "\"promptVersion\":\"enrich.v2\",\"tenantId\":\"t1\",\"userId\":\"u1\","
                + "\"subjectType\":\"event\",\"subjectId\":\"9a1e\","
                + "\"usageEventId\":\"8f0c1d7e-2b51-4a8e-9a43-1c2f0e9d1a11\",\"correlationId\":\"c1\","
                + "\"attributes\":{\"field\":\"cfpCloses\",\"z\":\"last\"}}]}");
    }

    @Test
    @DisplayName("should write absent optionals as null and an empty attribute object")
    void shouldWriteMinimalSignal() {
        var s = QualitySignal.builder(ID, AT, "output.invalid", 0, QualitySource.RULE).build();

        assertThat(QualitySignalJson.write(List.of(s))).isEqualTo("{\"signals\":[{"
                + "\"id\":\"0b6f3c2e-7c1a-4d8e-9f00-2a5b1c3d4e5f\",\"occurredAt\":\"2026-12-21T15:12:03Z\","
                + "\"metric\":\"output.invalid\",\"value\":0,\"source\":\"RULE\",\"label\":null,"
                + "\"confidence\":null,\"purpose\":null,\"model\":null,\"promptVersion\":null,\"tenantId\":null,"
                + "\"userId\":null,\"subjectType\":null,\"subjectId\":null,\"usageEventId\":null,"
                + "\"correlationId\":null,\"attributes\":{}}]}");
    }

    @Test
    @DisplayName("should write numbers as plain decimals without exponent or trailing zeros")
    void shouldWritePlainNumbers() {
        assertThat(json(0.00001, 1e-7)).contains("\"value\":0.00001").contains("\"confidence\":0.0000001");
        assertThat(json(1.5E10, 0.5)).contains("\"value\":15000000000");
        assertThat(json(-0.0, 0.0)).contains("\"value\":0,").contains("\"confidence\":0,");
        assertThat(json(-2.5, 1.0)).contains("\"value\":-2.5").contains("\"confidence\":1,");
    }

    @Test
    @DisplayName("should write a batch as a comma-separated array and escape strings")
    void shouldWriteBatchAndEscape() {
        var a = QualitySignal.builder(ID, AT, "m", 1, QualitySource.RULE).attribute("k", "quo\"te\n").build();
        var b = QualitySignal.builder(UUID.randomUUID(), AT, "m", 1, QualitySource.RULE).build();

        String out = QualitySignalJson.write(List.of(a, b));

        assertThat(out).contains("\"k\":\"quo\\\"te\\n\"").contains("}},{\"id\":");
    }

    private static String json(double value, double confidence) {
        return QualitySignalJson.write(List.of(
                QualitySignal.builder(ID, AT, "m", value, QualitySource.MODEL).confidence(confidence).build()));
    }
}
