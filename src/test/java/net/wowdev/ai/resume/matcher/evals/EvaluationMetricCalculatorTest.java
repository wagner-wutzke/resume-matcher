package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EvaluationMetricCalculatorTest {

  @Test
  void shouldCalculateMeanAbsoluteAndRootMeanSquaredScoreError() {
    assertThat(
            EvaluationMetricCalculator.meanAbsoluteError(List.of(80.0, 60.0), List.of(70, 50))
                .value())
        .isEqualTo(10.0);
    assertThat(
            EvaluationMetricCalculator.rootMeanSquaredError(List.of(80.0, 60.0), List.of(70, 50))
                .value())
        .isEqualTo(10.0);
  }

  @Test
  void shouldMarkNoComparableScoresNotApplicable() {
    assertThat(EvaluationMetricCalculator.meanAbsoluteError(List.of(), List.of()).reason())
        .isEqualTo("NO_JUDGED_SCORES");
    assertThat(EvaluationMetricCalculator.rootMeanSquaredError(List.of(), List.of()).reason())
        .isEqualTo("NO_JUDGED_SCORES");
  }

  @Test
  void shouldDeriveMatchingLabelsAtInclusiveBandBoundaries() {
    assertThat(EvaluationMetricCalculator.matchingLabel(0)).isEqualTo("no match");
    assertThat(EvaluationMetricCalculator.matchingLabel(50)).isEqualTo("no match");
    assertThat(EvaluationMetricCalculator.matchingLabel(51)).isEqualTo("low match");
    assertThat(EvaluationMetricCalculator.matchingLabel(70)).isEqualTo("low match");
    assertThat(EvaluationMetricCalculator.matchingLabel(71)).isEqualTo("good match");
    assertThat(EvaluationMetricCalculator.matchingLabel(85)).isEqualTo("good match");
    assertThat(EvaluationMetricCalculator.matchingLabel(86)).isEqualTo("strong match");
    assertThat(EvaluationMetricCalculator.matchingLabel(100)).isEqualTo("strong match");
  }

  @Test
  void shouldCalculateRecallAtKFromUniqueRetrievedCandidates() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("a", "a", "b", "c"), Map.of("a", 80, "b", 71, "c", 70), 3);

    assertThat(result.value()).isEqualTo(1.0);
  }

  @Test
  void shouldRespectRetrievalCutoff() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("irrelevant", "relevant"), Map.of("relevant", 80), 1);

    assertThat(result.value()).isZero();
  }

  @Test
  void shouldMarkRecallNotApplicableWhenNoCandidateHasRelevantLabel() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(List.of("candidate"), Map.of("candidate", 70), 20);

    assertThat(result.isApplicable()).isFalse();
    assertThat(result.reason()).isEqualTo("NO_RELEVANT_CANDIDATES");
  }

  @Test
  void shouldCountGoodAndStrongLabelsAsRelevantWithoutAConfigurableThreshold() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("low", "good", "strong"),
            Map.of("no", 50, "low", 70, "good", 71, "strong", 86),
            20);

    assertThat(result.value()).isEqualTo(1.0);
  }

  @Test
  void shouldReturnZeroRecallForEmptySuccessfulRetrieval() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(List.of(), Map.of("candidate", 71), 20);

    assertThat(result.value()).isZero();
  }

  @Test
  void shouldCalculatePerfectNdcgForIdealOrderAndIgnoreUnjudgedCandidates() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("unjudged", "best", "next"),
            Map.of("best", 100, "next", 75),
            Set.of("best", "next"),
            5);

    assertThat(result.value()).isEqualTo(1.0);
  }

  @Test
  void shouldPenalizeNdcgWhenRelevantCandidatesAreRankedLower() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("lower", "higher"),
            Map.of("higher", 100, "lower", 20),
            Set.of("higher", "lower"),
            5);

    assertThat(result.value()).isBetween(0.0, 1.0).isLessThan(1.0);
  }

  @Test
  void shouldApplyRankingCutoffToActualAndIdealLists() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(
            List.of("low", "high"), Map.of("high", 100, "low", 0), Set.of("high", "low"), 1);

    assertThat(result.value()).isZero();
  }

  @Test
  void shouldMarkNdcgNotApplicableWhenIdealGainIsZero() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.ndcgAtK(List.of("zero"), Map.of("zero", 0), Set.of("zero"), 5);

    assertThat(result.isApplicable()).isFalse();
    assertThat(result.reason()).isEqualTo("ZERO_IDEAL_DCG");
  }

  @Test
  void shouldRejectDuplicateOrInvalidRankedIds() {
    assertThatThrownBy(
            () ->
                EvaluationMetricCalculator.ndcgAtK(
                    List.of("candidate", "candidate"),
                    Map.of("candidate", 80),
                    Set.of("candidate"),
                    5))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unique");
    assertThatThrownBy(
            () ->
                EvaluationMetricCalculator.ndcgAtK(
                    List.of("candidate"), Map.of("candidate", 101), Set.of("candidate"), 5))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("0-100");
  }

  @Test
  void shouldRejectInvalidMetricSettingsAndRankingPool() {
    assertThatThrownBy(() -> EvaluationMetricCalculator.recallAtK(List.of(), Map.of(), 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                EvaluationMetricCalculator.ndcgAtK(
                    List.of(), Map.of("candidate", 60), Set.of("unknown"), 5))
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
