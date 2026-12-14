package net.wowdev.ai.resume.matcher.evals;

import java.util.List;

public record ExplanationEvaluationResult(
    List<ExplanationCaseResult> cases, EvaluationMetricAggregate passRate) {

  public ExplanationEvaluationResult {
    cases = List.copyOf(cases);
  }
}
