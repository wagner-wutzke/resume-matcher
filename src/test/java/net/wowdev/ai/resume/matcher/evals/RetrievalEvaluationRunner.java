package net.wowdev.ai.resume.matcher.evals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.wowdev.ai.resume.matcher.ingestion.CandidateEmbeddingDocumentBuilder;
import net.wowdev.ai.resume.matcher.matching.CandidateSemanticRetriever;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;

public final class RetrievalEvaluationRunner {

  private static final String RETRIEVAL_FAILURE = "RETRIEVAL_UNAVAILABLE";
  private static final String EVALUATION_FIXTURE_SOURCE = "evaluation-fixture";

  private final VectorStore evaluationVectorStore;
  private final CandidateSemanticRetriever semanticRetriever;
  private final CandidateEmbeddingDocumentBuilder documentBuilder;
  private final int retrievalK;
  private final int relevanceThreshold;

  public RetrievalEvaluationRunner(
      VectorStore evaluationVectorStore,
      CandidateSemanticRetriever semanticRetriever,
      CandidateEmbeddingDocumentBuilder documentBuilder,
      int retrievalK,
      int relevanceThreshold) {
    this.evaluationVectorStore = evaluationVectorStore;
    this.semanticRetriever = semanticRetriever;
    this.documentBuilder = documentBuilder;
    this.retrievalK = retrievalK;
    this.relevanceThreshold = relevanceThreshold;
  }

  public RetrievalEvaluationResult evaluate(
      List<GoldenJobCase> goldenSet, Map<String, Candidate> candidatesByEmail) {
    validateCoverage(goldenSet, candidatesByEmail);
    evaluationVectorStore.add(buildDocuments(candidatesByEmail));

    List<RetrievalCaseResult> results = new ArrayList<>();
    List<EvaluationMetricValue> applicableMetrics = new ArrayList<>();
    for (GoldenJobCase jobCase : goldenSet) {
      RetrievalCaseResult result = evaluateCase(jobCase);
      results.add(result);
      if (result.status() == EvaluationStageStatus.COMPLETED) {
        applicableMetrics.add(result.recallAt20());
      }
    }
    return new RetrievalEvaluationResult(
        results, EvaluationMetricCalculator.macroAverage(applicableMetrics));
  }

  private RetrievalCaseResult evaluateCase(GoldenJobCase jobCase) {
    Map<String, Integer> labels = normalizedLabels(jobCase);
    int relevantCount =
        (int) labels.values().stream().filter(score -> score >= relevanceThreshold).count();
    try {
      Set<String> retrieved = semanticRetriever.retrieveCandidateEmails(jobCase.jobDescription());
      if (retrieved == null) {
        throw new IllegalStateException("Semantic retrieval returned no result");
      }
      if (retrieved.size() > retrievalK) {
        throw new IllegalStateException("Semantic retrieval exceeded evaluation cutoff");
      }
      Set<String> normalizedRetrieved =
          retrieved.stream().map(Candidate::normalizeEmail).collect(Collectors.toSet());
      long hits =
          labels.entrySet().stream()
              .filter(entry -> entry.getValue() >= relevanceThreshold)
              .filter(entry -> normalizedRetrieved.contains(entry.getKey()))
              .count();
      EvaluationMetricValue recall =
          EvaluationMetricCalculator.recallAtK(
              List.copyOf(normalizedRetrieved), labels, relevanceThreshold, retrievalK);
      return new RetrievalCaseResult(
          jobCase.jobId(),
          EvaluationStageStatus.COMPLETED,
          recall,
          relevantCount,
          normalizedRetrieved.size(),
          (int) hits,
          null,
          normalizedRetrieved.stream().sorted().toList());
    } catch (RuntimeException exception) {
      return new RetrievalCaseResult(
          jobCase.jobId(),
          EvaluationStageStatus.FAILED,
          EvaluationMetricValue.notApplicable(RETRIEVAL_FAILURE),
          relevantCount,
          0,
          0,
          RETRIEVAL_FAILURE,
          List.of());
    }
  }

  private List<Document> buildDocuments(Map<String, Candidate> candidatesByEmail) {
    return candidatesByEmail.values().stream()
        .flatMap(candidate -> documentBuilder.build(candidate, EVALUATION_FIXTURE_SOURCE).stream())
        .toList();
  }

  private Map<String, Integer> normalizedLabels(GoldenJobCase jobCase) {
    Map<String, Integer> labels = new HashMap<>();
    for (ExpectedCandidate expectedCandidate : jobCase.expectedCandidates()) {
      labels.put(
          Candidate.normalizeEmail(expectedCandidate.email()), expectedCandidate.relevanceScore());
    }
    return Map.copyOf(labels);
  }

  private static void validateCoverage(
      List<GoldenJobCase> goldenSet, Map<String, Candidate> candidatesByEmail) {
    if (goldenSet == null || goldenSet.isEmpty()) {
      throw new EvaluationDataValidationException("Golden dataset has no cases");
    }
    if (candidatesByEmail == null || candidatesByEmail.isEmpty()) {
      throw new EvaluationDataValidationException("Candidate fixture corpus is empty");
    }
    Set<String> fixtureEmails = new HashSet<>();
    candidatesByEmail
        .values()
        .forEach(candidate -> fixtureEmails.add(Candidate.normalizeEmail(candidate.email())));
    for (GoldenJobCase jobCase : goldenSet) {
      for (ExpectedCandidate expectedCandidate : jobCase.expectedCandidates()) {
        String email = Candidate.normalizeEmail(expectedCandidate.email());
        if (!fixtureEmails.contains(email)) {
          throw new EvaluationDataValidationException(
              "Golden dataset references an unresolved candidate fixture");
        }
      }
    }
  }
}
