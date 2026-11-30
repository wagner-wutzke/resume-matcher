package net.wowdev.ai.resume.matcher.evaluation;

import java.util.List;
import java.util.Map;

public record EvaluationRunReport(
    String runId,
    String benchmarkVersion,
    String startedAt,
    String finishedAt,
    String mode,
    String split,
    EvaluationRunStatus status,
    int retrievalK,
    int rankingK,
    int relevanceThreshold,
    String chatModelIdentifier,
    String embeddingModelIdentifier,
    int chunkSize,
    int poolCap,
    int maxResults,
    String integrations,
    int selectedCaseCount,
    int completedCaseCount,
    int failedCaseCount,
    String failureCategory,
    Map<String, MetricAggregate> aggregateMetrics,
    List<EvaluationCaseOutcome> cases) {

  public EvaluationRunReport {
    aggregateMetrics = Map.copyOf(aggregateMetrics);
    cases = List.copyOf(cases);
  }
}
