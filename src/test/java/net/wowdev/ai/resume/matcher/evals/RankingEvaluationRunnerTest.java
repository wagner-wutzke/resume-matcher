package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.matching.CandidateChunkRanking;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.CandidateRubricScore;
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;
import net.wowdev.ai.resume.matcher.matching.RubricCriterionScore;
import net.wowdev.ai.resume.matcher.matching.RubricWeightsResolver;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.evaluation.Evaluator;

class RankingEvaluationRunnerTest {

  private static final Candidate HIGH = candidate("candidate-high", "high@example.test");
  private static final Candidate LOW = candidate("candidate-low", "low@example.test");
  private static final Candidate UNJUDGED = candidate("candidate-unjudged", "unknown@example.test");
  private final CandidateMatchRanker ranker = mock(CandidateMatchRanker.class);
  private final CandidateMatchAggregator aggregator =
      new CandidateMatchAggregator(
          new net.wowdev.ai.resume.matcher.matching.CandidateMatchingProperties("5", "20", "10"));
  private final RubricWeightsResolver weightsResolver = new RubricWeightsResolver();
  private final RankingEvaluationRunner runner =
      new RankingEvaluationRunner(ranker, aggregator, weightsResolver, 5, null);

  @Test
  void shouldRankFixedJudgedPoolAndCalculateNdcg() {
    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any()))
        .thenReturn(List.of(List.of(ranking(HIGH, 100), ranking(LOW, 20))));

    RankingCaseResult result = runner.evaluateCase(jobCase(), List.of(HIGH, LOW));

    assertThat(result.status()).isEqualTo(EvaluationStageStatus.COMPLETED);
    assertThat(result.ndcgAt5().value()).isEqualTo(1.0);
    assertThat(result.rankedCandidates())
        .extracting(item -> item.candidate().id())
        .containsExactly("candidate-high", "candidate-low");
    verify(ranker).rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any());
  }

  @Test
  void shouldCalculateNdcgFromReturnedOrder() {
    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any()))
        .thenReturn(List.of(List.of(ranking(LOW, 100), ranking(HIGH, 20))));

    RankingCaseResult result = runner.evaluateCase(jobCase(), List.of(HIGH, LOW));

    assertThat(result.status()).isEqualTo(EvaluationStageStatus.COMPLETED);
    assertThat(result.ndcgAt5().value()).isLessThan(1.0);
  }

  @Test
  void shouldMarkRankerFailureWithoutCalculatingScore() {
    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any()))
        .thenThrow(new IllegalStateException("private model output"));

    RankingCaseResult result = runner.evaluateCase(jobCase(), List.of(HIGH, LOW));

    assertThat(result.status()).isEqualTo(EvaluationStageStatus.FAILED);
    assertThat(result.failureCategory()).isEqualTo("RANKING_FAILED");
    assertThat(result.ndcgAt5().value()).isNull();
    assertThat(result.rankedCandidates()).isEmpty();
  }

  @Test
  void shouldRejectIncompleteOrDuplicateRankerOutput() {
    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any()))
        .thenReturn(List.of(List.of(ranking(HIGH, 100))));

    RankingCaseResult result = runner.evaluateCase(jobCase(), List.of(HIGH, LOW));

    assertThat(result.status()).isEqualTo(EvaluationStageStatus.FAILED);
    assertThat(result.failureCategory()).isEqualTo("RANKING_FAILED");

    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any()))
        .thenReturn(List.of(List.of(ranking(HIGH, 100), ranking(HIGH, 80))));
    assertThat(runner.evaluateCase(jobCase(), List.of(HIGH, LOW)).status())
        .isEqualTo(EvaluationStageStatus.FAILED);
  }

  @Test
  void shouldExcludeUnjudgedCandidateFromNumericComparison() {
    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, UNJUDGED)), any()))
        .thenReturn(List.of(List.of(ranking(HIGH, 100), ranking(UNJUDGED, 50))));

    RankingCaseResult result = runner.evaluateCase(jobCase(), List.of(HIGH, UNJUDGED));

    assertThat(result.rankedCandidates()).hasSize(2);
    assertThat(result.rankedJudgedCandidates()).isEqualTo(1);
    assertThat(result.unjudgedCandidates()).isEqualTo(1);
    assertThat(result.meanAbsoluteError().value()).isEqualTo(0.0);
  }

  @Test
  void shouldCalculateScoreErrorsAndPassScoreContextToEvaluator() {
    Evaluator evaluator = mock(Evaluator.class);
    when(evaluator.evaluate(any()))
        .thenReturn(new EvaluationResponse(false, 0.0f, "PRIVATE_FEEDBACK", Map.of()));
    RankingEvaluationRunner scoreRunner =
        new RankingEvaluationRunner(ranker, aggregator, weightsResolver, 5, evaluator);
    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any()))
        .thenReturn(List.of(List.of(ranking(HIGH, 80), ranking(LOW, 50))));

    RankingCaseResult result = scoreRunner.evaluateCase(jobCase(), List.of(HIGH, LOW));

    assertThat(result.meanAbsoluteError().value()).isEqualTo(25.0);
    assertThat(result.rootMeanSquaredError().value())
        .isCloseTo(25.4951, org.assertj.core.data.Offset.offset(0.0001));
    assertThat(result.scoreEvaluatorFlagged()).isEqualTo(2);
    org.mockito.ArgumentCaptor<EvaluationRequest> request =
        org.mockito.ArgumentCaptor.forClass(EvaluationRequest.class);
    verify(evaluator, org.mockito.Mockito.times(2)).evaluate(request.capture());
    assertThat(request.getAllValues().getFirst().getDataList().getFirst().getText())
        .contains(
            "Returned weighted match score: 80.0", "Reference relevance score: 100", "good match");
  }

  @Test
  void shouldRejectMissingFixtureOrPoolDuringBatchPreflight() {
    assertThatThrownBy(
            () -> runner.evaluate(List.of(jobCase()), Map.of(), Map.of("JD-1", List.of(HIGH, LOW))))
        .isInstanceOf(EvaluationDataValidationException.class)
        .hasMessageContaining("fixture is missing");
    assertThatThrownBy(() -> runner.evaluate(List.of(jobCase()), Map.of(), Map.of()))
        .isInstanceOf(EvaluationDataValidationException.class)
        .hasMessageContaining("Ranking pool is missing");
  }

  @Test
  void shouldAggregateOnlySuccessfulApplicableCases() {
    when(ranker.rankChunks(any(JobOffer.class), eq(List.of(HIGH, LOW)), any()))
        .thenReturn(List.of(List.of(ranking(HIGH, 100), ranking(LOW, 20))));

    RankingEvaluationResult result =
        runner.evaluate(
            List.of(jobCase(), new GoldenJobCase("JD-2", "Description", List.of())),
            Map.of(
                HIGH.email(), HIGH,
                LOW.email(), LOW),
            Map.of("JD-1", List.of(HIGH, LOW), "JD-2", List.of()));

    assertThat(result.cases()).hasSize(2);
    assertThat(result.ndcgAt5().observationsIncluded()).isEqualTo(1);
  }

  private static GoldenJobCase jobCase() {
    return new GoldenJobCase(
        "JD-1",
        "Description",
        List.of(new ExpectedCandidate(HIGH.email(), 100), new ExpectedCandidate(LOW.email(), 20)));
  }

  private static Candidate candidate(String id, String email) {
    return new Candidate(
        id,
        email,
        "Fixture",
        "Country",
        "City",
        "Engineer",
        "Java",
        "Full-time",
        "5 years",
        List.of(),
        List.of());
  }

  private static CandidateChunkRanking ranking(Candidate candidate, int totalScore) {
    RubricCriterionScore criterion =
        new RubricCriterionScore(
            BigDecimal.ONE, totalScore, BigDecimal.valueOf(totalScore), "evidence");
    RubricBreakdown breakdown = new RubricBreakdown(criterion, criterion, criterion, criterion);
    return new CandidateChunkRanking(
        candidate.id(),
        0,
        "Evidence explanation",
        new CandidateRubricScore(BigDecimal.valueOf(totalScore), breakdown));
  }
}
