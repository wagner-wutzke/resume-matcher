package net.wowdev.ai.resume.matcher.evaluation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class FullPipelineEvaluationRunner {

  private final RetrievalEvaluationRunner retrievalRunner;
  private final RankingEvaluationRunner rankingRunner;
  private final EvaluationProperties properties;

  public FullPipelineEvaluationRunner(
      RetrievalEvaluationRunner retrievalRunner,
      RankingEvaluationRunner rankingRunner,
      EvaluationProperties properties) {
    this.retrievalRunner = retrievalRunner;
    this.rankingRunner = rankingRunner;
    this.properties = properties;
  }

  public FullPipelineEvaluationResult evaluate(List<EvaluationCase> cases) {
    RetrievalEvaluationResult retrieval = retrievalRunner.evaluate(cases);
    Map<String, EvaluationCaseOutcome> retrievalOutcomes = new HashMap<>();
    retrieval.cases().forEach(outcome -> retrievalOutcomes.put(outcome.caseId(), outcome));
    List<EvaluationCaseOutcome> outcomes = new ArrayList<>();
    for (EvaluationCase evaluationCase : cases) {
      EvaluationCaseOutcome retrievalOutcome = retrievalOutcomes.get(evaluationCase.caseId());
      if (retrievalOutcome == null || retrievalOutcome.status().equals("FAILED")) {
        outcomes.add(
            retrievalOutcome == null
                ? EvaluationCaseOutcome.failed(evaluationCase.caseId(), "RETRIEVAL_UNAVAILABLE")
                : retrievalOutcome);
        continue;
      }
      List<CandidateFixture> retrievedCandidates =
          retrieval.retrievedCandidatesByCase().getOrDefault(evaluationCase.caseId(), List.of());
      EvaluationCaseOutcome rankingOutcome =
          rankingRunner.evaluatePool(
              evaluationCase,
              retrievedCandidates,
              properties.getRankingK(),
              properties.getRelevanceThreshold());
      if (rankingOutcome.status().equals("FAILED")) {
        outcomes.add(
            EvaluationCaseOutcome.failedAfterRetrieval(
                evaluationCase.caseId(),
                rankingOutcome.failureCategory(),
                retrievalOutcome.recallAtK(),
                retrievalOutcome.corpusRelevantCandidateCount(),
                retrievalOutcome.retrievedCandidateCount()));
        continue;
      }
      outcomes.add(
          EvaluationCaseOutcome.fullCompleted(
              evaluationCase.caseId(),
              retrievalOutcome.recallAtK(),
              rankingOutcome.ndcgAtK(),
              rankingOutcome.precisionAtK(),
              retrievalOutcome.corpusRelevantCandidateCount(),
              retrievalOutcome.retrievedCandidateCount(),
              rankingOutcome.rankedCandidateCount()));
    }
    return new FullPipelineEvaluationResult(outcomes, retrieval.cleanupFailureCategory());
  }
}
