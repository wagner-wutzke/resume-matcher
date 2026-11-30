package net.wowdev.ai.resume.matcher.evaluation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.matching.CandidateChunkRanking;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class RankingEvaluationRunner {

  private static final String RANKING_FAILED = "RANKING_FAILED";
  private static final String INVALID_RANKING_RESULT = "INVALID_RANKING_RESULT";

  private final CandidateMatchRanker ranker;
  private final CandidateMatchAggregator aggregator;
  private final EvaluationMetricCalculator metricCalculator;

  public RankingEvaluationRunner(
      CandidateMatchRanker ranker,
      CandidateMatchAggregator aggregator,
      EvaluationMetricCalculator metricCalculator) {
    this.ranker = ranker;
    this.aggregator = aggregator;
    this.metricCalculator = metricCalculator;
  }

  public List<EvaluationCaseOutcome> evaluate(
      List<EvaluationCase> cases, int rankingK, int relevanceThreshold) {
    List<EvaluationCaseOutcome> outcomes = new ArrayList<>();
    for (EvaluationCase evaluationCase : cases) {
      outcomes.add(
          evaluatePool(evaluationCase, rankingPool(evaluationCase), rankingK, relevanceThreshold));
    }
    return List.copyOf(outcomes);
  }

  public EvaluationCaseOutcome evaluatePool(
      EvaluationCase evaluationCase,
      List<CandidateFixture> pool,
      int rankingK,
      int relevanceThreshold) {
    try {
      List<Candidate> candidates = pool.stream().map(CandidateFixture::toCandidate).toList();
      Map<String, Integer> relevance = relevanceForPool(pool, evaluationCase);
      JobOffer position = evaluationCase.position().toJobOffer(evaluationCase.caseId());
      List<List<CandidateChunkRanking>> chunkRankings = ranker.rankChunks(position, candidates);
      List<RankedCandidate> ranked = aggregator.aggregate(candidates, chunkRankings);
      List<String> rankedIds = ranked.stream().map(item -> item.candidate().id()).toList();
      MetricResult ndcg = metricCalculator.ndcgAtK(relevance, rankedIds, rankingK);
      MetricResult precision =
          metricCalculator.precisionAtK(relevance, rankedIds, rankingK, relevanceThreshold);
      int relevantCount = (int) relevance.values().stream().filter(grade -> grade > 0).count();
      return EvaluationCaseOutcome.rankingCompleted(
          evaluationCase.caseId(), ndcg, precision, relevantCount, rankedIds.size());
    } catch (EvaluationMetricException exception) {
      return EvaluationCaseOutcome.failed(evaluationCase.caseId(), INVALID_RANKING_RESULT);
    } catch (RuntimeException exception) {
      return EvaluationCaseOutcome.failed(evaluationCase.caseId(), RANKING_FAILED);
    }
  }

  private List<CandidateFixture> rankingPool(EvaluationCase evaluationCase) {
    Map<String, CandidateFixture> candidatesById = new HashMap<>();
    for (CandidateFixture candidate : evaluationCase.candidates()) {
      candidatesById.put(candidate.candidateId(), candidate);
    }
    return evaluationCase.rankingPool().stream().map(candidatesById::get).toList();
  }

  private Map<String, Integer> relevanceForPool(
      List<CandidateFixture> pool, EvaluationCase evaluationCase) {
    Map<String, Integer> relevance = new HashMap<>();
    for (CandidateFixture candidate : pool) {
      relevance.put(
          candidate.candidateId(), evaluationCase.relevance().get(candidate.candidateId()));
    }
    return Map.copyOf(relevance);
  }
}
