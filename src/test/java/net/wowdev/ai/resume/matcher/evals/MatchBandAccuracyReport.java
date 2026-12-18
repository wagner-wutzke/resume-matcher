package net.wowdev.ai.resume.matcher.evals;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record MatchBandAccuracyReport(
    EvaluationStageStatus status,
    Double accuracy,
    String notApplicableReason,
    String failureCategory,
    Double coverage,
    int exactMatches,
    int labeledReturnedCandidates,
    int unjudgedReturnedCandidates,
    int labeledCandidatesNotReturned,
    Map<String, Map<String, Integer>> confusionMatrix,
    Map<String, BandClassificationMetrics> perBandMetrics) {

  public MatchBandAccuracyReport {
    confusionMatrix = orderedMatrix(confusionMatrix);
    perBandMetrics = Collections.unmodifiableMap(new LinkedHashMap<>(perBandMetrics));
  }

  private static Map<String, Map<String, Integer>> orderedMatrix(
      Map<String, Map<String, Integer>> matrix) {
    Map<String, Map<String, Integer>> ordered = new LinkedHashMap<>();
    matrix.forEach(
        (row, values) ->
            ordered.put(row, Collections.unmodifiableMap(new LinkedHashMap<>(values))));
    return Collections.unmodifiableMap(ordered);
  }
}
