package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchingProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvaluationExecutorTest {

  private EvaluationBenchmarkLoader loader;
  private RankingEvaluationRunner rankingRunner;
  private RetrievalEvaluationRunner retrievalRunner;
  private FullPipelineEvaluationRunner fullPipelineRunner;
  private EvaluationReportWriter reportWriter;
  private EvaluationExecutor executor;
  private EvaluationProperties properties;

  @BeforeEach
  void setUp() {
    loader = mock(EvaluationBenchmarkLoader.class);
    rankingRunner = mock(RankingEvaluationRunner.class);
    retrievalRunner = mock(RetrievalEvaluationRunner.class);
    fullPipelineRunner = mock(FullPipelineEvaluationRunner.class);
    reportWriter = mock(EvaluationReportWriter.class);
  }

  @Test
  void run_selectsConfiguredSplitAndExecutesRankingOnly() {
    configure("ranking");
    EvaluationCase evaluationCase = evaluationCase("case-a", "evaluation");
    when(loader.load(properties.getDataset()))
        .thenReturn(benchmark(List.of(evaluationCase, evaluationCase("case-dev", "development"))));
    when(rankingRunner.evaluate(List.of(evaluationCase), 10, 1))
        .thenReturn(List.of(rankingOutcome("case-a")));

    EvaluationRunReport report = executor.run();

    assertEquals(EvaluationRunStatus.COMPLETED, report.status());
    assertEquals("test-model", report.chatModelIdentifier());
    assertEquals("test-embedding-model", report.embeddingModelIdentifier());
    assertEquals("LIVE", report.integrations());
    verify(rankingRunner).evaluate(List.of(evaluationCase), 10, 1);
    verify(retrievalRunner, never()).evaluate(any());
    verify(fullPipelineRunner, never()).evaluate(any());
    verify(reportWriter).write(any(EvaluationRunReport.class), any());
  }

  @Test
  void run_executesRetrievalAndFailsRunOnCollectionCleanupError() {
    configure("retrieval");
    EvaluationCase evaluationCase = evaluationCase("case-a", "evaluation");
    when(loader.load(properties.getDataset())).thenReturn(benchmark(List.of(evaluationCase)));
    when(retrievalRunner.evaluate(List.of(evaluationCase)))
        .thenReturn(
            new RetrievalEvaluationResult(
                List.of(
                    EvaluationCaseOutcome.retrievalCompleted(
                        "case-a", MetricResult.available(1.0), 1, 1)),
                "EVALUATION_COLLECTION_CLEANUP_FAILED",
                Map.of("case-a", List.of(candidate("candidate-a")))));

    assertThrows(EvaluationExecutionException.class, () -> executor.run());

    verify(reportWriter).write(any(EvaluationRunReport.class), any());
    verify(rankingRunner, never()).evaluate(any(), anyInt(), anyInt());
  }

  @Test
  void run_executesFullPipelineMode() {
    configure("full");
    EvaluationCase evaluationCase = evaluationCase("case-a", "evaluation");
    when(loader.load(properties.getDataset())).thenReturn(benchmark(List.of(evaluationCase)));
    when(fullPipelineRunner.evaluate(List.of(evaluationCase)))
        .thenReturn(new FullPipelineEvaluationResult(List.of(fullOutcome("case-a")), null));

    EvaluationRunReport report = executor.run();

    assertEquals(EvaluationRunStatus.COMPLETED, report.status());
    assertEquals(1.0, report.aggregateMetrics().get("recallAtK").metric().value());
    verify(fullPipelineRunner).evaluate(List.of(evaluationCase));
  }

  @Test
  void run_rejectsEmptyConfiguredSplitBeforeExternalExecution() {
    configure("full");
    when(loader.load(properties.getDataset()))
        .thenReturn(benchmark(List.of(evaluationCase("case-dev", "development"))));

    EvaluationBenchmarkException exception =
        assertThrows(EvaluationBenchmarkException.class, () -> executor.run());

    assertEquals("No cases match the configured evaluation split", exception.getMessage());
    verify(retrievalRunner, never()).evaluate(any());
    verify(reportWriter, never()).write(any(), any());
  }

  @Test
  void run_rejectsThresholdOutsideBenchmarkScaleBeforeExternalExecution() {
    properties =
        new EvaluationProperties(
            "benchmark.json",
            "full",
            "evaluation",
            "20",
            "10",
            "4",
            "report.json",
            "evaluation-collection",
            "candidate-resumes");
    executor =
        new EvaluationExecutor(
            loader,
            properties,
            rankingRunner,
            retrievalRunner,
            fullPipelineRunner,
            new EvaluationReportFactory(new EvaluationMetricCalculator()),
            reportWriter,
            new CandidateMatchingProperties("10", "20", "10"),
            "test-model",
            "test-embedding-model");
    when(loader.load(properties.getDataset()))
        .thenReturn(benchmark(List.of(evaluationCase("case-a", "evaluation"))));

    EvaluationConfigurationException exception =
        assertThrows(EvaluationConfigurationException.class, () -> executor.run());

    assertEquals(
        "evaluation.relevance-threshold must be within the benchmark relevance scale",
        exception.getMessage());
    verify(retrievalRunner, never()).evaluate(any());
    verify(reportWriter, never()).write(any(), any());
  }

  @Test
  void run_propagatesReportWriteFailureWithoutSensitiveDetails() {
    configure("ranking");
    EvaluationCase evaluationCase = evaluationCase("case-a", "evaluation");
    when(loader.load(properties.getDataset())).thenReturn(benchmark(List.of(evaluationCase)));
    when(rankingRunner.evaluate(List.of(evaluationCase), 10, 1))
        .thenReturn(List.of(rankingOutcome("case-a")));
    org.mockito.Mockito.doThrow(new EvaluationReportException())
        .when(reportWriter)
        .write(any(EvaluationRunReport.class), any());

    assertThrows(EvaluationReportException.class, () -> executor.run());
  }

  private void configure(String mode) {
    properties =
        new EvaluationProperties(
            "benchmark.json",
            mode,
            "evaluation",
            "20",
            "10",
            "1",
            "report.json",
            "evaluation-collection",
            "candidate-resumes");
    executor =
        new EvaluationExecutor(
            loader,
            properties,
            rankingRunner,
            retrievalRunner,
            fullPipelineRunner,
            new EvaluationReportFactory(new EvaluationMetricCalculator()),
            reportWriter,
            new CandidateMatchingProperties("10", "20", "10"),
            "test-model",
            "test-embedding-model");
  }

  private EvaluationBenchmark benchmark(List<EvaluationCase> cases) {
    return new EvaluationBenchmark("1.0", new RelevanceScale(0, 3, 1), cases);
  }

  private EvaluationCaseOutcome rankingOutcome(String caseId) {
    return EvaluationCaseOutcome.rankingCompleted(
        caseId, MetricResult.available(1.0), MetricResult.available(1.0), 1, 1);
  }

  private EvaluationCaseOutcome fullOutcome(String caseId) {
    return EvaluationCaseOutcome.fullCompleted(
        caseId,
        MetricResult.available(1.0),
        MetricResult.available(1.0),
        MetricResult.available(1.0),
        1,
        1,
        1);
  }

  private EvaluationCase evaluationCase(String caseId, String split) {
    return new EvaluationCase(
        caseId,
        split,
        new PositionFixture(
            "Engineer", "Example", "Build services", "Java", 5, "Remote", "Full-time"),
        List.of(candidate("candidate-a")),
        List.of("candidate-a"),
        Map.of("candidate-a", 3));
  }

  private CandidateFixture candidate(String id) {
    return new CandidateFixture(
        id,
        "Synthetic",
        "Exampleland",
        "City",
        "Engineer",
        "Java",
        "Full-time",
        "5 years",
        List.of());
  }
}
