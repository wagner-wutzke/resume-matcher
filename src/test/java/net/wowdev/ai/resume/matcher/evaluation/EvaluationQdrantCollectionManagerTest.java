package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.common.util.concurrent.Futures;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections.CollectionOperationResponse;
import io.qdrant.client.grpc.Collections.VectorParams;
import java.time.Duration;
import java.util.List;
import net.wowdev.ai.resume.matcher.ingestion.CandidateEmbeddingDocumentBuilder;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;

class EvaluationQdrantCollectionManagerTest {

  private QdrantClient qdrantClient;
  private VectorStore vectorStore;
  private EmbeddingModel embeddingModel;
  private EvaluationQdrantCollectionManager manager;

  @BeforeEach
  void setUp() {
    qdrantClient = mock(QdrantClient.class);
    vectorStore = mock(VectorStore.class);
    embeddingModel = mock(EmbeddingModel.class);
    EvaluationProperties properties = properties();
    manager =
        new EvaluationQdrantCollectionManager(
            qdrantClient,
            vectorStore,
            embeddingModel,
            new CandidateEmbeddingDocumentBuilder(),
            properties);
    when(embeddingModel.dimensions()).thenReturn(1536);
    when(qdrantClient.collectionExistsAsync(eq("evaluation-collection"), any(Duration.class)))
        .thenReturn(Futures.immediateFuture(true));
    when(qdrantClient.createCollectionAsync(
            eq("evaluation-collection"), any(VectorParams.class), any(Duration.class)))
        .thenReturn(Futures.immediateFuture(CollectionOperationResponse.getDefaultInstance()));
    when(qdrantClient.deleteCollectionAsync(eq("evaluation-collection"), any(Duration.class)))
        .thenReturn(Futures.immediateFuture(CollectionOperationResponse.getDefaultInstance()));
  }

  @Test
  void prepareRecreatesOnlyEvaluationCollectionAndAddsSyntheticDocuments() {
    manager.prepare(evaluationCase());

    verify(qdrantClient).collectionExistsAsync(eq("evaluation-collection"), any(Duration.class));
    verify(qdrantClient).deleteCollectionAsync(eq("evaluation-collection"), any(Duration.class));
    verify(qdrantClient)
        .createCollectionAsync(
            eq("evaluation-collection"), any(VectorParams.class), any(Duration.class));
    verify(vectorStore).add(any(List.class));
  }

  @Test
  void prepare_reportsSanitizedFailureAndDoesNotAddOnCollectionFailure() {
    when(qdrantClient.createCollectionAsync(
            eq("evaluation-collection"), any(VectorParams.class), any(Duration.class)))
        .thenReturn(
            Futures.immediateFailedFuture(new IllegalStateException("private qdrant data")));

    EvaluationCollectionException exception =
        assertThrows(EvaluationCollectionException.class, () -> manager.prepare(evaluationCase()));

    assertEquals("EVALUATION_COLLECTION_FAILED", exception.category());
    assertEquals("EVALUATION_COLLECTION_FAILED", exception.getMessage());
    verify(vectorStore, never()).add(any(List.class));
  }

  @Test
  void prepare_createsCollectionWithoutDeletingWhenItDoesNotExist() {
    when(qdrantClient.collectionExistsAsync(eq("evaluation-collection"), any(Duration.class)))
        .thenReturn(Futures.immediateFuture(false));

    manager.prepare(evaluationCase());

    verify(qdrantClient, never())
        .deleteCollectionAsync(eq("evaluation-collection"), any(Duration.class));
    verify(qdrantClient)
        .createCollectionAsync(
            eq("evaluation-collection"), any(VectorParams.class), any(Duration.class));
  }

  @Test
  void cleanup_deletesOnlyEvaluationCollection() {
    manager.cleanup();

    verify(qdrantClient).deleteCollectionAsync(eq("evaluation-collection"), any(Duration.class));
  }

  @Test
  void cleanup_reportsSanitizedFailure() {
    when(qdrantClient.deleteCollectionAsync(eq("evaluation-collection"), any(Duration.class)))
        .thenReturn(Futures.immediateFailedFuture(new IllegalStateException("private error")));

    EvaluationCollectionException exception =
        assertThrows(EvaluationCollectionException.class, () -> manager.cleanup());

    assertEquals("EVALUATION_COLLECTION_CLEANUP_FAILED", exception.category());
    assertEquals("EVALUATION_COLLECTION_CLEANUP_FAILED", exception.getMessage());
  }

  @Test
  void cleanup_succeedsWhenEvaluationCollectionIsAlreadyAbsent() {
    when(qdrantClient.collectionExistsAsync(eq("evaluation-collection"), any(Duration.class)))
        .thenReturn(Futures.immediateFuture(false));

    manager.cleanup();

    verify(qdrantClient, never())
        .deleteCollectionAsync(eq("evaluation-collection"), any(Duration.class));
  }

  @Test
  void prepare_rejectsInvalidEmbeddingDimensions() {
    when(embeddingModel.dimensions()).thenReturn(0);

    EvaluationCollectionException exception =
        assertThrows(EvaluationCollectionException.class, () -> manager.prepare(evaluationCase()));

    assertEquals("EVALUATION_COLLECTION_FAILED", exception.category());
    verify(qdrantClient, never())
        .createCollectionAsync(any(String.class), any(VectorParams.class), any(Duration.class));
  }

  private EvaluationProperties properties() {
    return new EvaluationProperties(
        "benchmark.json",
        "full",
        "evaluation",
        "20",
        "10",
        "1",
        "report.json",
        "evaluation-collection",
        "candidate-resumes");
  }

  private EvaluationCase evaluationCase() {
    CandidateFixture candidate =
        new CandidateFixture(
            "candidate-a",
            "Synthetic",
            "Exampleland",
            "City",
            "Engineer",
            "Java",
            "Full-time",
            "5 years",
            List.of(
                new CandidateExperience(
                    "Backend Engineer",
                    "Sample Studio",
                    "2020-2024",
                    "Built synthetic services",
                    "Improved synthetic reliability")));
    return new EvaluationCase(
        "case-a",
        "evaluation",
        new PositionFixture(
            "Engineer", "Example", "Build services", "Java", 3, "Remote", "Full-time"),
        List.of(candidate),
        List.of("candidate-a"),
        java.util.Map.of("candidate-a", 3));
  }
}
