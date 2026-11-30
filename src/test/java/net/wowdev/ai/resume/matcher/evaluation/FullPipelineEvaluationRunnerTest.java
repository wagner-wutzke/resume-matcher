package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FullPipelineEvaluationRunnerTest {

  private RetrievalEvaluationRunner retrievalRunner;
  private RankingEvaluationRunner rankingRunner;
  private FullPipelineEvaluationRunner runner;

  @BeforeEach
  void setUp() {
    retrievalRunner = mock(RetrievalEvaluationRunner.class);
    rankingRunner = mock(RankingEvaluationRunner.class);
    runner = new FullPipelineEvaluationRunner(retrievalRunner, rankingRunner, properties());
  }

  @Test
  void evaluate_reportsRetrievalAndConditionalRankingIndependently() {
    EvaluationCase evaluationCase = evaluationCase();
    List<CandidateFixture> retrieved = List.of(candidate("candidate-a"), candidate("candidate-c"));
    when(retrievalRunner.evaluate(List.of(evaluationCase)))
        .thenReturn(
            new RetrievalEvaluationResult(
                List.of(
                    EvaluationCaseOutcome.retrievalCompleted(
                        "case-a", MetricResult.available(0.5), 2, 2)),
                null,
                Map.of("case-a", retrieved)));
    when(rankingRunner.evaluatePool(eq(evaluationCase), eq(retrieved), anyInt(), anyInt()))
        .thenReturn(
            EvaluationCaseOutcome.rankingCompleted(
                "case-a", MetricResult.available(0.75), MetricResult.available(0.5), 2, 2));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(evaluationCase)).cases().getFirst();

    assertEquals("COMPLETED", outcome.status());
    assertEquals("RETRIEVED_CANDIDATE_POOL", outcome.rankingPopulation());
    assertEquals(0.5, outcome.recallAtK().value());
    assertEquals(0.75, outcome.ndcgAtK().value());
    assertEquals(2, outcome.corpusRelevantCandidateCount());
    assertEquals(2, outcome.retrievedCandidateCount());
    verify(rankingRunner).evaluatePool(eq(evaluationCase), eq(retrieved), anyInt(), anyInt());
  }

  @Test
  void evaluate_doesNotRankCandidatesMissedByRetrieval() {
    EvaluationCase evaluationCase = evaluationCase();
    when(retrievalRunner.evaluate(List.of(evaluationCase)))
        .thenReturn(
            new RetrievalEvaluationResult(
                List.of(
                    EvaluationCaseOutcome.retrievalCompleted(
                        "case-a", MetricResult.available(0.0), 2, 0)),
                null,
                Map.of("case-a", List.of())));
    when(rankingRunner.evaluatePool(eq(evaluationCase), eq(List.of()), anyInt(), anyInt()))
        .thenReturn(
            EvaluationCaseOutcome.rankingCompleted(
                "case-a",
                MetricResult.notApplicable("ZERO_IDEAL_DISCOUNTED_GAIN"),
                MetricResult.notApplicable("NO_RANKED_CANDIDATES"),
                0,
                0));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(evaluationCase)).cases().getFirst();

    assertEquals("COMPLETED", outcome.status());
    assertEquals(0.0, outcome.recallAtK().value());
    assertEquals("NOT_APPLICABLE", outcome.ndcgAtK().status());
    assertEquals(0, outcome.rankedCandidateCount());
  }

  @Test
  void evaluate_preservesRetrievalScoreWhenRankingFails() {
    EvaluationCase evaluationCase = evaluationCase();
    when(retrievalRunner.evaluate(List.of(evaluationCase)))
        .thenReturn(
            new RetrievalEvaluationResult(
                List.of(
                    EvaluationCaseOutcome.retrievalCompleted(
                        "case-a", MetricResult.available(1.0), 2, 2)),
                null,
                Map.of("case-a", List.of(candidate("candidate-a"), candidate("candidate-c")))));
    when(rankingRunner.evaluatePool(eq(evaluationCase), any(), anyInt(), anyInt()))
        .thenReturn(EvaluationCaseOutcome.failed("case-a", "RANKING_FAILED"));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(evaluationCase)).cases().getFirst();

    assertEquals("FAILED", outcome.status());
    assertEquals(1.0, outcome.recallAtK().value());
    assertEquals("RANKING_FAILED", outcome.failureCategory());
    assertNull(outcome.ndcgAtK());
  }

  @Test
  void evaluate_preservesRetrievalFailureAndDoesNotCallRanker() {
    EvaluationCase evaluationCase = evaluationCase();
    when(retrievalRunner.evaluate(List.of(evaluationCase)))
        .thenReturn(
            new RetrievalEvaluationResult(
                List.of(EvaluationCaseOutcome.failed("case-a", "RETRIEVAL_UNAVAILABLE")),
                null,
                Map.of("case-a", List.of())));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(evaluationCase)).cases().getFirst();

    assertEquals("FAILED", outcome.status());
    assertEquals("RETRIEVAL_UNAVAILABLE", outcome.failureCategory());
    verify(rankingRunner, never()).evaluatePool(eq(evaluationCase), any(), anyInt(), anyInt());
  }

  @Test
  void evaluate_propagatesCollectionCleanupFailure() {
    EvaluationCase evaluationCase = evaluationCase();
    when(retrievalRunner.evaluate(List.of(evaluationCase)))
        .thenReturn(
            new RetrievalEvaluationResult(
                List.of(
                    EvaluationCaseOutcome.retrievalCompleted(
                        "case-a", MetricResult.available(0.5), 2, 1)),
                "EVALUATION_COLLECTION_CLEANUP_FAILED",
                Map.of("case-a", List.of(candidate("candidate-a")))));
    when(rankingRunner.evaluatePool(eq(evaluationCase), any(), anyInt(), anyInt()))
        .thenReturn(
            EvaluationCaseOutcome.rankingCompleted(
                "case-a", MetricResult.available(1.0), MetricResult.available(1.0), 1, 1));

    FullPipelineEvaluationResult result = runner.evaluate(List.of(evaluationCase));

    assertEquals("EVALUATION_COLLECTION_CLEANUP_FAILED", result.cleanupFailureCategory());
  }

  private EvaluationProperties properties() {
    return new EvaluationProperties(
        "benchmark.json",
        "full",
        "evaluation",
        "20",
        "10",
        "1",
        "report.json",
        "evaluation-collection",
        "candidate-resumes");
  }

  private EvaluationCase evaluationCase() {
    return new EvaluationCase(
        "case-a",
        "evaluation",
        new PositionFixture(
            "Engineer", "Example", "Build services", "Java", 5, "Remote", "Full-time"),
        List.of(candidate("candidate-a"), candidate("candidate-b"), candidate("candidate-c")),
        List.of("candidate-a", "candidate-b", "candidate-c"),
        Map.of("candidate-a", 3, "candidate-b", 0, "candidate-c", 1));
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
        List.of(
            new CandidateExperience(
                "Engineer",
                "Sample Studio",
                "2021-2024",
                "Synthetic responsibilities",
                "Synthetic result")));
  }
}
