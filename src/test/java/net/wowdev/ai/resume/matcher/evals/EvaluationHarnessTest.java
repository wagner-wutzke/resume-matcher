package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.wowdev.ai.resume.matcher.ingestion.CandidateEmbeddingDocumentBuilder;
import net.wowdev.ai.resume.matcher.matching.CandidateChunkRanking;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchingProperties;
import net.wowdev.ai.resume.matcher.matching.CandidateRubricScore;
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;
import net.wowdev.ai.resume.matcher.matching.RubricCriterionScore;
import net.wowdev.ai.resume.matcher.matching.RubricWeightsResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.evaluation.Evaluator;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

class EvaluationHarnessTest {

  private static final String EMAIL = "candidate@example.test";
  @TempDir Path temporaryDirectory;

  @Test
  void shouldRunRetrievalOnlyWithoutRankingOrEvaluator() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.RETRIEVAL);
    stubRetrievalCollection(fixtures);
    when(fixtures.vectorStore().similaritySearch(any(SearchRequest.class)))
        .thenReturn(List.of(documentWithEmail(EMAIL)));

    EvaluationReport report =
        fixtures
            .harness()
            .run(
                fixtures.properties(),
                "production-candidates",
                "model-test",
                "DETERMINISTIC_ADAPTER");

    assertThat(report.status()).isEqualTo(EvaluationRunStatus.COMPLETED);
    assertThat(report.recallAt20().value()).isEqualTo(1.0);
    verify(fixtures.ranker(), never()).rankChunks(any(), anyList(), any());
    verify(fixtures.evaluator(), never()).evaluate(any());
  }

  @Test
  void shouldRunRankingOnlyWithoutQdrant() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.RANKING);
    stubRanking(fixtures);

    EvaluationReport report =
        fixtures
            .harness()
            .run(fixtures.properties(), "production-candidates", "model-test", "LIVE");

    assertThat(report.ndcgAt5().value()).isEqualTo(1.0);
    assertThat(report.matchBandAccuracy().value()).isZero();
    assertThat(report.cases().getFirst().matchBandAccuracy().accuracy()).isZero();
    assertThat(report.cases().getFirst().matchBandAccuracy().coverage()).isEqualTo(1.0);
    assertThat(report.cases().getFirst().matchScore().notApplicableReason())
        .isEqualTo("DESCRIPTIVE_SCORE_BANDS_ONLY");
    assertThat(report.cases().getFirst().matchScore().counts()).isNotEmpty();
    verify(fixtures.vectorStoreManager(), never()).runWithTemporaryCollection(any(), any(), any());
    verify(fixtures.evaluator(), never()).evaluate(any());
  }

  @Test
  void shouldRunExplanationModeThroughRankingAndEvaluator() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.EXPLANATION);
    stubRanking(fixtures);
    when(fixtures.evaluator().evaluate(any()))
        .thenReturn(new EvaluationResponse(true, 1.0f, "", Map.of()));

    EvaluationReport report =
        fixtures
            .harness()
            .run(fixtures.properties(), "production-candidates", "model-test", "LIVE");

    assertThat(report.mode()).isEqualTo(EvaluationMode.EXPLANATION);
    assertThat(report.explanationPassRate().value()).isEqualTo(1.0);
    assertThat(report.ndcgAt5().value()).isNull();
    assertThat(report.matchBandAccuracy().value()).isNull();
    assertThat(report.cases().getFirst().matchBandAccuracy().notApplicableReason())
        .isEqualTo("NOT_SELECTED");
    verify(fixtures.ranker()).rankChunks(any(), anyList(), any());
    verify(fixtures.evaluator(), org.mockito.Mockito.times(1)).evaluate(any());
    verify(fixtures.vectorStoreManager(), never()).runWithTemporaryCollection(any(), any(), any());
  }

  @Test
  void shouldRunFullModeAndRankOnlyRetrievedJudgedCandidates() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.ALL);
    stubRetrievalCollection(fixtures);
    when(fixtures.vectorStore().similaritySearch(any(SearchRequest.class)))
        .thenReturn(List.of(documentWithEmail(EMAIL)));
    stubRanking(fixtures);
    when(fixtures.evaluator().evaluate(any()))
        .thenReturn(new EvaluationResponse(false, 0.0f, "", Map.of()));

    EvaluationReport report =
        fixtures
            .harness()
            .run(fixtures.properties(), "production-candidates", "model-test", "LIVE");

    assertThat(report.recallAt20().value()).isEqualTo(1.0);
    assertThat(report.ndcgAt5().value()).isEqualTo(1.0);
    assertThat(report.explanationPassRate().value()).isZero();
    verify(fixtures.vectorStoreManager())
        .runWithTemporaryCollection(eq(fixtures.properties()), eq("production-candidates"), any());
    verify(fixtures.ranker()).rankChunks(any(), anyList(), any());
  }

  @Test
  void shouldTreatEmptyRetrievalAsSuccessfulAndSkipRankingAndExplanation() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.ALL);
    stubRetrievalCollection(fixtures);
    when(fixtures.vectorStore().similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

    EvaluationReport report =
        fixtures
            .harness()
            .run(
                fixtures.properties(),
                "production-candidates",
                "model-test",
                "DETERMINISTIC_ADAPTER");

    assertThat(report.status()).isEqualTo(EvaluationRunStatus.COMPLETED);
    assertThat(report.recallAt20().value()).isZero();
    assertThat(report.ndcgAt5().value()).isNull();
    assertThat(report.explanationPassRate().value()).isNull();
    verify(fixtures.ranker(), never()).rankChunks(any(), anyList(), any());
    verify(fixtures.evaluator(), never()).evaluate(any());
  }

  @Test
  void shouldReportRetrievalFailureWithoutRankingRetrievedCandidates() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.ALL);
    stubRetrievalCollection(fixtures);
    when(fixtures.vectorStore().similaritySearch(any(SearchRequest.class)))
        .thenThrow(new IllegalStateException("private provider details"));

    EvaluationReport report =
        fixtures
            .harness()
            .run(
                fixtures.properties(),
                "production-candidates",
                "model-test",
                "DETERMINISTIC_ADAPTER");

    assertThat(report.status()).isEqualTo(EvaluationRunStatus.FAILED);
    assertThat(report.recallAt20().value()).isNull();
    assertThat(report.ndcgAt5().value()).isNull();
    verify(fixtures.ranker(), never()).rankChunks(any(), anyList(), any());
    verify(fixtures.evaluator(), never()).evaluate(any());
    assertThat(Files.readString(Path.of(fixtures.properties().report())))
        .doesNotContain("private provider details");
  }

  @Test
  void shouldRejectInvalidGoldenDataBeforeVectorServiceCall() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.ALL);
    Files.writeString(fixtures.goldenPath(), "[{\"jobId\":\"JD-1\"}]");

    assertThatThrownBy(
            () ->
                fixtures
                    .harness()
                    .run(fixtures.properties(), "production-candidates", "model-test", "LIVE"))
        .isInstanceOf(EvaluationDataValidationException.class);
    verify(fixtures.vectorStoreManager(), never()).runWithTemporaryCollection(any(), any(), any());
  }

  @Test
  void shouldKeepFixtureAndExplanationContentOutOfReport() throws Exception {
    HarnessFixtures fixtures = fixtures(EvaluationMode.RANKING);
    stubRanking(fixtures);
    fixtures.harness().run(fixtures.properties(), "production-candidates", "model-test", "LIVE");

    String json = Files.readString(Path.of(fixtures.properties().report()));
    assertThat(json).doesNotContain(EMAIL, "Private Candidate Name", "PRIVATE_EXPLANATION");
  }

  private HarnessFixtures fixtures(EvaluationMode mode) throws Exception {
    Path goldenPath = temporaryDirectory.resolve("golden-" + mode + ".json");
    Path candidatePath = temporaryDirectory.resolve("candidates-" + mode + ".json");
    Path reportPath = temporaryDirectory.resolve("report-" + mode + ".json");
    Files.writeString(goldenPath, goldenJson());
    Files.writeString(candidatePath, candidateJson());
    EvaluationProperties properties =
        EvaluationProperties.from(
            Map.of(
                "evaluation.dataset", goldenPath.toString(),
                "evaluation.candidate-fixtures", candidatePath.toString(),
                "evaluation.report", reportPath.toString(),
                "evaluation.mode", mode.name(),
                "evaluation.qdrant-collection", "evaluation-only"),
            "production-candidates");

    EvaluationVectorStoreManager vectorStoreManager = mock(EvaluationVectorStoreManager.class);
    VectorStore vectorStore = mock(VectorStore.class);
    CandidateMatchRanker ranker = mock(CandidateMatchRanker.class);
    Evaluator evaluator = mock(Evaluator.class);
    ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    CandidateMatchingProperties matchingProperties =
        new CandidateMatchingProperties("10", "20", "10");
    EvaluationHarness harness =
        new EvaluationHarness(
            new GoldenSetLoader(objectMapper),
            new CandidateFixtureLoader(objectMapper),
            new EvaluationResourceLoader(),
            vectorStoreManager,
            new CandidateEmbeddingDocumentBuilder(),
            ranker,
            new CandidateMatchAggregator(matchingProperties),
            new RubricWeightsResolver(),
            matchingProperties,
            evaluator,
            objectMapper);
    return new HarnessFixtures(
        properties, goldenPath, harness, vectorStoreManager, vectorStore, ranker, evaluator);
  }

  private static void stubRetrievalCollection(HarnessFixtures fixtures) {
    doAnswer(
            invocation -> {
              Function<VectorStore, RetrievalEvaluationResult> evaluation =
                  invocation.getArgument(2);
              return evaluation.apply(fixtures.vectorStore());
            })
        .when(fixtures.vectorStoreManager())
        .runWithTemporaryCollection(eq(fixtures.properties()), eq("production-candidates"), any());
  }

  private static void stubRanking(HarnessFixtures fixtures) {
    when(fixtures.ranker().rankChunks(any(), anyList(), any()))
        .thenReturn(List.of(List.of(chunkRanking("eval-candidate", 100))));
  }

  private static CandidateChunkRanking chunkRanking(String id, int score) {
    RubricCriterionScore criterion =
        new RubricCriterionScore(BigDecimal.ONE, score, BigDecimal.valueOf(score), "evidence");
    RubricBreakdown breakdown = new RubricBreakdown(criterion, criterion, criterion, criterion);
    return new CandidateChunkRanking(
        id,
        0,
        "PRIVATE_EXPLANATION",
        new CandidateRubricScore(BigDecimal.valueOf(score), breakdown));
  }

  private static Document documentWithEmail(String email) {
    return new Document("synthetic candidate evidence", Map.of("email", email));
  }

  private static String goldenJson() {
    return "[{\"jobId\":\"JD-1\",\"jobDescription\":\"Backend position\","
        + "\"expectedCandidates\":[{\"email\":\""
        + EMAIL
        + "\",\"relevanceBand\":\"good match\"}]}]";
  }

  private static String candidateJson() {
    return "{\"candidates\":[{\"candidateId\":\"eval-candidate\",\"email\":\""
        + EMAIL
        + "\",\"fullname\":\"Private Candidate Name\",\"country\":\"Country\","
        + "\"city\":\"City\",\"position\":\"Backend Engineer\",\"skills\":\"Java\","
        + "\"allocation\":\"Full-time\",\"yearsOfExperience\":\"8 years\","
        + "\"certifications\":[],\"experiences\":[]}]}";
  }

  private record HarnessFixtures(
      EvaluationProperties properties,
      Path goldenPath,
      EvaluationHarness harness,
      EvaluationVectorStoreManager vectorStoreManager,
      VectorStore vectorStore,
      CandidateMatchRanker ranker,
      Evaluator evaluator) {}
}
