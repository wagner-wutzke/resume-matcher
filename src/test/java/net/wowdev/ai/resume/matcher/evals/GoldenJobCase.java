package net.wowdev.ai.resume.matcher.evals;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record GoldenJobCase(
    String jobId, String jobDescription, List<ExpectedCandidate> expectedCandidates) {
  /**
   * Converts expectedCandidates into a Map<candidateId, relevanceScore> ready for
   * RankingMetrics.ndcgAtK(...).
   */
  public Map<String, Integer> groundTruthScoreMap() {
    if (expectedCandidates == null) {
      return Map.of();
    }
    return expectedCandidates.stream()
        .collect(Collectors.toMap(ExpectedCandidate::email, ExpectedCandidate::relevanceScore));
  }
}
