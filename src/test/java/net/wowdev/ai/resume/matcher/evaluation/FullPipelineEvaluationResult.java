package net.wowdev.ai.resume.matcher.evaluation;

import java.util.List;

public record FullPipelineEvaluationResult(
    List<EvaluationCaseOutcome> cases, String cleanupFailureCategory) {

  public FullPipelineEvaluationResult {
    cases = List.copyOf(cases);
  }
}
