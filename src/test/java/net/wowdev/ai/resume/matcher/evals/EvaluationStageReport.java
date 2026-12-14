package net.wowdev.ai.resume.matcher.evals;

import java.util.Map;

public record EvaluationStageReport(
    EvaluationStageStatus status,
    Double score,
    String notApplicableReason,
    String failureCategory,
    Map<String, Integer> counts) {

  public EvaluationStageReport {
    counts = Map.copyOf(counts);
  }
}
