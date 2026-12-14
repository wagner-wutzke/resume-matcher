package net.wowdev.ai.resume.matcher.evals;

import java.util.List;

public record RetrievalCaseResult(
    String jobId,
    EvaluationStageStatus status,
    EvaluationMetricValue recallAt20,
    int relevantCandidates,
    int retrievedCandidates,
    int relevantCandidatesRetrieved,
    String failureCategory,
    List<String> retrievedCandidateEmails) {

  public RetrievalCaseResult {
    retrievedCandidateEmails = List.copyOf(retrievedCandidateEmails);
  }
}
