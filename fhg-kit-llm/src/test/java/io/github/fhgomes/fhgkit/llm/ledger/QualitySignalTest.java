package io.github.fhgomes.fhgkit.llm.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.fhgomes.fhgkit.llm.ModelRef;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class QualitySignalTest {

    private static final UUID ID = UUID.fromString("0b6f3c2e-7c1a-4d8e-9f00-2a5b1c3d4e5f");
    private static final Instant AT = Instant.parse("2026-12-21T15:12:03Z");

    private static QualitySignal.Builder base() {
        return QualitySignal.builder(ID, AT, QualityMetrics.HUMAN_ACCEPTED, 1, QualitySource.HUMAN);
    }

    @Test
    @DisplayName("should build a minimal signal with empty attributes and absent optionals")
    void shouldBuildMinimal() {
        var s = base().build();

        assertThat(s.label()).isNull();
        assertThat(s.confidence()).isNull();
        assertThat(s.model()).isNull();
        assertThat(s.attributes()).isEmpty();
    }

    @Test
    @DisplayName("should reject a metric outside the contract pattern or longer than 64")
    void shouldRejectBadMetric() {
        for (String bad : new String[] {"Human.accepted", "1abc", "a..b", "a.", "a-b", "", "a".repeat(65)}) {
            assertThatIllegalArgumentException().as(bad)
                    .isThrownBy(() -> QualitySignal.builder(ID, AT, bad, 1, QualitySource.RULE).build());
        }
        assertThat(QualitySignal.builder(ID, AT, "a".repeat(64), 1, QualitySource.RULE).build()).isNotNull();
        assertThat(QualitySignal.builder(ID, AT, "eval.context_precision", 1, QualitySource.JUDGE).build())
                .isNotNull();
    }

    @Test
    @DisplayName("should reject NaN and infinite values")
    void shouldRejectNonFiniteValue() {
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> QualitySignal.builder(ID, AT, "m", bad, QualitySource.RULE).build());
        }
    }

    @Test
    @DisplayName("should accept confidence on the [0, 1] bounds and reject outside or NaN")
    void shouldValidateConfidence() {
        assertThat(base().confidence(0.0).build().confidence()).isEqualTo(0.0);
        assertThat(base().confidence(1.0).build().confidence()).isEqualTo(1.0);
        for (double bad : new double[] {-0.01, 1.01, Double.NaN}) {
            assertThatIllegalArgumentException().isThrownBy(() -> base().confidence(bad).build());
        }
    }

    @Test
    @DisplayName("should validate the label pattern")
    void shouldValidateLabel() {
        assertThat(base().label(QualityMetrics.REVERSED).build().label()).isEqualTo("REVERSED");
        for (String bad : new String[] {"accepted", "A-B", "", "A".repeat(41)}) {
            assertThatIllegalArgumentException().as(bad).isThrownBy(() -> base().label(bad).build());
        }
    }

    @Test
    @DisplayName("should enforce the optional text limits")
    void shouldEnforceLengths() {
        assertThatIllegalArgumentException().isThrownBy(() -> base().purpose("p".repeat(65)).build());
        assertThatIllegalArgumentException().isThrownBy(() -> base().promptVersion("v".repeat(81)).build());
        assertThatIllegalArgumentException().isThrownBy(() -> base().tenantId("t".repeat(129)).build());
        assertThatIllegalArgumentException().isThrownBy(() -> base().subjectType("s".repeat(41)).build());
        assertThatIllegalArgumentException().isThrownBy(() -> base().subjectId(" ").build());
        assertThat(base().subjectId("s".repeat(128)).build().subjectId()).hasSize(128);
    }

    @Test
    @DisplayName("should enforce the attribute limits and copy the map defensively")
    void shouldCopyAndLimitAttributes() {
        Map<String, String> source = new HashMap<>(Map.of("field", "cfpCloses"));
        var s = base().attributes(source).build();
        source.put("later", "x");

        assertThat(s.attributes()).containsExactly(Map.entry("field", "cfpCloses"));
        assertThatThrownBy(() -> s.attributes().put("k", "v")).isInstanceOf(UnsupportedOperationException.class);

        Map<String, String> tooMany = new HashMap<>();
        for (int i = 0; i < 33; i++) {
            tooMany.put("k" + i, "v");
        }
        assertThatIllegalArgumentException().isThrownBy(() -> base().attributes(tooMany).build());
        assertThatIllegalArgumentException().isThrownBy(() -> base().attribute("k".repeat(65), "v").build());
    }

    @Test
    @DisplayName("should require id, occurredAt, metric and source")
    void shouldRequireMandatoryParts() {
        assertThatNullPointerException()
                .isThrownBy(() -> QualitySignal.builder(null, AT, "m", 1, QualitySource.RULE).build());
        assertThatNullPointerException()
                .isThrownBy(() -> QualitySignal.builder(ID, null, "m", 1, QualitySource.RULE).build());
        assertThatNullPointerException()
                .isThrownBy(() -> QualitySignal.builder(ID, AT, null, 1, QualitySource.RULE).build());
        assertThatNullPointerException().isThrownBy(() -> QualitySignal.builder(ID, AT, "m", 1, null).build());
    }

    @Test
    @DisplayName("should keep the model and usage event link when set")
    void shouldKeepModelAndLink() {
        var usage = UUID.fromString("8f0c1d7e-2b51-4a8e-9a43-1c2f0e9d1a11");
        var s = base().model(new ModelRef("p", "m")).usageEventId(usage).build();

        assertThat(s.model()).isEqualTo(new ModelRef("p", "m"));
        assertThat(s.usageEventId()).isEqualTo(usage);
    }
}
