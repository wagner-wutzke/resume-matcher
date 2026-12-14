package net.wowdev.ai.resume.matcher.evals;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

public record EvaluationProperties(
    String dataset,
    String candidateFixtures,
    EvaluationMode mode,
    int retrievalK,
    int rankingK,
    int relevanceThreshold,
    String report,
    String qdrantCollection) {

  public static final String DEFAULT_DATASET = "classpath:evals/recruiter-golden-set.json";
  public static final String DEFAULT_CANDIDATE_FIXTURES = "classpath:evals/candidate-fixtures.json";
  public static final String DEFAULT_REPORT = "target/evaluation/evaluation-report.json";
  public static final String DEFAULT_QDRANT_COLLECTION = "candidate-matching-evaluation";

  public static EvaluationProperties from(
      Map<String, String> values, String productionQdrantCollection) {
    String dataset =
        nonBlank(values.getOrDefault("evaluation.dataset", DEFAULT_DATASET), "evaluation.dataset");
    String fixtures =
        nonBlank(
            values.getOrDefault("evaluation.candidate-fixtures", DEFAULT_CANDIDATE_FIXTURES),
            "evaluation.candidate-fixtures");
    EvaluationMode mode = parseMode(values.getOrDefault("evaluation.mode", "all"));
    int retrievalK = positiveInteger(values, "evaluation.retrieval-k", 20);
    int rankingK = positiveInteger(values, "evaluation.ranking-k", 5);
    int relevanceThreshold = positiveInteger(values, "evaluation.relevance-threshold", 60);
    if (relevanceThreshold > 100) {
      throw invalid("evaluation.relevance-threshold must be between 1 and 100");
    }
    String report =
        writableReport(
            nonBlank(
                values.getOrDefault("evaluation.report", DEFAULT_REPORT), "evaluation.report"));
    String collection =
        nonBlank(
            values.getOrDefault("evaluation.qdrant-collection", DEFAULT_QDRANT_COLLECTION),
            "evaluation.qdrant-collection");
    if (collection.equals(productionQdrantCollection)) {
      throw invalid("evaluation.qdrant-collection must differ from the production collection");
    }
    return new EvaluationProperties(
        dataset, fixtures, mode, retrievalK, rankingK, relevanceThreshold, report, collection);
  }

  public static EvaluationProperties fromSystemProperties(String productionQdrantCollection) {
    Map<String, String> values =
        System.getProperties().stringPropertyNames().stream()
            .filter(key -> key.startsWith("evaluation."))
            .collect(Collectors.toUnmodifiableMap(key -> key, System::getProperty));
    return from(values, productionQdrantCollection);
  }

  public Path htmlReportPath() {
    return EvaluationReportPaths.htmlFor(Path.of(report));
  }

  private static EvaluationMode parseMode(String value) {
    try {
      return EvaluationMode.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
    } catch (RuntimeException exception) {
      throw invalid("evaluation.mode must be retrieval, ranking, explanation, or all");
    }
  }

  private static int positiveInteger(Map<String, String> values, String key, int defaultValue) {
    String value = values.get(key);
    try {
      int parsed = value == null ? defaultValue : Integer.parseInt(value.trim());
      if (parsed > 0) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // Return a bounded configuration error without including raw property values.
    }
    throw invalid(key + " must be a positive integer");
  }

  private static String nonBlank(String value, String key) {
    if (value == null || value.isBlank()) {
      throw invalid(key + " must not be blank");
    }
    return value.trim();
  }

  private static String writableReport(String value) {
    Path report;
    try {
      report = Path.of(value).toAbsolutePath().normalize();
    } catch (InvalidPathException exception) {
      throw invalid("evaluation.report must be a valid path");
    }
    if (report.getFileName() == null) {
      throw invalid("evaluation.report must identify a writable file path");
    }
    Path htmlReport = EvaluationReportPaths.htmlFor(report);
    if (EvaluationReportPaths.hasHtmlExtension(report) || report.equals(htmlReport)) {
      throw invalid("evaluation.report must have a non-HTML file extension");
    }
    validateWritableOutput(report, "evaluation.report");
    validateWritableOutput(htmlReport, "derived HTML report");
    return value;
  }

  private static void validateWritableOutput(Path output, String description) {
    if (Files.exists(output)) {
      if (Files.isRegularFile(output) && Files.isWritable(output)) {
        return;
      }
      throw invalid(description + " must identify a writable file path");
    }

    Path writableParent = output.getParent();
    while (writableParent != null && !Files.exists(writableParent)) {
      writableParent = writableParent.getParent();
    }
    if (writableParent != null
        && Files.isDirectory(writableParent)
        && Files.isWritable(writableParent)) {
      return;
    }
    throw invalid(description + " must be in a writable directory");
  }

  private static IllegalArgumentException invalid(String message) {
    return new IllegalArgumentException(message);
  }
}
