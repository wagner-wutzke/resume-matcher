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
    List<RankedCandidate> rankedCandidates) {

  public RankingCaseResult {
    rankedCandidates = List.copyOf(rankedCandidates);
  }
}
