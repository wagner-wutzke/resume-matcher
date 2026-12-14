package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.matching.CandidateRubricScore;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;
import org.junit.jupiter.api.Test;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.evaluation.Evaluator;

class ExplanationEvaluationRunnerTest {

  private final Evaluator evaluator = mock(Evaluator.class);
  private final ExplanationEvaluationRunner runner = new ExplanationEvaluationRunner(evaluator);

  @Test
  void shouldEvaluateExplanationAgainstPositionAndCandidateEvidence() {
    when(evaluator.evaluate(any())).thenReturn(response(true, 1.0f));

    ExplanationEvaluationResult result =
        runner.evaluate(
            List.of(jobCase()),
            List.of(rankingResult(List.of(rankedCandidate("Evidence: Java work.")))));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.COMPLETED);
    assertThat(result.cases().getFirst().passRate().value()).isEqualTo(1.0);
    assertThat(result.passRate().mean()).isEqualTo(1.0);
    assertThat(result.passRate().observationsIncluded()).isEqualTo(1);
    org.mockito.ArgumentCaptor<EvaluationRequest> request =
        org.mockito.ArgumentCaptor.forClass(EvaluationRequest.class);
    verify(evaluator).evaluate(request.capture());
    assertThat(request.getValue().getUserText()).isEqualTo("Backend position");
    assertThat(request.getValue().getResponseContent()).isEqualTo("Evidence: Java work.");
    String evidence = request.getValue().getDataList().getFirst().getText();
    assertThat(evidence).contains("skills: Java", "experience.title: Backend Engineer");
    assertThat(evidence).doesNotContain("candidate@example.test", "Private Full Name");
  }

  @Test
  void shouldAggregateSuccessfulPassAndFailJudgments() {
    when(evaluator.evaluate(any())).thenReturn(response(true, 1.0f), response(false, 0.0f));

    ExplanationEvaluationResult result =
        runner.evaluate(
            List.of(jobCase()),
            List.of(
                rankingResult(
                    List.of(rankedCandidate("Evidence one."), rankedCandidate("Evidence two.")))));

    assertThat(result.cases().getFirst().passed()).isEqualTo(1);
    assertThat(result.cases().getFirst().explanationsEvaluated()).isEqualTo(2);
    assertThat(result.cases().getFirst().passRate().value()).isEqualTo(0.5);
    assertThat(result.passRate().mean()).isEqualTo(0.5);
  }

  @Test
  void shouldExcludeEvaluatorFailuresFromPassRate() {
    when(evaluator.evaluate(any()))
        .thenReturn(response(true, 1.0f))
        .thenThrow(new IllegalStateException("sensitive provider response"));

    ExplanationEvaluationResult result =
        runner.evaluate(
            List.of(jobCase()),
            List.of(
                rankingResult(
                    List.of(rankedCandidate("Evidence one."), rankedCandidate("Evidence two.")))));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.FAILED);
    assertThat(result.cases().getFirst().failureCategory()).isEqualTo("EVALUATOR_FAILED");
    assertThat(result.cases().getFirst().failed()).isEqualTo(1);
    assertThat(result.cases().getFirst().explanationsEvaluated()).isEqualTo(1);
    assertThat(result.passRate().mean()).isEqualTo(1.0);
    assertThat(result.passRate().observationsIncluded()).isEqualTo(1);
  }

  @Test
  void shouldTreatUnusableEvaluatorOutputAsFailure() {
    when(evaluator.evaluate(any())).thenReturn(null);

    ExplanationEvaluationResult result =
        runner.evaluate(
            List.of(jobCase()), List.of(rankingResult(List.of(rankedCandidate("Explanation.")))));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.FAILED);
    assertThat(result.cases().getFirst().passed()).isZero();
    assertThat(result.cases().getFirst().explanationsEvaluated()).isZero();
    assertThat(result.cases().getFirst().passRate().value()).isNull();
  }

  @Test
  void shouldMarkExplanationStageNotApplicableWhenRankingHasNoResults() {
    ExplanationEvaluationResult result =
        runner.evaluate(List.of(jobCase()), List.of(rankingResult(List.of())));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.NOT_APPLICABLE);
    assertThat(result.cases().getFirst().passRate().reason()).isEqualTo("NO_RANKED_CANDIDATES");
    assertThat(result.passRate().mean()).isNull();
    verify(evaluator, never()).evaluate(any());
  }

  @Test
  void shouldMatchRankingResultsByJobId() {
    when(evaluator.evaluate(any())).thenReturn(response(true, 1.0f));

    ExplanationEvaluationResult result =
        runner.evaluate(
            List.of(new GoldenJobCase("JD-1", "Backend position", List.of())),
            List.of(
                rankingResult("JD-2", List.of(rankedCandidate("Other job."))),
                rankingResult("JD-1", List.of(rankedCandidate("Matching job.")))));

    assertThat(result.cases()).hasSize(1);
    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.COMPLETED);
    verify(evaluator).evaluate(any());
  }

  @Test
  void shouldFailExplanationEvaluationWhenExplanationIsBlank() {
    ExplanationEvaluationResult result =
        runner.evaluate(List.of(jobCase()), List.of(rankingResult(List.of(rankedCandidate(" ")))));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.FAILED);
    assertThat(result.cases().getFirst().failureCategory()).isEqualTo("EVALUATOR_FAILED");
    verify(evaluator, never()).evaluate(any());
  }

  private static GoldenJobCase jobCase() {
    return new GoldenJobCase("JD-1", "Backend position", List.of());
  }

  private static RankingCaseResult rankingResult(List<RankedCandidate> candidates) {
    return rankingResult("JD-1", candidates);
  }

  private static RankingCaseResult rankingResult(String jobId, List<RankedCandidate> candidates) {
    return new RankingCaseResult(
        jobId,
        EvaluationStageStatus.COMPLETED,
        EvaluationMetricValue.applicable(1.0),
        candidates.size(),
        candidates.size(),
        0,
        null,
        candidates,
        EvaluationMetricValue.notApplicable("NOT_EVALUATED"),
        EvaluationMetricValue.notApplicable("NOT_EVALUATED"),
        0,
        0,
        0,
        Map.of());
  }

  private static RankedCandidate rankedCandidate(String explanation) {
    return new RankedCandidate(
        candidate(), 1, explanation, new CandidateRubricScore(BigDecimal.ONE, null));
  }

  private static Candidate candidate() {
    return new Candidate(
        "eval-candidate-1",
        "candidate@example.test",
        "Private Full Name",
        "Example Country",
        "Example City",
        "Backend Engineer",
        "Java",
        "Full-time",
        "8 years",
        List.of(
            new CandidateExperience(
                "Backend Engineer",
                "Example Co",
                "2021-2025",
                "Built services",
                "Improved reliability")),
        List.of("Example certification"));
  }

  private static EvaluationResponse response(boolean passed, float score) {
    return new EvaluationResponse(passed, score, "private feedback", Map.of());
  }
}
