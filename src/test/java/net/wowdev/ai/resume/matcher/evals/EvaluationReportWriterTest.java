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
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;
import net.wowdev.ai.resume.matcher.matching.RubricCriterionScore;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EvaluationReportWriterTest {

  @TempDir Path temporaryDirectory;

  @Test
  void shouldWriteReportWithRubricCitationsAndSanitizedCandidateIdentity() throws Exception {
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
            "second.private@example.test",
            "PRIVATE_CANDIDATE_ID_2",
            "Another Private Candidate",
            "SECOND_PRIVATE_PROFILE_EVIDENCE",
            "SECOND_PRIVATE_EXPLANATION",
            "PRIVATE_EXPLANATION",
            "PRIVATE_PROMPT",
            "PRIVATE_MODEL_RESPONSE",
            "OPENAI_KEY_SECRET");
    var rubric = new ObjectMapper().readTree(json).at("/cases/0/rubricCandidates/0");
    assertThat(rubric.path("candidateId").asText()).isEqualTo("candidate-001");
    assertThat(rubric.path("rank").asInt()).isEqualTo(1);
    assertThat(rubric.path("weightedTotalScore").decimalValue()).isEqualByComparingTo("75.0");
    assertThat(rubric.at("/rubricBreakdown/requiredSkills/weight").decimalValue())
        .isEqualByComparingTo("25");
    assertThat(rubric.at("/rubricBreakdown/requiredSkills/rawScore").asInt()).isEqualTo(3);
    assertThat(rubric.at("/rubricBreakdown/requiredSkills/weightedScore").decimalValue())
        .isEqualByComparingTo("15.0");
    assertThat(rubric.at("/rubricBreakdown/requiredSkills/citation").asText())
        .isEqualTo("PRIVATE_CITATION_SKILLS <script>alert('x')</script>");
    assertThat(rubric.at("/rubricBreakdown/yearsOfExperience/citation").asText())
        .isEqualTo("YEARS_CITATION");
    assertThat(rubric.at("/rubricBreakdown/professionalExperience/citation").asText())
        .isEqualTo("EXPERIENCE_CITATION");
    assertThat(rubric.at("/rubricBreakdown/certifications/citation").asText())
        .isEqualTo("CERTIFICATION_CITATION");
    assertThat(rubric.path("rubricBreakdown").has("requiredSkills")).isTrue();
    assertThat(rubric.path("rubricBreakdown").has("yearsOfExperience")).isTrue();
    assertThat(rubric.path("rubricBreakdown").has("professionalExperience")).isTrue();
    assertThat(rubric.path("rubricBreakdown").has("certifications")).isTrue();
    assertThat(
            new ObjectMapper()
                .readTree(json)
                .at("/cases/0/rubricCandidates/1/candidateId")
                .asText())
        .isEqualTo("candidate-002");
    var reportJson = new ObjectMapper().readTree(json);
    assertThat(reportJson.at("/matchBandAccuracy/value").asDouble()).isEqualTo(1.0);
    assertThat(reportJson.at("/cases/0/matchBandAccuracy/accuracy").asDouble()).isEqualTo(1.0);
    assertThat(reportJson.at("/cases/0/matchBandAccuracy/exactMatches").asInt()).isEqualTo(2);
    assertThat(
            reportJson
                .at("/cases/0/matchBandAccuracy/confusionMatrix/good match/good match")
                .asInt())
        .isEqualTo(2);
    assertThat(json)
        .doesNotContain(
            "matchScoreMae",
            "matchScoreRmse",
            "scoreEvaluatorPassRate",
            "evaluatorPassed",
            "evaluatorFlagged",
            "rmseHundredths");
    assertThat(html)
        .contains(
            "<style>",
            "Candidate matching report",
            "<table>",
            "<h2>General information</h2>",
            "<h2>Recall@20</h2>",
            "<h2>NDCG@5</h2>",
            "<h2>Match Band Accuracy</h2>",
            "Returned Score Bands (descriptive only)",
            "<h2>Candidate Rubric Details</h2>",
            "candidate-001",
            "candidate-002",
            "exact=2/2",
            "good match → no match=0, low match=0, good match=2, strong match=0",
            "Weighted total",
            "Evidence citation",
            "PRIVATE_CITATION_SKILLS &lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;",
            "YEARS_CITATION",
            "EXPERIENCE_CITATION",
            "CERTIFICATION_CITATION",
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
            "Returned Score Bands (descriptive only)",
            "Descriptive distribution only; not a rubric accuracy measure.",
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
            "second.private@example.test",
            "PRIVATE_CANDIDATE_ID_2",
            "Another Private Candidate",
            "SECOND_PRIVATE_PROFILE_EVIDENCE",
            "SECOND_PRIVATE_EXPLANATION",
            "PRIVATE_EXPLANATION",
            "PRIVATE_PROMPT",
            "PRIVATE_MODEL_RESPONSE",
            "OPENAI_KEY_SECRET");
    assertThat(html)
        .doesNotContain(
            "Match Score Accuracy", "evaluatorFlagged", "MAE", "RMSE", "scoreEvaluatorPassRate");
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
            report.matchBandAccuracy(),
            report.explanationPassRate(),
            List.of(
                new EvaluationCaseReport(
                    "JD-1",
                    EvaluationRunStatus.FAILED,
                    failedStage(),
                    notSelected(),
                    notSelectedAccuracy(),
                    notSelected(),
                    notSelected(),
                    List.of())));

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
        List.of(new ExpectedCandidate("candidate.private@example.test", "strong match")));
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
    Candidate secondCandidate =
        new Candidate(
            "PRIVATE_CANDIDATE_ID_2",
            "second.private@example.test",
            "Another Private Candidate",
            "Country",
            "City",
            "Engineer",
            "SECOND_PRIVATE_PROFILE_EVIDENCE",
            "Full-time",
            "6 years",
            List.of(),
            List.of());
    RankedCandidate ranked =
        new RankedCandidate(
            candidate,
            1,
            "PRIVATE_EXPLANATION PRIVATE_PROMPT PRIVATE_MODEL_RESPONSE",
            rubricScore());
    RankedCandidate secondRanked =
        new RankedCandidate(secondCandidate, 2, "SECOND_PRIVATE_EXPLANATION", rubricScore());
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
            List.of(ranked, secondRanked),
            Map.of("good match", 2),
            EvaluationMetricCalculator.matchBandAccuracy(
                List.of(ranked, secondRanked),
                Map.of(
                    "candidate.private@example.test", "good match",
                    "second.private@example.test", "good match")));
    return new RankingEvaluationResult(
        List.of(ranking),
        new EvaluationMetricAggregate(
            status == EvaluationStageStatus.COMPLETED ? 0.9 : null,
            status == EvaluationStageStatus.COMPLETED ? 1 : 0),
        new EvaluationMetricAggregate(
            status == EvaluationStageStatus.COMPLETED ? 1.0 : null,
            status == EvaluationStageStatus.COMPLETED ? 1 : 0));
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

  private static CandidateRubricScore rubricScore() {
    RubricCriterionScore skills =
        new RubricCriterionScore(
            BigDecimal.valueOf(25),
            3,
            BigDecimal.valueOf(15.0),
            "PRIVATE_CITATION_SKILLS <script>alert('x')</script>");
    RubricCriterionScore years =
        new RubricCriterionScore(
            BigDecimal.valueOf(25), 4, BigDecimal.valueOf(20.0), "YEARS_CITATION");
    RubricCriterionScore experience =
        new RubricCriterionScore(
            BigDecimal.valueOf(25), 3, BigDecimal.valueOf(15.0), "EXPERIENCE_CITATION");
    RubricCriterionScore certifications =
        new RubricCriterionScore(
            BigDecimal.valueOf(25), 5, BigDecimal.valueOf(25.0), "CERTIFICATION_CITATION");
    return new CandidateRubricScore(
        BigDecimal.valueOf(75.0), new RubricBreakdown(skills, years, experience, certifications));
  }

  private static EvaluationStageReport failedStage() {
    return new EvaluationStageReport(
        EvaluationStageStatus.FAILED, null, null, "RETRIEVAL_UNAVAILABLE", Map.of());
  }

  private static EvaluationStageReport notSelected() {
    return new EvaluationStageReport(
        EvaluationStageStatus.NOT_APPLICABLE, null, "NOT_SELECTED", null, Map.of());
  }

  private static MatchBandAccuracyReport notSelectedAccuracy() {
    return new MatchBandAccuracyReport(
        EvaluationStageStatus.NOT_APPLICABLE,
        null,
        "NOT_SELECTED",
        null,
        null,
        0,
        0,
        0,
        0,
        Map.of(),
        Map.of());
  }
}
