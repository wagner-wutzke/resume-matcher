package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class EvaluationPropertiesTest {

  @Test
  void constructor_usesDesignDefaults() {
    EvaluationProperties properties =
        properties(
            "classpath:evaluation/candidate-matching-v1.json",
            "full",
            "evaluation",
            "20",
            "10",
            "1",
            "target/evaluation/evaluation-report.json",
            "candidate-matching-evaluation",
            "candidate-resumes");

    assertEquals("classpath:evaluation/candidate-matching-v1.json", properties.getDataset());
    assertEquals(EvaluationMode.FULL, properties.getMode());
    assertEquals("evaluation", properties.getSplit());
    assertEquals(20, properties.getRetrievalK());
    assertEquals(10, properties.getRankingK());
    assertEquals(1, properties.getRelevanceThreshold());
    assertEquals("target/evaluation/evaluation-report.json", properties.getReport().toString());
    assertEquals("candidate-matching-evaluation", properties.getQdrantCollection());
  }

  @Test
  void constructor_acceptsOverrides() {
    EvaluationProperties properties =
        properties(
            "/tmp/benchmark.json",
            "ranking",
            "development",
            "7",
            "4",
            "2",
            "/tmp/evaluation.json",
            "eval-isolated",
            "candidate-resumes");

    assertEquals("/tmp/benchmark.json", properties.getDataset());
    assertEquals(EvaluationMode.RANKING, properties.getMode());
    assertEquals("development", properties.getSplit());
    assertEquals(7, properties.getRetrievalK());
    assertEquals(4, properties.getRankingK());
    assertEquals(2, properties.getRelevanceThreshold());
    assertEquals("/tmp/evaluation.json", properties.getReport().toString());
    assertEquals("eval-isolated", properties.getQdrantCollection());
  }

  @Test
  void constructor_acceptsRetrievalMode() {
    EvaluationProperties properties =
        properties(
            "benchmark.json",
            "retrieval",
            "evaluation",
            "1",
            "1",
            "1",
            "report.json",
            "eval-collection",
            "candidate-resumes");

    assertEquals(EvaluationMode.RETRIEVAL, properties.getMode());
  }

  @Test
  void constructor_rejectsInvalidMode() {
    assertInvalid(
        "benchmark.json",
        "combined",
        "evaluation",
        "20",
        "10",
        "1",
        "report.json",
        "eval",
        "production",
        "evaluation.mode must be retrieval, ranking, or full");
  }

  @Test
  void constructor_rejectsInvalidSplit() {
    assertInvalid(
        "benchmark.json",
        "full",
        "validation",
        "20",
        "10",
        "1",
        "report.json",
        "eval",
        "production",
        "evaluation.split must be development or evaluation");
  }

  @Test
  void constructor_rejectsNonPositiveOrMalformedCutoffs() {
    assertInvalid(
        "benchmark.json",
        "full",
        "evaluation",
        "0",
        "10",
        "1",
        "report.json",
        "eval",
        "production",
        "evaluation.retrieval-k must be a positive integer");
    assertInvalid(
        "benchmark.json",
        "full",
        "evaluation",
        "20",
        "ten",
        "1",
        "report.json",
        "eval",
        "production",
        "evaluation.ranking-k must be a positive integer");
    assertInvalid(
        "benchmark.json",
        "full",
        "evaluation",
        "20",
        "10",
        "-1",
        "report.json",
        "eval",
        "production",
        "evaluation.relevance-threshold must be a positive integer");
  }

  @Test
  void constructor_rejectsMissingDatasetOrReportPath() {
    assertInvalid(
        " ",
        "full",
        "evaluation",
        "20",
        "10",
        "1",
        "report.json",
        "eval",
        "production",
        "evaluation.dataset is required");
    assertInvalid(
        "benchmark.json",
        "full",
        "evaluation",
        "20",
        "10",
        "1",
        " ",
        "eval",
        "production",
        "evaluation.report must be a valid path");
  }

  @Test
  void constructor_rejectsEvaluationCollectionMatchingProduction() {
    assertInvalid(
        "benchmark.json",
        "full",
        "evaluation",
        "20",
        "10",
        "1",
        "report.json",
        "candidate-resumes",
        "candidate-resumes",
        "Evaluation Qdrant collection must differ from the production collection");
  }

  @Test
  void constructor_rejectsMissingCollectionNames() {
    assertInvalid(
        "benchmark.json",
        "full",
        "evaluation",
        "20",
        "10",
        "1",
        "report.json",
        " ",
        "candidate-resumes",
        "evaluation.qdrant.collection is required");
  }

  private void assertInvalid(
      String dataset,
      String mode,
      String split,
      String retrievalK,
      String rankingK,
      String threshold,
      String report,
      String evaluationCollection,
      String productionCollection,
      String message) {
    EvaluationConfigurationException exception =
        assertThrows(
            EvaluationConfigurationException.class,
            () ->
                properties(
                    dataset,
                    mode,
                    split,
                    retrievalK,
                    rankingK,
                    threshold,
                    report,
                    evaluationCollection,
                    productionCollection));

    assertEquals(message, exception.getMessage());
  }

  private EvaluationProperties properties(
      String dataset,
      String mode,
      String split,
      String retrievalK,
      String rankingK,
      String threshold,
      String report,
      String evaluationCollection,
      String productionCollection) {
    return new EvaluationProperties(
        dataset,
        mode,
        split,
        retrievalK,
        rankingK,
        threshold,
        report,
        evaluationCollection,
        productionCollection);
  }
}
