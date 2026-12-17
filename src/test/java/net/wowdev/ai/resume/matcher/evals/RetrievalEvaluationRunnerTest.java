package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.wowdev.ai.resume.matcher.ingestion.CandidateEmbeddingDocumentBuilder;
import net.wowdev.ai.resume.matcher.matching.CandidateSemanticRetriever;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;

class RetrievalEvaluationRunnerTest {

  private static final String EMAIL = "candidate@example.test";
  private final VectorStore vectorStore = mock(VectorStore.class);
  private final CandidateSemanticRetriever retriever = mock(CandidateSemanticRetriever.class);
  private final CandidateEmbeddingDocumentBuilder documentBuilder =
      new CandidateEmbeddingDocumentBuilder();

  @Test
  void shouldSeedFixtureCorpusAndCalculateRecall() {
    when(retriever.retrieveCandidateEmails("Backend position")).thenReturn(Set.of(EMAIL));
    RetrievalEvaluationResult result =
        runner(20).evaluate(List.of(jobCase("good match")), Map.of(EMAIL, candidate()));

    assertThat(result.cases()).hasSize(1);
    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.COMPLETED);
    assertThat(result.cases().getFirst().recallAt20().value()).isEqualTo(1.0);
    assertThat(result.cases().getFirst().relevantCandidatesRetrieved()).isEqualTo(1);
    assertThat(result.recallAt20().mean()).isEqualTo(1.0);
    verify(vectorStore)
        .add(
            org.mockito.ArgumentMatchers.argThat(
                documents ->
                    documents.size() == 2
                        && documents.stream()
                            .allMatch(
                                document ->
                                    "evaluation-fixture"
                                        .equals(document.getMetadata().get("fileName")))));
  }

  @Test
  void shouldRecordZeroRecallForSuccessfulEmptyRetrieval() {
    when(retriever.retrieveCandidateEmails("Backend position")).thenReturn(Set.of());

    RetrievalEvaluationResult result =
        runner(20).evaluate(List.of(jobCase("good match")), Map.of(EMAIL, candidate()));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.COMPLETED);
    assertThat(result.cases().getFirst().recallAt20().value()).isZero();
  }

  @Test
  void shouldMarkRecallNotApplicableWhenOnlyNoMatchLabelsExist() {
    when(retriever.retrieveCandidateEmails("Backend position")).thenReturn(Set.of(EMAIL));

    RetrievalEvaluationResult result =
        runner(20).evaluate(List.of(jobCase("no match")), Map.of(EMAIL, candidate()));

    assertThat(result.cases().getFirst().recallAt20().isApplicable()).isFalse();
    assertThat(result.cases().getFirst().recallAt20().reason()).isEqualTo("NO_RELEVANT_CANDIDATES");
    assertThat(result.recallAt20().mean()).isNull();
  }

  @Test
  void shouldContinueWithVisibleFailureWhenRetrievalFails() {
    when(retriever.retrieveCandidateEmails("Backend position"))
        .thenThrow(new IllegalStateException("private provider text"));

    RetrievalEvaluationResult result =
        runner(20).evaluate(List.of(jobCase("good match")), Map.of(EMAIL, candidate()));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.FAILED);
    assertThat(result.cases().getFirst().failureCategory()).isEqualTo("RETRIEVAL_UNAVAILABLE");
    assertThat(result.cases().getFirst().recallAt20().value()).isNull();
    assertThat(result.recallAt20().observationsIncluded()).isZero();
  }

  @Test
  void shouldRejectMissingFixtureBeforeIndexingOrRetrieving() {
    assertThatThrownBy(() -> runner(20).evaluate(List.of(jobCase("good match")), Map.of()))
        .isInstanceOf(EvaluationDataValidationException.class)
        .hasMessageContaining("fixture");

    verify(vectorStore, never()).add(anyList());
    verify(retriever, never()).retrieveCandidateEmails("Backend position");
  }

  @Test
  void shouldMarkOversizedRetrievalAsFailure() {
    when(retriever.retrieveCandidateEmails("Backend position")).thenReturn(Set.of("a", "b"));

    RetrievalEvaluationResult result =
        runner(1).evaluate(List.of(jobCase("good match")), Map.of(EMAIL, candidate()));

    assertThat(result.cases().getFirst().status()).isEqualTo(EvaluationStageStatus.FAILED);
    assertThat(result.cases().getFirst().failureCategory()).isEqualTo("RETRIEVAL_UNAVAILABLE");
  }

  private RetrievalEvaluationRunner runner(int retrievalK) {
    return new RetrievalEvaluationRunner(vectorStore, retriever, documentBuilder, retrievalK);
  }

  private static GoldenJobCase jobCase(String band) {
    return new GoldenJobCase(
        "JD-1", "Backend position", List.of(new ExpectedCandidate(EMAIL, band)));
  }

  private static Candidate candidate() {
    return new Candidate(
        "eval-candidate-1",
        EMAIL,
        "Example Candidate",
        "Example Country",
        "Example City",
        "Backend Engineer",
        "Java, Spring",
        "Full-time",
        "8 years",
        List.of(
            new CandidateExperience(
                "Senior Engineer",
                "Example Co",
                "2021-2025",
                "Built services",
                "Improved reliability")),
        List.of("Example certification"));
  }
}
