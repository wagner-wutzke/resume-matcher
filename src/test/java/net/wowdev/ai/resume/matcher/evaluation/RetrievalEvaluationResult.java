package net.wowdev.ai.resume.matcher.evaluation;

import java.util.List;
import java.util.Map;

public record RetrievalEvaluationResult(
    List<EvaluationCaseOutcome> cases,
    String cleanupFailureCategory,
    Map<String, List<CandidateFixture>> retrievedCandidatesByCase) {

  public RetrievalEvaluationResult {
    cases = List.copyOf(cases);
    retrievedCandidatesByCase =
        retrievedCandidatesByCase.entrySet().stream()
            .collect(
                java.util.stream.Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
  }
}
