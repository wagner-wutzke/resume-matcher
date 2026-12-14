package net.wowdev.ai.resume.matcher.evals;

import java.util.List;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;

public record RankingCaseResult(
    String jobId,
    EvaluationStageStatus status,
    EvaluationMetricValue ndcgAt5,
    int judgedCandidates,
    int rankedJudgedCandidates,
    int unjudgedCandidates,
    String failureCategory,
    List<RankedCandidate> rankedCandidates,
    EvaluationMetricValue meanAbsoluteError,
    EvaluationMetricValue rootMeanSquaredError,
    int scoreEvaluatorPassed,
    int scoreEvaluatorFlagged,
    int scoreEvaluatorFailed,
    java.util.Map<String, Integer> matchingLabelCounts) {

  public RankingCaseResult {
    rankedCandidates = List.copyOf(rankedCandidates);
    matchingLabelCounts = java.util.Map.copyOf(matchingLabelCounts);
  }
}
