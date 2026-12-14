package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.common.util.concurrent.Futures;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections.CollectionOperationResponse;
import io.qdrant.client.grpc.Collections.VectorParams;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;

class EvaluationVectorStoreManagerTest {

  private final QdrantClient qdrantClient = mock(QdrantClient.class);
  private final EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
  private final EvaluationVectorStoreManager manager =
      new EvaluationVectorStoreManager(qdrantClient, embeddingModel);
  private final EvaluationProperties properties =
      EvaluationProperties.from(
          Map.of("evaluation.qdrant-collection", "evaluation-only"), "production-candidates");

  @Test
  void shouldCreateEvaluationCollectionAndDeleteItAfterSuccess() {
    stubCollectionCalls(List.of(), List.of(), List.of("evaluation-only"));
    when(embeddingModel.dimensions()).thenReturn(3);

    String result =
        manager.runWithTemporaryCollection(
            properties, "production-candidates", store -> "completed");

    assertThat(result).isEqualTo("completed");
    verify(qdrantClient)
        .createCollectionAsync(
            org.mockito.ArgumentMatchers.eq("evaluation-only"),
            org.mockito.ArgumentMatchers.any(VectorParams.class));
    verify(qdrantClient).deleteCollectionAsync("evaluation-only");
  }

  @Test
  void shouldDeleteEvaluationCollectionWhenEvaluationFails() {
    stubCollectionCalls(List.of(), List.of(), List.of("evaluation-only"));
    when(embeddingModel.dimensions()).thenReturn(3);

    assertThatThrownBy(
            () ->
                manager.runWithTemporaryCollection(
                    properties,
                    "production-candidates",
                    store -> {
                      throw new IllegalStateException("evaluation failed");
                    }))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("evaluation failed");

    verify(qdrantClient).deleteCollectionAsync("evaluation-only");
  }

  @Test
  void shouldRefuseProductionCollectionBeforeQdrantCalls() {
    assertThatThrownBy(
            () ->
                manager.runWithTemporaryCollection(
                    properties, "evaluation-only", store -> "not-run"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("isolated");

    verify(qdrantClient, never()).listCollectionsAsync();
  }

  private void stubCollectionCalls(
      List<String> initial, List<String> beforeCreate, List<String> beforeCleanup) {
    var emptyResponse = Futures.immediateFuture(CollectionOperationResponse.getDefaultInstance());
    when(qdrantClient.listCollectionsAsync())
        .thenReturn(
            Futures.immediateFuture(initial),
            Futures.immediateFuture(beforeCreate),
            Futures.immediateFuture(beforeCleanup));
    when(qdrantClient.createCollectionAsync(
            org.mockito.ArgumentMatchers.eq("evaluation-only"),
            org.mockito.ArgumentMatchers.any(VectorParams.class)))
        .thenReturn(emptyResponse);
    when(qdrantClient.deleteCollectionAsync("evaluation-only")).thenReturn(emptyResponse);
  }
}
