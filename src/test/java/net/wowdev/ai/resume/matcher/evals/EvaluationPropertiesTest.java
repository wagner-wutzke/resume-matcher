package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EvaluationPropertiesTest {

  @TempDir Path tempDir;

  @Test
  void shouldUseIsolatedDefaults() {
    EvaluationProperties properties = EvaluationProperties.from(Map.of(), "candidate-resumes");

    assertThat(properties.dataset()).isEqualTo(EvaluationProperties.DEFAULT_DATASET);
    assertThat(properties.candidateFixtures())
        .isEqualTo(EvaluationProperties.DEFAULT_CANDIDATE_FIXTURES);
    assertThat(properties.mode()).isEqualTo(EvaluationMode.ALL);
    assertThat(properties.retrievalK()).isEqualTo(20);
    assertThat(properties.rankingK()).isEqualTo(5);
    assertThat(properties.relevanceThreshold()).isEqualTo(60);
    assertThat(properties.report()).isEqualTo(EvaluationProperties.DEFAULT_REPORT);
    assertThat(properties.qdrantCollection()).isNotEqualTo("candidate-resumes");
  }

  @Test
  void shouldAcceptPropertyOverrides() {
    EvaluationProperties properties =
        EvaluationProperties.from(
            Map.of(
                "evaluation.dataset", "file:/tmp/golden.json",
                "evaluation.candidate-fixtures", "file:/tmp/candidates.json",
                "evaluation.mode", "explanation",
                "evaluation.retrieval-k", "8",
                "evaluation.ranking-k", "3",
                "evaluation.relevance-threshold", "70",
                "evaluation.report", "target/custom-report.json",
                "evaluation.qdrant-collection", "evaluation-test"),
            "candidate-resumes");

    assertThat(properties.dataset()).isEqualTo("file:/tmp/golden.json");
    assertThat(properties.candidateFixtures()).isEqualTo("file:/tmp/candidates.json");
    assertThat(properties.mode()).isEqualTo(EvaluationMode.EXPLANATION);
    assertThat(properties.retrievalK()).isEqualTo(8);
    assertThat(properties.rankingK()).isEqualTo(3);
    assertThat(properties.relevanceThreshold()).isEqualTo(70);
    assertThat(properties.report()).isEqualTo("target/custom-report.json");
    assertThat(properties.htmlReportPath()).isEqualTo(Path.of("target/custom-report.html"));
    assertThat(properties.qdrantCollection()).isEqualTo("evaluation-test");
  }

  @Test
  void shouldAcceptEverySupportedMode() {
    for (String mode : new String[] {"retrieval", "ranking", "explanation", "all"}) {
      EvaluationProperties properties =
          EvaluationProperties.from(Map.of("evaluation.mode", mode), "candidate-resumes");

      assertThat(properties.mode().name()).isEqualTo(mode.toUpperCase());
    }
  }

  @Test
  void shouldRejectUnsupportedModeAndInvalidNumbers() {
    assertInvalid(Map.of("evaluation.mode", "production"), "evaluation.mode");
    assertInvalid(Map.of("evaluation.retrieval-k", "0"), "positive integer");
    assertInvalid(Map.of("evaluation.ranking-k", "abc"), "positive integer");
    assertInvalid(Map.of("evaluation.relevance-threshold", "101"), "between 1 and 100");
  }

  @Test
  void shouldRejectBlankPathsAndProductionCollectionCollision() {
    assertInvalid(Map.of("evaluation.dataset", " "), "evaluation.dataset");
    assertInvalid(Map.of("evaluation.candidate-fixtures", ""), "candidate-fixtures");
    assertInvalid(Map.of("evaluation.report", " "), "evaluation.report");
    assertInvalid(Map.of("evaluation.qdrant-collection", "candidate-resumes"), "must differ");
  }

  @Test
  void shouldRejectReportPathThatIsNotAFile() {
    assertInvalid(Map.of("evaluation.report", tempDir.toString()), "writable file path");
  }

  @Test
  void shouldRejectReportPathWhenDerivedHtmlTargetIsNotAFile() throws Exception {
    Files.createDirectory(tempDir.resolve("evaluation-report.html"));

    assertInvalid(
        Map.of("evaluation.report", tempDir.resolve("evaluation-report.json").toString()),
        "derived HTML report");
  }

  @Test
  void shouldRejectHtmlAsTheConfiguredJsonReportPath() {
    assertInvalid(
        Map.of("evaluation.report", tempDir.resolve("evaluation-report.html").toString()),
        "non-HTML file extension");
  }

  private static void assertInvalid(Map<String, String> values, String message) {
    assertThatThrownBy(() -> EvaluationProperties.from(values, "candidate-resumes"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(message);
  }
}
