package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.wowdev.ai.resume.matcher.matching.CandidateSemanticRetriever;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RetrievalEvaluationRunnerTest {

  private EvaluationQdrantCollectionManager collectionManager;
  private CandidateSemanticRetriever semanticRetriever;
  private RetrievalEvaluationRunner runner;

  @BeforeEach
  void setUp() {
    collectionManager = mock(EvaluationQdrantCollectionManager.class);
    semanticRetriever = mock(CandidateSemanticRetriever.class);
    runner =
        new RetrievalEvaluationRunner(
            collectionManager, semanticRetriever, new EvaluationMetricCalculator(), properties());
  }

  @Test
  void evaluate_preparesSyntheticCorpusRetrievesIdsCalculatesRecallAndCleansUp() {
    when(semanticRetriever.retrieveCandidateEmails(anyString()))
        .thenReturn(Set.of("candidate-a@evaluation.invalid"));

    RetrievalEvaluationResult result = runner.evaluate(List.of(evaluationCase()));
    EvaluationCaseOutcome outcome = result.cases().getFirst();

    assertEquals("COMPLETED", outcome.status());
    assertEquals(0.5, outcome.recallAtK().value());
    assertEquals(2, outcome.corpusRelevantCandidateCount());
    assertEquals(1, outcome.retrievedCandidateCount());
    assertNull(result.cleanupFailureCategory());
    verify(collectionManager).prepare(evaluationCase());
    verify(collectionManager).cleanup();
  }

  @Test
  void evaluate_mapsUnknownEmailsAwayAndReportsEmptyRetrievalAsSuccessful() {
    when(semanticRetriever.retrieveCandidateEmails(anyString()))
        .thenReturn(Set.of("unknown@evaluation.invalid"));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(evaluationCase())).cases().getFirst();

    assertEquals("COMPLETED", outcome.status());
    assertEquals(0.0, outcome.recallAtK().value());
    assertEquals(0, outcome.retrievedCandidateCount());
  }

  @Test
  void evaluate_marksEmptyRelevantCorpusRecallNotApplicable() {
    when(semanticRetriever.retrieveCandidateEmails(anyString())).thenReturn(Set.of());
    EvaluationCase noRelevantCase =
        new EvaluationCase(
            "case-empty-relevance",
            "evaluation",
            evaluationCase().position(),
            evaluationCase().candidates(),
            evaluationCase().rankingPool(),
            Map.of("candidate-a", 0, "candidate-b", 0, "candidate-c", 0));

    EvaluationCaseOutcome outcome = runner.evaluate(List.of(noRelevantCase)).cases().getFirst();

    assertEquals("NOT_APPLICABLE", outcome.recallAtK().status());
    assertEquals(0, outcome.corpusRelevantCandidateCount());
  }

  @Test
  void evaluate_recordsSanitizedRetrievalFailureAndContinues() {
    when(semanticRetriever.retrieveCandidateEmails(anyString()))
        .thenThrow(new IllegalStateException("sensitive query/provider text"))
        .thenReturn(Set.of("candidate-a@evaluation.invalid"));

    RetrievalEvaluationResult result =
        runner.evaluate(List.of(evaluationCase(), evaluationCase("case-b")));

    assertEquals("FAILED", result.cases().getFirst().status());
    assertEquals("RETRIEVAL_UNAVAILABLE", result.cases().getFirst().failureCategory());
    assertEquals("COMPLETED", result.cases().getLast().status());
    verify(collectionManager).cleanup();
  }

  @Test
  void evaluate_recordsCollectionFailureAndReportsCleanupFailure() {
    doThrow(new EvaluationCollectionException("EVALUATION_COLLECTION_FAILED"))
        .when(collectionManager)
        .prepare(evaluationCase());
    doThrow(new EvaluationCollectionException("EVALUATION_COLLECTION_CLEANUP_FAILED"))
        .when(collectionManager)
        .cleanup();

    RetrievalEvaluationResult result = runner.evaluate(List.of(evaluationCase()));

    assertEquals("EVALUATION_COLLECTION_FAILED", result.cases().getFirst().failureCategory());
    assertEquals("EVALUATION_COLLECTION_CLEANUP_FAILED", result.cleanupFailureCategory());
  }

  @Test
  void evaluate_buildsSemanticQueryFromPositionFields() {
    when(semanticRetriever.retrieveCandidateEmails(anyString())).thenReturn(Set.of());

    runner.evaluate(List.of(evaluationCase()));

    org.mockito.ArgumentCaptor<String> query = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(semanticRetriever).retrieveCandidateEmails(query.capture());
    assertEquals(
        "Engineer Example Build backend services Java distributed systems 5 Remote Full-time",
        query.getValue());
  }

  private EvaluationProperties properties() {
    return new EvaluationProperties(
        "benchmark.json",
        "retrieval",
        "evaluation",
        "20",
        "10",
        "1",
        "report.json",
        "evaluation-collection",
        "candidate-resumes");
  }

  private EvaluationCase evaluationCase() {
    return evaluationCase("case-a");
  }

  private EvaluationCase evaluationCase(String caseId) {
    return new EvaluationCase(
        caseId,
        "evaluation",
        new PositionFixture(
            "Engineer",
            "Example",
            "Build backend services",
            "Java distributed systems",
            5,
            "Remote",
            "Full-time"),
        List.of(candidate("candidate-a"), candidate("candidate-b"), candidate("candidate-c")),
        List.of("candidate-a", "candidate-b", "candidate-c"),
        Map.of("candidate-a", 3, "candidate-b", 0, "candidate-c", 1));
  }

  private CandidateFixture candidate(String id) {
    return new CandidateFixture(
        id,
        "Synthetic",
        "Exampleland",
        "City",
        "Engineer",
        "Java",
        "Full-time",
        "5 years",
        List.of());
  }
}
