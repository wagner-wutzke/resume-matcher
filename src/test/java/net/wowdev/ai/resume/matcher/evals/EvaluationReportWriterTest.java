package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.matching.CandidateRubricScore;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EvaluationReportWriterTest {

  @TempDir Path temporaryDirectory;

  @Test
  void shouldWritePrivacySafeReportWithRoundedMetrics() throws Exception {
    EvaluationReport report = report(EvaluationMode.ALL, EvaluationStageStatus.COMPLETED);
    Path output = temporaryDirectory.resolve("reports/evaluation-report.json");

    new EvaluationReportWriter(new ObjectMapper()).write(report, output);

    String json = Files.readString(output);
    String html = Files.readString(temporaryDirectory.resolve("reports/evaluation-report.html"));
    assertThat(json)
        .contains("\"status\" : \"COMPLETED\"")
        .contains("0.8543")
        .contains("JD-1")
        .doesNotContain(
            "SENSITIVE_POSITION_DESCRIPTION",
            "PRIVATE_CANDIDATE_EVIDENCE",
            "PRIVATE_VECTOR_VALUE=[0.125,0.875]",
            "candidate.private@example.test",
            "PRIVATE_CANDIDATE_ID",
            "Private Candidate Name",
            "PRIVATE_EXPLANATION",
            "PRIVATE_PROMPT",
            "PRIVATE_MODEL_RESPONSE",
            "OPENAI_KEY_SECRET");
    assertThat(html)
        .contains(
            "<style>",
            "Candidate matching report",
            "<table>",
            "<h2>General information</h2>",
            "<h2>Recall@20</h2>",
            "<h2>NDCG@5</h2>",
            "Match Score Accuracy — MAE",
            "Match Score Accuracy — RMSE",
            "<h2>Generated Explanation Evaluation</h2>",
            "<h3>Case status</h3>",
            "<h3>Case results</h3>",
            "Run ID",
            "run-123",
            "sha256:benchmark",
            "0.8543",
            "0.9",
            "1.0",
            "JD-1",
            "JD-2",
            "relevantCandidatesRetrieved",
            "background: #f3f6fb")
        .doesNotContain(
            "<script",
            "http://",
            "https://",
            "SENSITIVE_POSITION_DESCRIPTION",
            "PRIVATE_CANDIDATE_EVIDENCE",
            "PRIVATE_VECTOR_VALUE=[0.125,0.875]",
            "candidate.private@example.test",
            "PRIVATE_CANDIDATE_ID",
            "Private Candidate Name",
            "PRIVATE_EXPLANATION",
            "PRIVATE_PROMPT",
            "PRIVATE_MODEL_RESPONSE",
            "OPENAI_KEY_SECRET");
    assertThat(html.split("<section>")).hasSize(8);
    try (var reportFiles = Files.list(output.getParent())) {
      assertThat(reportFiles).hasSize(2);
    }
  }

  @Test
  void shouldMarkPartiallyFailedRun() {
    EvaluationReport report = report(EvaluationMode.RETRIEVAL, EvaluationStageStatus.FAILED);

    assertThat(report.status()).isEqualTo(EvaluationRunStatus.PARTIAL);
    assertThat(report.failedCases()).isEqualTo(1);
    assertThat(report.completedCases()).isEqualTo(1);
  }

  @Test
  void shouldMarkRunFailedWhenEveryCaseFails() {
    EvaluationReport report = report(EvaluationMode.RETRIEVAL, EvaluationStageStatus.FAILED);
    EvaluationReport allFailed =
        new EvaluationReport(
            report.runId(),
            report.datasetRevision(),
            report.startedAt(),
            report.endedAt(),
            report.mode(),
            report.retrievalK(),
            report.rankingK(),
            report.chatModelId(),
            report.evaluatorId(),
            report.matchingConfiguration(),
            report.integrationMode(),
            1,
            0,
            1,
            0,
            EvaluationRunStatus.FAILED,
            null,
            report.recallAt20(),
            report.ndcgAt5(),
            report.matchScoreMae(),
            report.matchScoreRmse(),
            report.scoreEvaluatorPassRate(),
            report.explanationPassRate(),
            List.of(
                new EvaluationCaseReport(
                    "JD-1",
                    EvaluationRunStatus.FAILED,
                    failedStage(),
                    notSelected(),
                    notSelected(),
                    notSelected())));

    assertThat(allFailed.status()).isEqualTo(EvaluationRunStatus.FAILED);
    assertThat(allFailed.failedCases()).isEqualTo(1);
  }

  @Test
  void shouldMarkCleanupFailureAsRunFailure() {
    EvaluationReport report =
        new EvaluationReportFactory()
            .create(
                metadata(EvaluationMode.ALL),
                List.of(goldenCase()),
                retrievalResult(EvaluationStageStatus.COMPLETED),
                rankingResult(EvaluationStageStatus.COMPLETED),
                explanationResult(EvaluationStageStatus.COMPLETED),
                "CLEANUP_FAILED");

    assertThat(report.status()).isEqualTo(EvaluationRunStatus.FAILED);
    assertThat(report.runFailureCategory()).isEqualTo("CLEANUP_FAILED");
  }

  @Test
  void shouldCountCompletedNotApplicableCasesAsCompleted() {
    EvaluationReport report =
        new EvaluationReportFactory()
            .create(
                metadata(EvaluationMode.RETRIEVAL),
                List.of(goldenCase()),
                new RetrievalEvaluationResult(
                    List.of(
                        new RetrievalCaseResult(
                            "JD-1",
                            EvaluationStageStatus.COMPLETED,
                            EvaluationMetricValue.notApplicable("NO_RELEVANT_CANDIDATES"),
                            0,
                            0,
                            0,
                            null,
                            List.of())),
                    new EvaluationMetricAggregate(null, 0)),
                null,
                null,
                null);

    assertThat(report.status()).isEqualTo(EvaluationRunStatus.COMPLETED);
    assertThat(report.completedCases()).isEqualTo(1);
    assertThat(report.notApplicableCases()).isEqualTo(1);
    assertThat(report.cases().getFirst().retrieval().notApplicableReason())
        .isEqualTo("NO_RELEVANT_CANDIDATES");
  }

  @Test
  void shouldRejectUnsanitizedRunFailureCategory() {
    assertThatThrownBy(
            () ->
                new EvaluationReportFactory()
                    .create(
                        metadata(EvaluationMode.RETRIEVAL),
                        List.of(goldenCase()),
                        retrievalResult(EvaluationStageStatus.COMPLETED),
                        null,
                        null,
                        "provider response contains candidate@example.test"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sanitized");
  }

  @Test
  void shouldReportWriteFailureWithoutRawIoMessage() throws Exception {
    Path directoryTarget = temporaryDirectory.resolve("a-directory");
    Files.createDirectory(directoryTarget);
    assertThatThrownBy(
            () ->
                new EvaluationReportWriter(new ObjectMapper())
                    .write(
                        report(EvaluationMode.ALL, EvaluationStageStatus.COMPLETED),
                        directoryTarget))
        .isInstanceOf(EvaluationReportWriteException.class)
        .hasMessage("Evaluation report write failed");
  }

  @Test
  void shouldFailSafelyWhenHtmlReportCannotBeReplaced() throws Exception {
    Path directory = temporaryDirectory.resolve("reports");
    Files.createDirectory(directory);
    Files.createDirectory(directory.resolve("evaluation-report.html"));

    assertThatThrownBy(
            () ->
                new EvaluationReportWriter(new ObjectMapper())
                    .write(
                        report(EvaluationMode.ALL, EvaluationStageStatus.COMPLETED),
                        directory.resolve("evaluation-report.json")))
        .isInstanceOf(EvaluationReportWriteException.class)
        .hasMessage("Evaluation report write failed");
    assertThat(directory.resolve("evaluation-report.json")).exists();
    try (var reportFiles = Files.list(directory)) {
      assertThat(reportFiles).hasSize(2);
    }
  }

  @Test
  void shouldRejectHtmlPathAsTheConfiguredJsonDestination() {
    Path output = temporaryDirectory.resolve("evaluation-report.html");

    assertThatThrownBy(
            () ->
                new EvaluationReportWriter(new ObjectMapper())
                    .write(report(EvaluationMode.ALL, EvaluationStageStatus.COMPLETED), output))
        .isInstanceOf(EvaluationReportWriteException.class)
        .hasMessage("Evaluation report write failed");
    assertThat(output).doesNotExist();
  }

  private EvaluationReport report(EvaluationMode mode, EvaluationStageStatus secondCaseStatus) {
    return new EvaluationReportFactory()
        .create(
            metadata(mode),
            List.of(goldenCase(), new GoldenJobCase("JD-2", "Another private position", List.of())),
            new RetrievalEvaluationResult(
                List.of(
                    retrievalCase("JD-1", EvaluationStageStatus.COMPLETED),
                    retrievalCase("JD-2", secondCaseStatus)),
                new EvaluationMetricAggregate(0.854321, 1)),
            rankingResult(EvaluationStageStatus.COMPLETED),
            explanationResult(EvaluationStageStatus.COMPLETED),
            null);
  }

  private static EvaluationRunMetadata metadata(EvaluationMode mode) {
    EvaluationProperties properties =
        EvaluationProperties.from(
            Map.of("evaluation.mode", mode.name().toLowerCase()), "candidate-resumes");
    return new EvaluationRunMetadata(
        "run-123",
        "sha256:benchmark",
        Instant.parse("2026-01-01T00:00:00Z"),
        Instant.parse("2026-01-01T00:01:00Z"),
        properties,
        "gpt-model",
        "spring-ai-relevancy",
        new EvaluationMatchingConfiguration(10, 20, 10),
        "LIVE");
  }

  private static GoldenJobCase goldenCase() {
    return new GoldenJobCase(
        "JD-1",
        "SENSITIVE_POSITION_DESCRIPTION",
        List.of(new ExpectedCandidate("candidate.private@example.test", 90)));
  }

  private static RetrievalEvaluationResult retrievalResult(EvaluationStageStatus status) {
    return new RetrievalEvaluationResult(
        List.of(retrievalCase("JD-1", status)),
        new EvaluationMetricAggregate(
            status == EvaluationStageStatus.COMPLETED ? 1.0 : null,
            status == EvaluationStageStatus.COMPLETED ? 1 : 0));
  }

  private static RetrievalCaseResult retrievalCase(String jobId, EvaluationStageStatus status) {
    return new RetrievalCaseResult(
        jobId,
        status,
        status == EvaluationStageStatus.COMPLETED
            ? EvaluationMetricValue.applicable(0.854321)
            : EvaluationMetricValue.notApplicable("RETRIEVAL_UNAVAILABLE"),
        2,
        1,
        1,
        status == EvaluationStageStatus.FAILED ? "RETRIEVAL_UNAVAILABLE" : null,
        status == EvaluationStageStatus.COMPLETED
            ? List.of("candidate.private@example.test")
            : List.of());
  }

  private static RankingEvaluationResult rankingResult(EvaluationStageStatus status) {
    Candidate candidate =
        new Candidate(
            "PRIVATE_CANDIDATE_ID",
            "candidate.private@example.test",
            "Private Candidate Name",
            "Country",
            "City",
            "Engineer",
            "PRIVATE_CANDIDATE_EVIDENCE PRIVATE_VECTOR_VALUE=[0.125,0.875]",
            "Full-time",
            "8 years",
            List.of(),
            List.of());
    RankedCandidate ranked =
        new RankedCandidate(
            candidate,
            1,
            "PRIVATE_EXPLANATION PRIVATE_PROMPT PRIVATE_MODEL_RESPONSE",
            new CandidateRubricScore(BigDecimal.ONE, null));
    RankingCaseResult ranking =
        new RankingCaseResult(
            "JD-1",
            status,
            status == EvaluationStageStatus.COMPLETED
                ? EvaluationMetricValue.applicable(0.9)
                : EvaluationMetricValue.notApplicable("RANKING_FAILED"),
            2,
            1,
            0,
            status == EvaluationStageStatus.FAILED ? "RANKING_FAILED" : null,
            List.of(ranked),
            status == EvaluationStageStatus.COMPLETED
                ? EvaluationMetricValue.applicable(0.0)
                : EvaluationMetricValue.notApplicable("RANKING_FAILED"),
            status == EvaluationStageStatus.COMPLETED
                ? EvaluationMetricValue.applicable(0.0)
                : EvaluationMetricValue.notApplicable("RANKING_FAILED"),
            0,
            0,
            0,
            Map.of("strong match", 1));
    return new RankingEvaluationResult(
        List.of(ranking),
        new EvaluationMetricAggregate(
            status == EvaluationStageStatus.COMPLETED ? 0.9 : null,
            status == EvaluationStageStatus.COMPLETED ? 1 : 0),
        new EvaluationMetricAggregate(0.0, 1),
        new EvaluationMetricAggregate(0.0, 1));
  }

  private static ExplanationEvaluationResult explanationResult(EvaluationStageStatus status) {
    ExplanationCaseResult result =
        new ExplanationCaseResult(
            "JD-1",
            status,
            status == EvaluationStageStatus.COMPLETED
                ? EvaluationMetricValue.applicable(1.0)
                : EvaluationMetricValue.notApplicable("EVALUATOR_FAILED"),
            status == EvaluationStageStatus.COMPLETED ? 1 : 0,
            status == EvaluationStageStatus.COMPLETED ? 1 : 0,
            status == EvaluationStageStatus.FAILED ? 1 : 0,
            status == EvaluationStageStatus.FAILED ? "EVALUATOR_FAILED" : null);
    return new ExplanationEvaluationResult(
        List.of(result),
        new EvaluationMetricAggregate(
            status == EvaluationStageStatus.COMPLETED ? 1.0 : null,
            status == EvaluationStageStatus.COMPLETED ? 1 : 0));
  }

  private static EvaluationStageReport failedStage() {
    return new EvaluationStageReport(
        EvaluationStageStatus.FAILED, null, null, "RETRIEVAL_UNAVAILABLE", Map.of());
  }

  private static EvaluationStageReport notSelected() {
    return new EvaluationStageReport(
        EvaluationStageStatus.NOT_APPLICABLE, null, "NOT_SELECTED", null, Map.of());
  }
}
