package net.wowdev.ai.resume.matcher.evaluation;

public record EvaluationCaseOutcome(
    String caseId,
    String status,
    MetricResult recallAtK,
    MetricResult ndcgAtK,
    MetricResult precisionAtK,
    int corpusRelevantCandidateCount,
    int retrievedCandidateCount,
    int rankedCandidateCount,
    String rankingPopulation,
    String failureCategory) {

  private static final String FIXED_BENCHMARK_POOL = "FIXED_BENCHMARK_POOL";
  private static final String RETRIEVED_CANDIDATE_POOL = "RETRIEVED_CANDIDATE_POOL";

  public static EvaluationCaseOutcome rankingCompleted(
      String caseId,
      MetricResult ndcgAtK,
      MetricResult precisionAtK,
      int relevantCandidateCount,
      int rankedCandidateCount) {
    return new EvaluationCaseOutcome(
        caseId,
        "COMPLETED",
        null,
        ndcgAtK,
        precisionAtK,
        relevantCandidateCount,
        0,
        rankedCandidateCount,
        FIXED_BENCHMARK_POOL,
        null);
  }

  public static EvaluationCaseOutcome retrievalCompleted(
      String caseId,
      MetricResult recallAtK,
      int corpusRelevantCandidateCount,
      int retrievedCandidateCount) {
    return new EvaluationCaseOutcome(
        caseId,
        "COMPLETED",
        recallAtK,
        null,
        null,
        corpusRelevantCandidateCount,
        retrievedCandidateCount,
        0,
        null,
        null);
  }

  public static EvaluationCaseOutcome fullCompleted(
      String caseId,
      MetricResult recallAtK,
      MetricResult ndcgAtK,
      MetricResult precisionAtK,
      int corpusRelevantCandidateCount,
      int retrievedCandidateCount,
      int rankedCandidateCount) {
    return new EvaluationCaseOutcome(
        caseId,
        "COMPLETED",
        recallAtK,
        ndcgAtK,
        precisionAtK,
        corpusRelevantCandidateCount,
        retrievedCandidateCount,
        rankedCandidateCount,
        RETRIEVED_CANDIDATE_POOL,
        null);
  }

  public static EvaluationCaseOutcome failedAfterRetrieval(
      String caseId,
      String failureCategory,
      MetricResult recallAtK,
      int corpusRelevantCandidateCount,
      int retrievedCandidateCount) {
    return new EvaluationCaseOutcome(
        caseId,
        "FAILED",
        recallAtK,
        null,
        null,
        corpusRelevantCandidateCount,
        retrievedCandidateCount,
        0,
        RETRIEVED_CANDIDATE_POOL,
        failureCategory);
  }

  public static EvaluationCaseOutcome failed(String caseId, String failureCategory) {
    return new EvaluationCaseOutcome(
        caseId, "FAILED", null, null, null, 0, 0, 0, null, failureCategory);
  }
}
