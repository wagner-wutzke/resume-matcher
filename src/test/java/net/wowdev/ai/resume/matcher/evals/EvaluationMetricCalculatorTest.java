package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EvaluationMetricCalculatorTest {

  @Test
  void shouldCalculateRecallAtKFromUniqueRetrievedCandidates() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("a", "a", "b", "c"), Map.of("a", 80, "b", 60, "c", 59), 60, 3);

    assertThat(result.value()).isEqualTo(1.0);
  }

  @Test
  void shouldRespectRetrievalCutoff() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(
            List.of("irrelevant", "relevant"), Map.of("relevant", 80), 60, 1);

    assertThat(result.value()).isZero();
  }

  @Test
  void shouldMarkRecallNotApplicableWhenNoCandidateMeetsThreshold() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(List.of("candidate"), Map.of("candidate", 59), 60, 20);

    assertThat(result.isApplicable()).isFalse();
    assertThat(result.reason()).isEqualTo("NO_RELEVANT_CANDIDATES");
  }

  @Test
  void shouldReturnZeroRecallForEmptySuccessfulRetrieval() {
    EvaluationMetricValue result =
        EvaluationMetricCalculator.recallAtK(List.of(), Map.of("candidate", 60), 60, 20);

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
    assertThatThrownBy(() -> EvaluationMetricCalculator.recallAtK(List.of(), Map.of(), 60, 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> EvaluationMetricCalculator.recallAtK(List.of(), Map.of(), 101, 5))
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
