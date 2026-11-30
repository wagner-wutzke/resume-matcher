package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.matching.CandidateChunkRanking;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchingProperties;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RankingEvaluationRunnerTest {

  private CandidateMatchRanker ranker;
  private CandidateMatchAggregator aggregator;
  private RankingEvaluationRunner runner;

  @BeforeEach
  void setUp() {
    ranker = mock(CandidateMatchRanker.class);
    aggregator = new CandidateMatchAggregator(new CandidateMatchingProperties("10", "20", "10"));
    runner = new RankingEvaluationRunner(ranker, aggregator, new EvaluationMetricCalculator());
  }

  @Test
  void evaluate_ranksFixedPoolAndScoresOnlyItsHumanLabels() {
    EvaluationCase evaluationCase = evaluationCase("case-a");
    when(ranker.rankChunks(any(JobOffer.class), anyList()))
        .thenReturn(
            List.of(
                List.of(
                    new CandidateChunkRanking("candidate-c", 1, 15, "Synthetic evidence"),
                    new CandidateChunkRanking("candidate-a", 2, 95, "Synthetic evidence"))));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(evaluationCase), 2, 1).getFirst();

    assertEquals("case-a", outcome.caseId());
    assertEquals("COMPLETED", outcome.status());
    assertEquals(2, outcome.corpusRelevantCandidateCount());
    assertEquals(2, outcome.rankedCandidateCount());
    assertEquals("AVAILABLE", outcome.ndcgAtK().status());
    assertEquals("AVAILABLE", outcome.precisionAtK().status());
    verify(ranker).rankChunks(any(JobOffer.class), anyList());
  }

  @Test
  void evaluate_usesProductionRankerAndAggregatorWithoutChangingMatchPercentages() {
    EvaluationCase evaluationCase = evaluationCase("case-a");
    when(ranker.rankChunks(any(JobOffer.class), anyList()))
        .thenReturn(
            List.of(
                List.of(
                    new CandidateChunkRanking("candidate-a", 1, 1, "Synthetic evidence"),
                    new CandidateChunkRanking("candidate-c", 2, 100, "Synthetic evidence"))));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(evaluationCase), 2, 1).getFirst();

    assertEquals(1.0, outcome.ndcgAtK().value(), 0.0000001);
  }

  @Test
  void evaluate_recordsFailureAndContinuesWithNextCase() {
    when(ranker.rankChunks(any(JobOffer.class), anyList()))
        .thenThrow(new IllegalStateException("private provider details"))
        .thenReturn(List.of());

    List<EvaluationCaseOutcome> outcomes =
        runner.evaluate(List.of(evaluationCase("case-a"), evaluationCase("case-b")), 2, 1);

    assertEquals(2, outcomes.size());
    assertEquals("FAILED", outcomes.getFirst().status());
    assertEquals("RANKING_FAILED", outcomes.getFirst().failureCategory());
    assertEquals("COMPLETED", outcomes.getLast().status());
    assertNull(outcomes.getFirst().ndcgAtK());
  }

  @Test
  void evaluate_marksUnknownRankedIdAsInvalidRankingResult() {
    CandidateMatchAggregator invalidAggregator = mock(CandidateMatchAggregator.class);
    RankingEvaluationRunner invalidRunner =
        new RankingEvaluationRunner(ranker, invalidAggregator, new EvaluationMetricCalculator());
    EvaluationCase evaluationCase = evaluationCase("case-a");
    when(ranker.rankChunks(any(JobOffer.class), anyList())).thenReturn(List.of());
    when(invalidAggregator.aggregate(anyList(), any()))
        .thenReturn(
            List.of(
                new net.wowdev.ai.resume.matcher.matching.RankedCandidate(
                    candidate("unknown").toCandidate(), 1, 50, "Synthetic")));

    EvaluationCaseOutcome outcome =
        invalidRunner.evaluate(List.of(evaluationCase), 2, 1).getFirst();

    assertEquals("FAILED", outcome.status());
    assertEquals("INVALID_RANKING_RESULT", outcome.failureCategory());
  }

  @Test
  void evaluate_returnsImmutableOutcomes() {
    when(ranker.rankChunks(any(JobOffer.class), anyList())).thenReturn(List.of());
    List<EvaluationCaseOutcome> outcomes = runner.evaluate(List.of(evaluationCase("case-a")), 2, 1);

    org.junit.jupiter.api.Assertions.assertThrows(
        UnsupportedOperationException.class,
        () -> outcomes.add(EvaluationCaseOutcome.failed("case-b", "RANKING_FAILED")));
  }

  private EvaluationCase evaluationCase(String caseId) {
    return new EvaluationCase(
        caseId,
        "evaluation",
        new PositionFixture(
            "Engineer", "Example", "Build services", "Java", 3, "Remote", "Full-time"),
        List.of(candidate("candidate-a"), candidate("candidate-b"), candidate("candidate-c")),
        List.of("candidate-a", "candidate-c"),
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
        List.of());
  }
}
