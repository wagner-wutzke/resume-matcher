package net.wowdev.ai.resume.matcher.matching;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@ConditionalOnProperty(name = "spring.ai.vectorstore.type", havingValue = "qdrant")
public class QdrantCandidateSemanticRetriever implements CandidateSemanticRetriever {

  private static final String EMAIL_METADATA_KEY = "email";

  private final VectorStore vectorStore;
  private final EmbeddingModel embeddingModel;
  private final CandidateMatchingProperties properties;

  @Autowired
  public QdrantCandidateSemanticRetriever(
      VectorStore vectorStore,
      EmbeddingModel embeddingModel,
      CandidateMatchingProperties properties) {
    this.vectorStore = vectorStore;
    this.embeddingModel = embeddingModel;
    this.properties = properties;
  }

  public QdrantCandidateSemanticRetriever(
      VectorStore vectorStore, CandidateMatchingProperties properties) {
    this(vectorStore, null, properties);
  }

  @Override
  public Set<String> retrieveCandidateEmails(String semanticQuery) {
    return retrieveWithMeasurements(semanticQuery).candidateEmails();
  }

  @Override
  public CandidateRetrievalResult retrieveWithMeasurements(String semanticQuery) {
    SearchRequest request =
        SearchRequest.builder().query(semanticQuery).topK(properties.getPoolCap()).build();
    long started = System.nanoTime();
    if (embeddingModel == null) {
      List<Document> legacyHits = vectorStore.similaritySearch(request);
      if (legacyHits == null) {
        throw new IllegalStateException("Qdrant returned no semantic retrieval response");
      }
      return new CandidateRetrievalResult(
          candidateEmails(legacyHits), (System.nanoTime() - started) / 1_000_000, null);
    }
    EmbeddingResponse embeddingResponse = embeddingModel.embedForResponse(List.of(semanticQuery));
    if (embeddingResponse == null || embeddingResponse.getResults().size() != 1) {
      throw new IllegalStateException("Embedding provider returned no query vector");
    }
    float[] embedding = embeddingResponse.getResults().getFirst().getOutput();
    Usage usage =
        embeddingResponse.getMetadata() == null ? null : embeddingResponse.getMetadata().getUsage();
    List<Document> hits = vectorStore.similaritySearch(embedding, request);
    if (hits == null) {
      throw new IllegalStateException("Qdrant returned no semantic retrieval response");
    }

    return new CandidateRetrievalResult(
        candidateEmails(hits), (System.nanoTime() - started) / 1_000_000, usage);
  }

  private Set<String> candidateEmails(List<Document> hits) {
    Set<String> candidateEmails = new HashSet<>();
    for (Document hit : hits) {
      String email = emailFrom(hit.getMetadata());
      if (email != null && !email.isBlank()) {
        candidateEmails.add(email);
      }
    }
    return Set.copyOf(candidateEmails);
  }

  private String emailFrom(Map<String, Object> metadata) {
    if (metadata == null) {
      return null;
    }
    Object value = metadata.get(EMAIL_METADATA_KEY);
    return value instanceof String email ? email : null;
  }
}
