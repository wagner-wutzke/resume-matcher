package net.wowdev.ai.resume.matcher.evaluation;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.wowdev.ai.resume.matcher.ingestion.CandidateEmbeddingDocumentBuilder;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class EvaluationQdrantCollectionManager {

  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
  private static final String COLLECTION_FAILURE = "EVALUATION_COLLECTION_FAILED";
  private static final String CLEANUP_FAILURE = "EVALUATION_COLLECTION_CLEANUP_FAILED";

  private final QdrantClient qdrantClient;
  private final VectorStore vectorStore;
  private final EmbeddingModel embeddingModel;
  private final CandidateEmbeddingDocumentBuilder documentBuilder;
  private final EvaluationProperties properties;

  public EvaluationQdrantCollectionManager(
      QdrantClient qdrantClient,
      VectorStore vectorStore,
      EmbeddingModel embeddingModel,
      CandidateEmbeddingDocumentBuilder documentBuilder,
      EvaluationProperties properties) {
    this.qdrantClient = qdrantClient;
    this.vectorStore = vectorStore;
    this.embeddingModel = embeddingModel;
    this.documentBuilder = documentBuilder;
    this.properties = properties;
  }

  public void prepare(EvaluationCase evaluationCase) {
    try {
      int dimensions = embeddingModel.dimensions();
      if (dimensions <= 0) {
        throw new IllegalStateException("Embedding dimension is invalid");
      }
      VectorParams vectorParams =
          VectorParams.newBuilder().setSize(dimensions).setDistance(Distance.Cosine).build();
      String collectionName = properties.getQdrantCollection();
      if (await(qdrantClient.collectionExistsAsync(collectionName, REQUEST_TIMEOUT))) {
        await(qdrantClient.deleteCollectionAsync(collectionName, REQUEST_TIMEOUT));
      }
      await(qdrantClient.createCollectionAsync(collectionName, vectorParams, REQUEST_TIMEOUT));
      List<Document> documents =
          evaluationCase.candidates().stream()
              .map(CandidateFixture::toCandidate)
              .map(candidate -> documentBuilder.build(candidate, "synthetic-benchmark"))
              .flatMap(List::stream)
              .toList();
      vectorStore.add(documents);
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new EvaluationCollectionException(COLLECTION_FAILURE);
    } catch (ExecutionException | TimeoutException | RuntimeException exception) {
      throw new EvaluationCollectionException(COLLECTION_FAILURE);
    }
  }

  public void cleanup() {
    try {
      String collectionName = properties.getQdrantCollection();
      if (await(qdrantClient.collectionExistsAsync(collectionName, REQUEST_TIMEOUT))) {
        await(qdrantClient.deleteCollectionAsync(collectionName, REQUEST_TIMEOUT));
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new EvaluationCollectionException(CLEANUP_FAILURE);
    } catch (ExecutionException | TimeoutException | RuntimeException exception) {
      throw new EvaluationCollectionException(CLEANUP_FAILURE);
    }
  }

  private <T> T await(com.google.common.util.concurrent.ListenableFuture<T> future)
      throws InterruptedException, ExecutionException, TimeoutException {
    return future.get(REQUEST_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
  }
}
