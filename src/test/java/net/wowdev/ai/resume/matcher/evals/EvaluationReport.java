package net.wowdev.ai.resume.matcher.evals;

import java.util.List;

public record EvaluationReport(
    String runId,
    String datasetRevision,
    String startedAt,
    String endedAt,
    EvaluationMode mode,
    int retrievalK,
    int rankingK,
    String chatModelId,
    String evaluatorId,
    EvaluationMatchingConfiguration matchingConfiguration,
    String integrationMode,
    int selectedCases,
    int completedCases,
    int failedCases,
    int notApplicableCases,
    EvaluationRunStatus status,
    String runFailureCategory,
    EvaluationMetricSummary recallAt20,
    EvaluationMetricSummary ndcgAt5,
    EvaluationMetricSummary matchScoreMae,
    EvaluationMetricSummary matchScoreRmse,
    EvaluationMetricSummary scoreEvaluatorPassRate,
    EvaluationMetricSummary explanationPassRate,
    List<EvaluationCaseReport> cases) {

  public EvaluationReport {
    cases = List.copyOf(cases);
  }
}
