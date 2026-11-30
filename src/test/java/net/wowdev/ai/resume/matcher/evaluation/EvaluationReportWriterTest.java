package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EvaluationReportWriterTest {

  @TempDir Path tempDirectory;

  @Test
  void write_producesPrivacySafeJsonAndRoundsMetricValues() throws Exception {
    EvaluationRunReport report = report();
    Path destination = tempDirectory.resolve("nested/report.json");
    EvaluationReportWriter writer = new EvaluationReportWriter(new ObjectMapper());

    writer.write(report, destination);

    String json = Files.readString(destination);
    assertTrue(json.contains("0.1235"));
    assertTrue(json.contains("case-a"));
    assertTrue(!json.contains("Synthetic Profile"));
    assertTrue(!json.contains("candidate-a@evaluation.invalid"));
    assertTrue(!json.contains("private prompt or model output"));
  }

  @Test
  void write_reportsSafeFailureWhenDestinationCannotBeWritten() {
    EvaluationReportWriter writer = new EvaluationReportWriter(new ObjectMapper());
    Path destination =
        tempDirectory.resolve("missing-parent").resolve("child").resolve("report.json");
    try {
      Files.createDirectory(destination.getParent().getParent());
    } catch (Exception ignored) {
      // The directory structure is intentionally made unusable below.
    }
    try {
      Files.createFile(destination.getParent());
    } catch (Exception ignored) {
      // A regular file blocks creating the report's parent directory.
    }

    EvaluationReportException exception =
        assertThrows(EvaluationReportException.class, () -> writer.write(report(), destination));

    assertTrue(!exception.getMessage().contains(destination.toString()));
  }

  private EvaluationRunReport report() {
    EvaluationProperties properties =
        new EvaluationProperties(
            "benchmark.json",
            "ranking",
            "evaluation",
            "20",
            "10",
            "1",
            "target/report.json",
            "evaluation-collection",
            "candidate-resumes");
    return new EvaluationReportFactory(new EvaluationMetricCalculator())
        .create(
            "1.0",
            Instant.parse("2026-11-29T12:00:00Z"),
            Instant.parse("2026-11-29T12:00:05Z"),
            properties,
            "model-test",
            10,
            20,
            10,
            "DETERMINISTIC",
            List.of(
                EvaluationCaseOutcome.rankingCompleted(
                    "case-a",
                    MetricResult.available(0.123456),
                    MetricResult.available(0.5),
                    2,
                    2)));
  }
}
