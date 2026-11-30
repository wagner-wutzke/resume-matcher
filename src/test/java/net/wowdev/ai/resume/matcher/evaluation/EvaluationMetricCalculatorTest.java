package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvaluationMetricCalculatorTest {

  private EvaluationMetricCalculator calculator;

  @BeforeEach
  void setUp() {
    calculator = new EvaluationMetricCalculator();
  }

  @Test
  void recallAtK_usesRelevantCorpusAsDenominatorAndAppliesCutoff() {
    MetricResult result =
        calculator.recallAtK(Map.of("a", 3, "b", 0, "c", 1), List.of("c", "a"), 1);

    assertEquals(0.5, result.value());
    assertTrue(result.isAvailable());
  }

  @Test
  void recallAtK_returnsNotApplicableWhenCorpusHasNoRelevantCandidates() {
    MetricResult result = calculator.recallAtK(Map.of("a", 0), List.of("a"), 5);

    assertNotApplicable(result, "NO_RELEVANT_CANDIDATES_IN_CORPUS");
  }

  @Test
  void ndcgAtK_returnsOneForIdealRankingAndLessThanOneForReversedRanking() {
    Map<String, Integer> relevance = Map.of("a", 3, "b", 0, "c", 1);

    MetricResult ideal = calculator.ndcgAtK(relevance, List.of("a", "c", "b"), 3);
    MetricResult reversed = calculator.ndcgAtK(relevance, List.of("c", "a", "b"), 3);

    assertEquals(1.0, ideal.value(), 0.0000001);
    assertTrue(reversed.value() < 1.0);
    assertTrue(reversed.value() > 0.0);
  }

  @Test
  void ndcgAtK_returnsNotApplicableWhenIdealGainIsZero() {
    MetricResult result = calculator.ndcgAtK(Map.of("a", 0), List.of("a"), 10);

    assertNotApplicable(result, "ZERO_IDEAL_DISCOUNTED_GAIN");
  }

  @Test
  void ndcgAtK_usesOnlyCandidatesSuppliedForConditionalRanking() {
    MetricResult result = calculator.ndcgAtK(Map.of("a", 0), List.of("a"), 10);

    assertNotApplicable(result, "ZERO_IDEAL_DISCOUNTED_GAIN");
  }

  @Test
  void precisionAtK_usesAvailableResultCountWhenListIsShorterThanCutoff() {
    MetricResult result =
        calculator.precisionAtK(Map.of("a", 2, "b", 0, "c", 1), List.of("b", "c"), 5, 1);

    assertEquals(0.5, result.value());
  }

  @Test
  void precisionAtK_returnsNotApplicableForEmptyRanking() {
    MetricResult result = calculator.precisionAtK(Map.of("a", 2), List.of(), 5, 1);

    assertNotApplicable(result, "NO_RANKED_CANDIDATES");
  }

  @Test
  void precisionAtK_usesDeclaredRelevanceThreshold() {
    MetricResult result = calculator.precisionAtK(Map.of("a", 2, "b", 1), List.of("a", "b"), 2, 2);

    assertEquals(0.5, result.value());
  }

  @Test
  void macroAverage_excludesNotApplicableCasesAndReportsCounts() {
    MetricAggregate aggregate =
        calculator.macroAverage(
            List.of(
                MetricResult.available(0.25),
                MetricResult.available(0.75),
                MetricResult.notApplicable("NO_RELEVANT_CANDIDATES_IN_CORPUS")));

    assertEquals(0.5, aggregate.metric().value());
    assertEquals(2, aggregate.includedCaseCount());
    assertEquals(1, aggregate.notApplicableCaseCount());
  }

  @Test
  void macroAverage_returnsNotApplicableWhenNoMetricCanBeAveraged() {
    MetricAggregate aggregate =
        calculator.macroAverage(List.of(MetricResult.notApplicable("NO_RESULT")));

    assertNotApplicable(aggregate.metric(), "NO_APPLICABLE_CASE_METRICS");
    assertEquals(1, aggregate.notApplicableCaseCount());
  }

  @Test
  void macroAverage_returnsNotApplicableForNoCases() {
    MetricAggregate aggregate = calculator.macroAverage(List.of());

    assertNotApplicable(aggregate.metric(), "NO_CASE_METRICS");
  }

  @Test
  void metrics_rejectInvalidCutoffsAndThresholds() {
    assertThrows(
        IllegalArgumentException.class,
        () -> calculator.recallAtK(Map.of("a", 1), List.of("a"), 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> calculator.precisionAtK(Map.of("a", 1), List.of("a"), 1, 0));
  }

  @Test
  void metrics_rejectUnknownOrDuplicateCandidateIds() {
    assertThrows(
        EvaluationMetricException.class,
        () -> calculator.recallAtK(Map.of("a", 1), List.of("unknown"), 1));
    assertThrows(
        EvaluationMetricException.class,
        () -> calculator.ndcgAtK(Map.of("a", 1), List.of("a", "a"), 2));
  }

  @Test
  void metrics_doNotUseAnythingExceptReturnedOrderAndHumanLabels() {
    Map<String, Integer> relevance = Map.of("high-score", 0, "low-score", 3);

    MetricResult result = calculator.ndcgAtK(relevance, List.of("low-score", "high-score"), 2);

    assertEquals(1.0, result.value(), 0.0000001);
  }

  private void assertNotApplicable(MetricResult result, String reason) {
    assertEquals("NOT_APPLICABLE", result.status());
    assertEquals(reason, result.reason());
    assertNull(result.value());
  }
}
