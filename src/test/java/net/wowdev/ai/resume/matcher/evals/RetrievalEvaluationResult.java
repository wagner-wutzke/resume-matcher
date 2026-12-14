package net.wowdev.ai.resume.matcher.evals;

import java.util.List;

public record RetrievalEvaluationResult(
    List<RetrievalCaseResult> cases, EvaluationMetricAggregate recallAt20) {

  public RetrievalEvaluationResult {
    cases = List.copyOf(cases);
  }
}
