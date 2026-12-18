package net.wowdev.ai.resume.matcher.evals;

import java.util.List;

public record RankingEvaluationResult(
    List<RankingCaseResult> cases,
    EvaluationMetricAggregate ndcgAt5,
    EvaluationMetricAggregate matchBandAccuracy) {

  public RankingEvaluationResult {
    cases = List.copyOf(cases);
  }
}
