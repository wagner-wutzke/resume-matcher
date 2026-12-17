package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EvaluationMetricCalculatorTest {

  @Test
  void shouldDeriveDisplayBandFromRubricScoreAtInclusiveBoundaries() {
    assertThat(EvaluationMetricCalculator.rubricScoreBand(0)).isEqualTo("no match");
    assertThat(EvaluationMetricCalculator.rubricScoreBand(50)).isEqualTo("no match");
    assertThat(EvaluationMetricCalculator.rubricScoreBand(51)).isEqualTo("low match");
    assertThat(EvaluationMetricCalculator.rubricScoreBand(70)).isEqualTo("low match");
    assertThat(EvaluationMetricCalculator.rubricScoreBand(71)).isEqualTo("good match");
    assertThat(EvaluationMetricCalculator.rubricScoreBand(85)).isEqualTo("good match");
    assertThat(EvaluationMetricCalculator.rubricScoreBand(86)).isEqualTo("strong match");
    assertThat(EvaluationMetricCalculator.rubricScoreBand(100)).isEqualTo("strong match");
  }

  @Test
  void shouldCalculateRecallAtKFromUniqueRetrievedCandidates() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("a", "a", "b", "c"),
            Map.of("a", "good match", "b", "good match", "c", "low match"),
            3);

    assertThat(result.value()).isEqualTo(1.0);
  }

  @Test
  void shouldRespectRetrievalCutoff() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("irrelevant", "relevant"), Map.of("relevant", "good match"), 1);

    assertThat(result.value()).isZero();
  }

  @Test
  void shouldMarkRecallNotApplicableWhenNoCandidateHasRelevantLabel() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("candidate"), Map.of("candidate", "no match"), 20);

    assertThat(result.isApplicable()).isFalse();
    assertThat(result.reason()).isEqualTo("NO_RELEVANT_CANDIDATES");
  }

  @Test
  void shouldCountAllMatchBandsExceptNoMatchAsRelevant() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("low", "good", "strong"),
            Map.of(
                "no", "no match",
                "low", "low match",
                "good", "good match",
                "strong", "strong match"),
            20);

    assertThat(result.value()).isEqualTo(1.0);
  }

  @Test
  void shouldMapRecruiterBandsToFourOrdinalNdcgGains() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("none", "low", "good", "strong"),
            Map.of(
                "none", "no match",
                "low", "low match",
                "good", "good match",
                "strong", "strong match"),
            Set.of("none", "low", "good", "strong"),
            4);

    double expectedDcg =
        1.0 / (Math.log(3.0) / Math.log(2.0)) + 3.0 / 2.0 + 7.0 / (Math.log(5.0) / Math.log(2.0));
    double idealDcg = 7.0 + 3.0 / (Math.log(3.0) / Math.log(2.0)) + 1.0 / 2.0;
    assertThat(result.value()).isEqualTo(expectedDcg / idealDcg);
  }

  @Test
  void shouldTreatLowMatchAsRelevantForRecall() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("retrieved-low"),
            Map.of("retrieved-low", "low match", "missed-good", "good match"),
            20);

    assertThat(result.value()).isEqualTo(0.5);
  }

  @Test
  void shouldReturnZeroRecallForEmptySuccessfulRetrieval() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(List.of(), Map.of("candidate", "good match"), 20);

    assertThat(result.value()).isZero();
  }

  @Test
  void shouldCalculatePerfectNdcgForIdealOrderAndIgnoreUnjudgedCandidates() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("unjudged", "best", "next"),
            Map.of("best", "strong match", "next", "good match"),
            Set.of("best", "next"),
            5);

    assertThat(result.value()).isEqualTo(1.0);
  }

  @Test
  void shouldPenalizeNdcgWhenRelevantCandidatesAreRankedLower() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("lower", "higher"),
            Map.of("higher", "strong match", "lower", "no match"),
            Set.of("higher", "lower"),
            5);

    assertThat(result.value()).isBetween(0.0, 1.0).isLessThan(1.0);
    assertThat(result.value()).isEqualTo(1.0 / (Math.log(3.0) / Math.log(2.0)));
  }

  @Test
  void shouldUseFourOrdinalBandsForNdcgGain() {
    double lowBehindStrong =
        EvaluationMetricCalculator.ndcgAtK(
                List.of("low", "strong"),
                Map.of("low", "low match", "strong", "strong match"),
                Set.of("low", "strong"),
                2)
            .value();
    double goodBehindStrong =
        EvaluationMetricCalculator.ndcgAtK(
                List.of("good", "strong"),
                Map.of("good", "good match", "strong", "strong match"),
                Set.of("good", "strong"),
                2)
            .value();

    assertThat(lowBehindStrong).isLessThan(goodBehindStrong);
  }

  @Test
  void shouldApplyRankingCutoffToActualAndIdealLists() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("low", "high"),
            Map.of("high", "strong match", "low", "no match"),
            Set.of("high", "low"),
            1);

    assertThat(result.value()).isZero();
  }

  @Test
  void shouldMarkNdcgNotApplicableWhenIdealGainIsZero() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("zero"), Map.of("zero", "no match"), Set.of("zero"), 5);

    assertThat(result.isApplicable()).isFalse();
    assertThat(result.reason()).isEqualTo("ZERO_IDEAL_DCG");
  }

  @Test
  void shouldRejectDuplicateOrInvalidRankedIds() {
    assertThatThrownBy(
            () ->
                EvaluationMetricCalculator.ndcgAtK(
                    List.of("candidate", "candidate"),
                    Map.of("candidate", "good match"),
                    Set.of("candidate"),
                    5))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unique");
    assertThatThrownBy(
            () ->
                EvaluationMetricCalculator.ndcgAtK(
                    List.of("candidate"),
                    Map.of("candidate", "excellent match"),
                    Set.of("candidate"),
                    5))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("supported match bands");
  }

  @Test
  void shouldRejectInvalidMetricSettingsAndRankingPool() {
    assertThatThrownBy(() -> EvaluationMetricCalculator.recallAtK(List.of(), Map.of(), 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                EvaluationMetricCalculator.ndcgAtK(
                    List.of(), Map.of("candidate", "low match"), Set.of("unknown"), 5))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unjudged");
  }

  @Test
  void shouldMacroAverageOnlyApplicableCases() {
    EvaluationMetricAggregate aggregate =
        EvaluationMetricCalculator.macroAverage(
            List.of(
                EvaluationMetricValue.applicable(1.0),
                EvaluationMetricValue.notApplicable("EMPTY"),
                EvaluationMetricValue.applicable(0.5)));

    assertThat(aggregate.mean()).isEqualTo(0.75);
    assertThat(aggregate.observationsIncluded()).isEqualTo(2);
  }

  @Test
  void shouldReturnEmptyAggregateWhenNoCasesAreApplicable() {
    EvaluationMetricAggregate aggregate =
        EvaluationMetricCalculator.macroAverage(
            List.of(EvaluationMetricValue.notApplicable("EMPTY")));

    assertThat(aggregate.mean()).isNull();
    assertThat(aggregate.observationsIncluded()).isZero();
  }
}
