package net.wowdev.ai.resume.matcher.evals;

import io.qdrant.client.QdrantClient;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.qdrant.QdrantVectorStore;

public class EvaluationVectorStoreManager {

  private final QdrantClient qdrantClient;
  private final EmbeddingModel embeddingModel;

  public EvaluationVectorStoreManager(QdrantClient qdrantClient, EmbeddingModel embeddingModel) {
    this.qdrantClient = qdrantClient;
    this.embeddingModel = embeddingModel;
  }

  public <T> T runWithTemporaryCollection(
      EvaluationProperties properties,
      String productionCollection,
      Function<VectorStore, T> evaluation) {
    String collection = properties.qdrantCollection();
    requireIsolatedName(collection, productionCollection);
    RuntimeException evaluationFailure = null;
    try {
      deleteIfPresent(collection, "EVALUATION_COLLECTION_FAILED");
      VectorStore vectorStore = createVectorStore(collection);
      return evaluation.apply(vectorStore);
    } catch (RuntimeException exception) {
      evaluationFailure = exception;
      throw exception;
    } finally {
      try {
        deleteIfPresent(collection, "CLEANUP_FAILED");
      } catch (RuntimeException cleanupFailure) {
        if (evaluationFailure != null) {
          evaluationFailure.addSuppressed(cleanupFailure);
        } else {
          throw cleanupFailure;
        }
      }
    }
  }

  public static void requireIsolatedName(String evaluationCollection, String productionCollection) {
    if (evaluationCollection == null
        || evaluationCollection.isBlank()
        || productionCollection == null
        || productionCollection.isBlank()
        || evaluationCollection.equals(productionCollection)) {
      throw new IllegalArgumentException("Evaluation collection must be isolated from production");
    }
  }

  private VectorStore createVectorStore(String collection) {
    QdrantVectorStore vectorStore =
        QdrantVectorStore.builder(qdrantClient, embeddingModel)
            .collectionName(collection)
            .initializeSchema(true)
            .build();
    try {
      vectorStore.afterPropertiesSet();
      return vectorStore;
    } catch (Exception exception) {
      throw new EvaluationVectorStoreException("EVALUATION_COLLECTION_FAILED");
    }
  }

  private void deleteIfPresent(String collection, String failureCategory) {
    if (collection == null || collection.isBlank()) {
      throw new IllegalArgumentException("Evaluation collection name must not be blank");
    }
    try {
      List<String> collections = qdrantClient.listCollectionsAsync().get();
      if (collections.contains(collection)) {
        qdrantClient.deleteCollectionAsync(collection).get();
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new EvaluationVectorStoreException(failureCategory);
    } catch (ExecutionException exception) {
      throw new EvaluationVectorStoreException(failureCategory);
    }
  }
}
