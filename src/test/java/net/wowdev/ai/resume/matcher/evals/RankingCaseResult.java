package net.wowdev.ai.resume.matcher.evals;

import java.util.List;
import java.util.Map;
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
    Map<String, Integer> matchingLabelCounts,
    MatchBandAccuracyResult matchBandAccuracy) {

  public RankingCaseResult {
    rankedCandidates = List.copyOf(rankedCandidates);
    matchingLabelCounts = Map.copyOf(matchingLabelCounts);
  }
}
