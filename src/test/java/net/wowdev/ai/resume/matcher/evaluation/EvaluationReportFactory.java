package net.wowdev.ai.resume.matcher.evaluation;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class EvaluationReportFactory {

  private final EvaluationMetricCalculator metricCalculator;

  public EvaluationReportFactory(EvaluationMetricCalculator metricCalculator) {
    this.metricCalculator = metricCalculator;
  }

  public EvaluationRunReport create(
      String benchmarkVersion,
      Instant startedAt,
      Instant finishedAt,
      EvaluationProperties properties,
      String modelIdentifier,
      int chunkSize,
      int poolCap,
      int maxResults,
      String integrations,
      List<EvaluationCaseOutcome> outcomes) {
    return create(
        benchmarkVersion,
        startedAt,
        finishedAt,
        properties,
        modelIdentifier,
        "unavailable",
        chunkSize,
        poolCap,
        maxResults,
        integrations,
        outcomes,
        null);
  }

  public EvaluationRunReport create(
      String benchmarkVersion,
      Instant startedAt,
      Instant finishedAt,
      EvaluationProperties properties,
      String modelIdentifier,
      int chunkSize,
      int poolCap,
      int maxResults,
      String integrations,
      List<EvaluationCaseOutcome> outcomes,
      String failureCategory) {
    return create(
        benchmarkVersion,
        startedAt,
        finishedAt,
        properties,
        modelIdentifier,
        "unavailable",
        chunkSize,
        poolCap,
        maxResults,
        integrations,
        outcomes,
        failureCategory);
  }

  public EvaluationRunReport create(
      String benchmarkVersion,
      Instant startedAt,
      Instant finishedAt,
      EvaluationProperties properties,
      String chatModelIdentifier,
      String embeddingModelIdentifier,
      int chunkSize,
      int poolCap,
      int maxResults,
      String integrations,
      List<EvaluationCaseOutcome> outcomes,
      String failureCategory) {
    int completed =
        (int) outcomes.stream().filter(outcome -> outcome.status().equals("COMPLETED")).count();
    int failed = outcomes.size() - completed;
    EvaluationRunStatus status =
        failureCategory == null ? status(completed, failed) : EvaluationRunStatus.FAILED;
    Map<String, MetricAggregate> aggregates = aggregate(outcomes, properties.getMode());
    return new EvaluationRunReport(
        UUID.randomUUID().toString(),
        benchmarkVersion,
        startedAt.toString(),
        finishedAt.toString(),
        properties.getMode().name().toLowerCase(),
        properties.getSplit(),
        status,
        properties.getRetrievalK(),
        properties.getRankingK(),
        properties.getRelevanceThreshold(),
        chatModelIdentifier == null || chatModelIdentifier.isBlank()
            ? "unavailable"
            : chatModelIdentifier,
        embeddingModelIdentifier == null || embeddingModelIdentifier.isBlank()
            ? "unavailable"
            : embeddingModelIdentifier,
        chunkSize,
        poolCap,
        maxResults,
        integrations,
        outcomes.size(),
        completed,
        failed,
        failureCategory,
        aggregates,
        outcomes);
  }

  private EvaluationRunStatus status(int completed, int failed) {
    if (completed == 0) {
      return EvaluationRunStatus.FAILED;
    }
    if (failed > 0) {
      return EvaluationRunStatus.PARTIAL;
    }
    return EvaluationRunStatus.COMPLETED;
  }

  private Map<String, MetricAggregate> aggregate(
      List<EvaluationCaseOutcome> outcomes, EvaluationMode mode) {
    Map<String, MetricAggregate> metrics = new TreeMap<>();
    if (mode != EvaluationMode.RANKING) {
      metrics.put(
          "recallAtK",
          metricCalculator.macroAverage(metricValues(outcomes, EvaluationCaseOutcome::recallAtK)));
    }
    if (mode != EvaluationMode.RETRIEVAL) {
      metrics.put(
          "ndcgAtK",
          metricCalculator.macroAverage(metricValues(outcomes, EvaluationCaseOutcome::ndcgAtK)));
      metrics.put(
          "precisionAtK",
          metricCalculator.macroAverage(
              metricValues(outcomes, EvaluationCaseOutcome::precisionAtK)));
    }
    return Map.copyOf(metrics);
  }

  private List<MetricResult> metricValues(
      List<EvaluationCaseOutcome> outcomes, Function<EvaluationCaseOutcome, MetricResult> metric) {
    return outcomes.stream().map(metric).filter(java.util.Objects::nonNull).toList();
  }
}
