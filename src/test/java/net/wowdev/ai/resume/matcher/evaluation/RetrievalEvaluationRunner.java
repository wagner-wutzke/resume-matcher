package net.wowdev.ai.resume.matcher.evaluation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.wowdev.ai.resume.matcher.matching.CandidateSemanticRetriever;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class RetrievalEvaluationRunner {

  private static final String RETRIEVAL_UNAVAILABLE = "RETRIEVAL_UNAVAILABLE";

  private final EvaluationQdrantCollectionManager collectionManager;
  private final CandidateSemanticRetriever semanticRetriever;
  private final EvaluationMetricCalculator metricCalculator;
  private final EvaluationProperties properties;

  public RetrievalEvaluationRunner(
      EvaluationQdrantCollectionManager collectionManager,
      CandidateSemanticRetriever semanticRetriever,
      EvaluationMetricCalculator metricCalculator,
      EvaluationProperties properties) {
    this.collectionManager = collectionManager;
    this.semanticRetriever = semanticRetriever;
    this.metricCalculator = metricCalculator;
    this.properties = properties;
  }

  public RetrievalEvaluationResult evaluate(List<EvaluationCase> cases) {
    List<EvaluationCaseOutcome> outcomes = new ArrayList<>();
    Map<String, List<CandidateFixture>> retrievedCandidates = new HashMap<>();
    String cleanupFailure = null;
    try {
      for (EvaluationCase evaluationCase : cases) {
        CaseResult result = evaluateCase(evaluationCase);
        outcomes.add(result.outcome());
        retrievedCandidates.put(evaluationCase.caseId(), result.candidates());
      }
    } finally {
      try {
        collectionManager.cleanup();
      } catch (EvaluationCollectionException exception) {
        cleanupFailure = exception.category();
      }
    }
    return new RetrievalEvaluationResult(outcomes, cleanupFailure, retrievedCandidates);
  }

  private CaseResult evaluateCase(EvaluationCase evaluationCase) {
    try {
      collectionManager.prepare(evaluationCase);
      Set<String> retrievedEmails =
          semanticRetriever.retrieveCandidateEmails(semanticQuery(evaluationCase));
      Map<String, String> candidateIdsByEmail = candidateIdsByEmail(evaluationCase);
      List<String> retrievedIds =
          new TreeSet<>(retrievedEmails)
              .stream()
                  .map(Candidate::normalizeEmail)
                  .map(candidateIdsByEmail::get)
                  .filter(candidateId -> candidateId != null)
                  .limit(properties.getRetrievalK())
                  .toList();
      MetricResult recall =
          metricCalculator.recallAtK(
              evaluationCase.relevance(), retrievedIds, properties.getRetrievalK());
      int corpusRelevantCount =
          (int) evaluationCase.relevance().values().stream().filter(grade -> grade > 0).count();
      Map<String, CandidateFixture> candidatesById = new HashMap<>();
      for (CandidateFixture candidate : evaluationCase.candidates()) {
        candidatesById.put(candidate.candidateId(), candidate);
      }
      List<CandidateFixture> resolvedCandidates =
          retrievedIds.stream()
              .map(candidatesById::get)
              .filter(java.util.Objects::nonNull)
              .toList();
      return new CaseResult(
          EvaluationCaseOutcome.retrievalCompleted(
              evaluationCase.caseId(), recall, corpusRelevantCount, retrievedIds.size()),
          resolvedCandidates);
    } catch (EvaluationCollectionException exception) {
      return new CaseResult(
          EvaluationCaseOutcome.failed(evaluationCase.caseId(), exception.category()), List.of());
    } catch (RuntimeException exception) {
      return new CaseResult(
          EvaluationCaseOutcome.failed(evaluationCase.caseId(), RETRIEVAL_UNAVAILABLE), List.of());
    }
  }

  private Map<String, String> candidateIdsByEmail(EvaluationCase evaluationCase) {
    Map<String, String> candidateIdsByEmail = new HashMap<>();
    for (CandidateFixture candidate : evaluationCase.candidates()) {
      String email = Candidate.normalizeEmail(candidate.candidateId() + "@evaluation.invalid");
      candidateIdsByEmail.put(email, candidate.candidateId());
    }
    return Map.copyOf(candidateIdsByEmail);
  }

  private String semanticQuery(EvaluationCase evaluationCase) {
    JobOffer position = evaluationCase.position().toJobOffer(evaluationCase.caseId());
    return List.of(
            value(position.jobTitle()),
            value(position.company()),
            value(position.jobDescription()),
            value(position.requiredQualifications()),
            position.yearsOfExperience() == null ? "" : position.yearsOfExperience().toString(),
            value(position.location()),
            value(position.allocation()))
        .stream()
        .filter(field -> !field.isBlank())
        .collect(java.util.stream.Collectors.joining(" "));
  }

  private String value(String value) {
    return value == null ? "" : value;
  }

  private record CaseResult(EvaluationCaseOutcome outcome, List<CandidateFixture> candidates) {}
}
