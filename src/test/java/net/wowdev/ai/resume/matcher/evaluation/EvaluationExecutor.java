package net.wowdev.ai.resume.matcher.evaluation;

import java.time.Instant;
import java.util.List;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchingProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class EvaluationExecutor {

  private static final String LIVE_INTEGRATIONS = "LIVE";

  private final EvaluationBenchmarkLoader benchmarkLoader;
  private final EvaluationProperties properties;
  private final RankingEvaluationRunner rankingRunner;
  private final RetrievalEvaluationRunner retrievalRunner;
  private final FullPipelineEvaluationRunner fullPipelineRunner;
  private final EvaluationReportFactory reportFactory;
  private final EvaluationReportWriter reportWriter;
  private final CandidateMatchingProperties matchingProperties;
  private final String modelIdentifier;
  private final String embeddingModelIdentifier;

  public EvaluationExecutor(
      EvaluationBenchmarkLoader benchmarkLoader,
      EvaluationProperties properties,
      RankingEvaluationRunner rankingRunner,
      RetrievalEvaluationRunner retrievalRunner,
      FullPipelineEvaluationRunner fullPipelineRunner,
      EvaluationReportFactory reportFactory,
      EvaluationReportWriter reportWriter,
      CandidateMatchingProperties matchingProperties,
      @Value("${spring.ai.openai.chat.model:unavailable}") String modelIdentifier,
      @Value("${spring.ai.openai.embedding.options.model:unavailable}")
          String embeddingModelIdentifier) {
    this.benchmarkLoader = benchmarkLoader;
    this.properties = properties;
    this.rankingRunner = rankingRunner;
    this.retrievalRunner = retrievalRunner;
    this.fullPipelineRunner = fullPipelineRunner;
    this.reportFactory = reportFactory;
    this.reportWriter = reportWriter;
    this.matchingProperties = matchingProperties;
    this.modelIdentifier = modelIdentifier;
    this.embeddingModelIdentifier = embeddingModelIdentifier;
  }

  public EvaluationRunReport run() {
    EvaluationBenchmark benchmark = benchmarkLoader.load(properties.getDataset());
    validateRelevanceThreshold(benchmark.relevanceScale());
    List<EvaluationCase> selectedCases =
        benchmark.cases().stream()
            .filter(item -> item.split().equals(properties.getSplit()))
            .toList();
    if (selectedCases.isEmpty()) {
      throw new EvaluationBenchmarkException("No cases match the configured evaluation split");
    }

    Instant startedAt = Instant.now();
    RunStages stages = runStages(selectedCases);
    Instant finishedAt = Instant.now();
    EvaluationRunReport report =
        reportFactory.create(
            benchmark.version(),
            startedAt,
            finishedAt,
            properties,
            modelIdentifier,
            embeddingModelIdentifier,
            matchingProperties.getChunkSize(),
            matchingProperties.getPoolCap(),
            matchingProperties.getMaxResults(),
            LIVE_INTEGRATIONS,
            stages.outcomes(),
            stages.failureCategory());
    reportWriter.write(report, properties.getReport());
    if (report.status() != EvaluationRunStatus.COMPLETED) {
      throw new EvaluationExecutionException(report.status());
    }
    return report;
  }

  private RunStages runStages(List<EvaluationCase> cases) {
    return switch (properties.getMode()) {
      case RANKING ->
          new RunStages(
              rankingRunner.evaluate(
                  cases, properties.getRankingK(), properties.getRelevanceThreshold()),
              null);
      case RETRIEVAL -> {
        RetrievalEvaluationResult result = retrievalRunner.evaluate(cases);
        yield new RunStages(result.cases(), result.cleanupFailureCategory());
      }
      case FULL -> {
        FullPipelineEvaluationResult result = fullPipelineRunner.evaluate(cases);
        yield new RunStages(result.cases(), result.cleanupFailureCategory());
      }
    };
  }

  private void validateRelevanceThreshold(RelevanceScale scale) {
    int threshold = properties.getRelevanceThreshold();
    if (threshold <= scale.minimum() || threshold > scale.maximum()) {
      throw new EvaluationConfigurationException(
          "evaluation.relevance-threshold must be within the benchmark relevance scale");
    }
  }

  private record RunStages(List<EvaluationCaseOutcome> outcomes, String failureCategory) {}
}
