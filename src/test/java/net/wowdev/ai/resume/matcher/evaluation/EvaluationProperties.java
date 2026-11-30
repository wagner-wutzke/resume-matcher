package net.wowdev.ai.resume.matcher.evaluation;

import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class EvaluationProperties {

  private final String dataset;
  private final EvaluationMode mode;
  private final String split;
  private final int retrievalK;
  private final int rankingK;
  private final int relevanceThreshold;
  private final Path report;
  private final String qdrantCollection;

  public EvaluationProperties(
      @Value("${evaluation.dataset:classpath:evaluation/candidate-matching-v1.json}")
          String dataset,
      @Value("${evaluation.mode:full}") String mode,
      @Value("${evaluation.split:evaluation}") String split,
      @Value("${evaluation.retrieval-k:20}") String retrievalK,
      @Value("${evaluation.ranking-k:10}") String rankingK,
      @Value("${evaluation.relevance-threshold:1}") String relevanceThreshold,
      @Value("${evaluation.report:target/evaluation/evaluation-report.json}") String report,
      @Value("${evaluation.qdrant.collection:candidate-matching-evaluation}")
          String qdrantCollection,
      @Value("${QDRANT_COLLECTION:candidate-resumes}") String productionCollection) {
    this.dataset = requireText(dataset, "evaluation.dataset");
    this.mode = EvaluationMode.parse(requireText(mode, "evaluation.mode"));
    this.split = validateSplit(split);
    this.retrievalK = positiveInteger(retrievalK, "evaluation.retrieval-k");
    this.rankingK = positiveInteger(rankingK, "evaluation.ranking-k");
    this.relevanceThreshold = positiveInteger(relevanceThreshold, "evaluation.relevance-threshold");
    this.report = reportPath(report);
    this.qdrantCollection = requireText(qdrantCollection, "evaluation.qdrant.collection");
    String configuredProductionCollection =
        requireText(productionCollection, "spring.ai.vectorstore.qdrant.collection-name");
    if (this.qdrantCollection.equals(configuredProductionCollection)) {
      throw new EvaluationConfigurationException(
          "Evaluation Qdrant collection must differ from the production collection");
    }
  }

  public String getDataset() {
    return dataset;
  }

  public EvaluationMode getMode() {
    return mode;
  }

  public String getSplit() {
    return split;
  }

  public int getRetrievalK() {
    return retrievalK;
  }

  public int getRankingK() {
    return rankingK;
  }

  public int getRelevanceThreshold() {
    return relevanceThreshold;
  }

  public Path getReport() {
    return report;
  }

  public String getQdrantCollection() {
    return qdrantCollection;
  }

  private String requireText(String value, String property) {
    if (value == null || value.isBlank()) {
      throw new EvaluationConfigurationException(property + " is required");
    }
    return value.trim();
  }

  private String validateSplit(String value) {
    String splitValue = requireText(value, "evaluation.split");
    if (!splitValue.equals("development") && !splitValue.equals("evaluation")) {
      throw new EvaluationConfigurationException(
          "evaluation.split must be development or evaluation");
    }
    return splitValue;
  }

  private int positiveInteger(String value, String property) {
    try {
      int parsed = Integer.parseInt(requireText(value, property));
      if (parsed > 0) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // Keep configuration errors consistent and avoid leaking conversion details.
    }
    throw new EvaluationConfigurationException(property + " must be a positive integer");
  }

  private Path reportPath(String value) {
    try {
      return Path.of(requireText(value, "evaluation.report"));
    } catch (RuntimeException exception) {
      throw new EvaluationConfigurationException("evaluation.report must be a valid path");
    }
  }
}
