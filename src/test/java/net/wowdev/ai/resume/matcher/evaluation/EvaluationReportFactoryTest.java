package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvaluationReportFactoryTest {

  private EvaluationReportFactory factory;
  private EvaluationProperties properties;

  @BeforeEach
  void setUp() {
    factory = new EvaluationReportFactory(new EvaluationMetricCalculator());
    properties =
        new EvaluationProperties(
            "benchmark.json",
            "ranking",
            "evaluation",
            "20",
            "10",
            "1",
            "target/evaluation/report.json",
            "evaluation-collection",
            "candidate-resumes");
  }

  @Test
  void create_marksAllSuccessfulCasesCompletedAndRecordsMetadata() {
    EvaluationRunReport report = report(List.of(completed("case-a", 0.123456)));

    assertEquals(EvaluationRunStatus.COMPLETED, report.status());
    assertEquals("1.0", report.benchmarkVersion());
    assertEquals("ranking", report.mode());
    assertEquals(1, report.completedCaseCount());
    assertEquals(0, report.failedCaseCount());
    assertEquals("unavailable", report.chatModelIdentifier());
    assertEquals("unavailable", report.embeddingModelIdentifier());
    assertEquals(0.123456, report.aggregateMetrics().get("ndcgAtK").metric().value());
  }

  @Test
  void create_marksMixedCasesPartial() {
    EvaluationRunReport report =
        report(
            List.of(
                completed("case-a", 1.0),
                EvaluationCaseOutcome.failed("case-b", "RANKING_FAILED")));

    assertEquals(EvaluationRunStatus.PARTIAL, report.status());
    assertEquals(1, report.completedCaseCount());
    assertEquals(1, report.failedCaseCount());
  }

  @Test
  void create_marksAllFailedRunFailed() {
    EvaluationRunReport report =
        report(List.of(EvaluationCaseOutcome.failed("case-a", "RANKING_FAILED")));

    assertEquals(EvaluationRunStatus.FAILED, report.status());
  }

  @Test
  void create_macroAveragesApplicableMetricsAndCountsIncludedCases() {
    EvaluationRunReport report =
        report(List.of(completed("case-a", 0.25), completed("case-b", 0.75)));

    assertEquals(0.5, report.aggregateMetrics().get("ndcgAtK").metric().value());
    assertEquals(2, report.aggregateMetrics().get("ndcgAtK").includedCaseCount());
  }

  private EvaluationRunReport report(List<EvaluationCaseOutcome> outcomes) {
    return factory.create(
        "1.0",
        Instant.parse("2026-11-29T12:00:00Z"),
        Instant.parse("2026-11-29T12:00:05Z"),
        properties,
        null,
        10,
        20,
        10,
        "DETERMINISTIC",
        outcomes);
  }

  private EvaluationCaseOutcome completed(String caseId, double ndcg) {
    return EvaluationCaseOutcome.rankingCompleted(
        caseId,
        MetricResult.available(ndcg),
        MetricResult.notApplicable("NO_RANKED_CANDIDATES"),
        1,
        1);
  }
}
